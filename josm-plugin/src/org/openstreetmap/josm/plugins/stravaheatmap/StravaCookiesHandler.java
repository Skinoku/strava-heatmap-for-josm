// License: GPL v3. For details, see LICENSE file.
package org.openstreetmap.josm.plugins.stravaheatmap;

import static org.openstreetmap.josm.tools.I18n.tr;

import java.time.Instant;
import java.util.List;

import org.openstreetmap.josm.gui.util.GuiHelper;
import org.openstreetmap.josm.io.remotecontrol.PermissionPrefWithDefault;
import org.openstreetmap.josm.io.remotecontrol.handler.RequestHandler;

/**
 * Remote Control command that the browser extension calls to hand over fresh Strava cookies:
 * {@code http://127.0.0.1:8111/strava_cookies?cookie_key=<url-encoded Cookie header>}.
 * <p>
 * The parameter is called {@code cookie_key} because JOSM hides the value of parameters ending
 * in {@code key} when it logs Remote Control requests, so the cookies do not end up in the log.
 */
public class StravaCookiesHandler extends RequestHandler {

    /** The Remote Control command. */
    public static final String COMMAND = "strava_cookies";
    static final String PARAM = "cookie_key";

    static final PermissionPrefWithDefault PERMISSION = new PermissionPrefWithDefault(
            "remotecontrol.permission.strava-heatmap-cookies", true,
            tr("Receive Strava heatmap cookies from the browser extension"));

    private String header;

    @Override
    protected void validateRequest() throws RequestHandlerBadRequestException {
        header = StravaCookies.sanitize(args.get(PARAM));
        List<String> missing = StravaCookies.missing(header);
        if (!missing.isEmpty()) {
            throw new RequestHandlerBadRequestException("Missing cookies: " + String.join(", ", missing));
        }
    }

    @Override
    protected void handleRequest() {
        GuiHelper.runInEDTAndWait(() -> StravaCookies.set(header));
        Instant exp = StravaCookies.expiry(header);
        contentType = "application/json";
        content = "{\"status\":\"ok\",\"expires\":" + (exp == null ? "null" : exp.getEpochSecond()) + "}\r\n";
        StravaHeatmapPlugin.checkAccessAsync();
    }

    @Override
    public String getPermissionMessage() {
        return tr("Receive Strava heatmap cookies from the browser extension.");
    }

    @Override
    public PermissionPrefWithDefault getPermissionPref() {
        return PERMISSION;
    }

    @Override
    public String[] getMandatoryParams() {
        return new String[] {PARAM};
    }

    @Override
    public String getUsage() {
        return "used by the Strava Heatmap browser extension to update the heatmap cookies";
    }

    @Override
    public String[] getUsageExamples() {
        return new String[] {"/" + COMMAND + "?" + PARAM
                + "=CloudFront-Key-Pair-Id%3D...%3B%20CloudFront-Policy%3D...%3B%20CloudFront-Signature%3D..."};
    }
}
