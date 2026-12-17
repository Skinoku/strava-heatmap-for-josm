// License: GPL v3. For details, see LICENSE file.
package org.openstreetmap.josm.plugins.stravaheatmap;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;

import org.openstreetmap.josm.spi.preferences.Config;
import org.openstreetmap.josm.spi.preferences.MemoryPreferences;

/**
 * Plain-Java checks for cookie handling (run with {@code ant test}; no test framework needed).
 */
public final class StravaCookiesTest {

    private static int failures;

    private StravaCookiesTest() {
    }

    public static void main(String[] args) {
        Config.setPreferencesInstance(new MemoryPreferences());

        long epoch = 1_900_000_000L;
        String json = "{\"Statement\":[{\"Resource\":\"https://*.strava.com/identified/*\","
                + "\"Condition\":{\"DateLessThan\":{\"AWS:EpochTime\":" + epoch + "}}}]}";
        String policy = Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8))
                .replace('+', '-').replace('=', '_').replace('/', '~');

        String raw = "_strava4_session=SECRET; CloudFront-Signature=sig~abc_; foo=bar; "
                + "CloudFront-Policy=" + policy + "; CloudFront-Key-Pair-Id=K123; _strava_idcf=idcf";
        String clean = StravaCookies.sanitize(raw);
        check(!clean.contains("SECRET"), "session cookie is dropped");
        check(!clean.contains("foo"), "unknown cookie is dropped");
        check(clean.startsWith("CloudFront-Key-Pair-Id=K123; CloudFront-Policy="), "stable order: " + clean);
        check(clean.endsWith("_strava_idcf=idcf"), "idcf kept");
        check(StravaCookies.missing(clean).isEmpty(), "nothing missing");
        check(Instant.ofEpochSecond(epoch).equals(StravaCookies.expiry(clean)), "expiry decoded");

        check(StravaCookies.missing(StravaCookies.sanitize("CloudFront-Policy=x")).size() == 2, "two missing");
        check(!StravaCookies.sanitize("CloudFront-Policy=a\r\nX-Evil: 1").contains("Evil"), "no header injection");
        check(StravaCookies.sanitize(null).isEmpty(), "null is empty");

        String[] got = new String[1];
        StravaCookies.addListener(c -> got[0] = c);
        StravaCookies.set(raw);
        check(clean.equals(StravaCookies.get()), "stored");
        check(clean.equals(got[0]), "listener notified");
        check(StravaCookies.isUsable(), "usable before expiry");
        try {
            StravaCookies.set("_strava4_session=SECRET");
            check(false, "incomplete cookies rejected");
        } catch (IllegalArgumentException expected) {
            check(clean.equals(StravaCookies.get()), "old cookies kept after rejection");
        }

        if (failures > 0) {
            System.err.println(failures + " check(s) failed");
            System.exit(1);
        }
        System.out.println("All StravaCookies checks passed");
    }

    private static void check(boolean ok, String what) {
        if (!ok) {
            failures++;
            System.err.println("FAIL: " + what);
        }
    }
}
