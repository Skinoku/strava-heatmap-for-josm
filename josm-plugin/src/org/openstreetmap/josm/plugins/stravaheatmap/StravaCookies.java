// License: GPL v3. For details, see LICENSE file.
package org.openstreetmap.josm.plugins.stravaheatmap;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.openstreetmap.josm.spi.preferences.Config;
import org.openstreetmap.josm.tools.Logging;

/**
 * Stores the Strava heatmap cookies that the browser extension sends to JOSM.
 * <p>
 * Only the cookies the heatmap tile server needs are kept (an allow-list), so the
 * Strava account session cookie never ends up in JOSM's preferences.
 */
public final class StravaCookies {

    /** Cookies needed by {@code content-*.strava.com/identified/globalheat/...} tiles. */
    static final List<String> DEFAULT_ALLOWED = Arrays.asList(
            "CloudFront-Key-Pair-Id", "CloudFront-Policy", "CloudFront-Signature", "_strava_idcf");

    /** Without these three the tile server always refuses the request. */
    static final List<String> REQUIRED = Arrays.asList(
            "CloudFront-Key-Pair-Id", "CloudFront-Policy", "CloudFront-Signature");

    private static final String PREF_COOKIES = "strava-heatmap.cookies";
    private static final String PREF_RECEIVED = "strava-heatmap.cookies.received";
    private static final String PREF_ALLOWED = "strava-heatmap.cookies.allowed";

    private static final Pattern EPOCH = Pattern.compile(
            "\"DateLessThan\"\\s*:\\s*\\{\\s*\"AWS:EpochTime\"\\s*:\\s*(\\d+)");

    private static final List<Consumer<String>> LISTENERS = new CopyOnWriteArrayList<>();

    private StravaCookies() {
        // utility class
    }

    /** @return the stored {@code Cookie} header value, or an empty string */
    public static String get() {
        return Config.getPref().get(PREF_COOKIES, "");
    }

    /** @return when the cookies were last received, or {@code null} */
    public static Instant receivedAt() {
        long t = Config.getPref().getLong(PREF_RECEIVED, 0);
        return t == 0 ? null : Instant.ofEpochMilli(t);
    }

    /**
     * Stores new cookies and notifies listeners (open heatmap layers).
     * @param rawHeader a {@code Cookie} header value, {@code name=value; name=value}
     * @return the sanitized header that was stored
     * @throws IllegalArgumentException if a required cookie is missing
     */
    public static String set(String rawHeader) {
        String header = sanitize(rawHeader);
        List<String> missing = missing(header);
        if (!missing.isEmpty()) {
            throw new IllegalArgumentException("Missing cookies: " + String.join(", ", missing));
        }
        boolean changed = !header.equals(get());
        Config.getPref().put(PREF_COOKIES, header);
        Config.getPref().putLong(PREF_RECEIVED, System.currentTimeMillis());
        if (changed) {
            Logging.info("Strava heatmap: received new cookies, valid until {0}", expiry(header));
            LISTENERS.forEach(l -> l.accept(header));
        }
        return header;
    }

    /** Forgets the stored cookies. */
    public static void clear() {
        Config.getPref().put(PREF_COOKIES, null);
        Config.getPref().put(PREF_RECEIVED, null);
    }

    static void addListener(Consumer<String> listener) {
        LISTENERS.add(listener);
    }

    /**
     * Keeps only allow-listed cookies, in a stable order.
     * @param rawHeader a {@code Cookie} header value
     * @return the filtered header value
     */
    static String sanitize(String rawHeader) {
        List<String> allowed = Config.getPref().getList(PREF_ALLOWED, DEFAULT_ALLOWED);
        Map<String, String> found = new LinkedHashMap<>();
        if (rawHeader != null) {
            for (String part : rawHeader.split(";")) {
                int eq = part.indexOf('=');
                if (eq <= 0) continue;
                String name = part.substring(0, eq).trim();
                String value = part.substring(eq + 1).trim();
                // Cookie values cannot contain these; refuse anything that could break the header
                if (allowed.contains(name) && !value.isEmpty() && value.matches("[^\\s;,\"\\\\\\r\\n]+")) {
                    found.put(name, value);
                }
            }
        }
        List<String> parts = new ArrayList<>();
        for (String name : allowed) {
            if (found.containsKey(name)) {
                parts.add(name + '=' + found.get(name));
            }
        }
        return String.join("; ", parts);
    }

    /**
     * @param header a sanitized header
     * @return names of required cookies the header lacks
     */
    static List<String> missing(String header) {
        List<String> missing = new ArrayList<>();
        for (String name : REQUIRED) {
            if (value(header, name) == null) missing.add(name);
        }
        return missing;
    }

    /** @return {@code true} if cookies are stored and not known to be expired */
    public static boolean isUsable() {
        String header = get();
        if (header.isEmpty() || !missing(header).isEmpty()) return false;
        Instant exp = expiry(header);
        return exp == null || exp.isAfter(Instant.now());
    }

    /**
     * Reads the expiry from the signed CloudFront policy.
     * @param header a cookie header
     * @return the expiry time, or {@code null} if unknown
     */
    public static Instant expiry(String header) {
        String policy = value(header, "CloudFront-Policy");
        if (policy == null) return null;
        try {
            // CloudFront uses a URL-safe base64 variant: '-' for '+', '_' for '=', '~' for '/'
            String b64 = policy.replace('-', '+').replace('_', '=').replace('~', '/');
            String json = new String(Base64.getMimeDecoder().decode(b64), StandardCharsets.UTF_8);
            Matcher m = EPOCH.matcher(json);
            return m.find() ? Instant.ofEpochSecond(Long.parseLong(m.group(1))) : null;
        } catch (IllegalArgumentException e) {
            Logging.debug(e);
            return null;
        }
    }

    private static String value(String header, String name) {
        for (String part : header.split(";")) {
            int eq = part.indexOf('=');
            if (eq > 0 && part.substring(0, eq).trim().equals(name)) {
                String v = part.substring(eq + 1).trim();
                return v.isEmpty() ? null : v;
            }
        }
        return null;
    }
}
