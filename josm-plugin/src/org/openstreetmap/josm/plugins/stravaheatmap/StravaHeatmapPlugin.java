// License: GPL v3. For details, see LICENSE file.
package org.openstreetmap.josm.plugins.stravaheatmap;

import static org.openstreetmap.josm.tools.I18n.tr;
import static org.openstreetmap.josm.tools.I18n.trc;

import java.awt.event.ActionEvent;
import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.swing.AbstractAction;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.Timer;

import org.openstreetmap.josm.data.imagery.ImageryInfo;
import org.openstreetmap.josm.gui.MainApplication;
import org.openstreetmap.josm.gui.Notification;
import org.openstreetmap.josm.gui.util.GuiHelper;
import org.openstreetmap.josm.io.remotecontrol.RequestProcessor;
import org.openstreetmap.josm.plugins.Plugin;
import org.openstreetmap.josm.plugins.PluginInformation;
import org.openstreetmap.josm.spi.preferences.Config;
import org.openstreetmap.josm.tools.GBC;
import org.openstreetmap.josm.tools.HttpClient;
import org.openstreetmap.josm.tools.Logging;
import org.openstreetmap.josm.tools.OpenBrowser;

/**
 * Adds the Strava global heatmap to JOSM, with cookies delivered by a browser extension.
 */
public class StravaHeatmapPlugin extends Plugin {

    /** Page that sets the heatmap cookies in the browser when the user is logged in. */
    static final String HEATMAP_PAGE = "https://www.strava.com/maps/global-heatmap";
    static final String TILE_URL = "https://content-a.strava.com/identified/globalheat/%s/%s/{zoom}/{x}/{y}.png";
    /** A tile in central London, used to check that the cookies work. */
    static final String PROBE_TILE = "https://content-a.strava.com/identified/globalheat/all/hot/12/2046/1362.png";
    static final String PERMISSION_URL = "https://wiki.openstreetmap.org/wiki/Strava";

    private static final String PREF_COLOR = "strava-heatmap.color";
    private static final String PREF_MIN_ZOOM = "strava-heatmap.min-zoom";
    private static final String PREF_MAX_ZOOM = "strava-heatmap.max-zoom";
    private static final String PREF_EXTENSION_URL = "strava-heatmap.extension-url";
    private static final String DEFAULT_EXTENSION_URL = "https://github.com/Skinoku/strava-heatmap-for-josm#install";

    private static final Map<String, String> SPORTS = new LinkedHashMap<>();
    private static final Map<String, String> COLORS = new LinkedHashMap<>();

    static {
        // with a context: JOSM's own translations of "Run", "Hot"... (verbs, adjectives) would win otherwise
        SPORTS.put("all", tr("All activities"));
        SPORTS.put("ride", trc("strava sport", "Ride"));
        SPORTS.put("run", trc("strava sport", "Run"));
        SPORTS.put("water", trc("strava sport", "Water"));
        SPORTS.put("winter", trc("strava sport", "Winter"));
        COLORS.put("hot", trc("strava colour", "Hot"));
        COLORS.put("blue", trc("strava colour", "Blue"));
        COLORS.put("purple", trc("strava colour", "Purple"));
        COLORS.put("gray", trc("strava colour", "Gray"));
        COLORS.put("bluered", trc("strava colour", "Blue-red"));
    }

    /** Last result of {@link #checkAccessAsync()}: HTTP status, or -1 for a network error, 0 if never checked. */
    private static volatile int lastCheckStatus;
    /** The cookie header we already warned about, so that each problem is reported once. */
    private static String warnedFor;

    /**
     * Called by JOSM when the plugin is loaded.
     * @param info plugin information
     */
    public StravaHeatmapPlugin(PluginInformation info) {
        super(info);
        RequestProcessor.addRequestHandlerClass(StravaCookiesHandler.COMMAND, StravaCookiesHandler.class);
        StravaCookies.addListener(cookies -> GuiHelper.runInEDT(() -> {
            warnedFor = null;
            lastCheckStatus = 0;
            int updated = 0;
            for (StravaHeatmapLayer layer : MainApplication.getLayerManager().getLayersOfType(StravaHeatmapLayer.class)) {
                layer.updateCookies(cookies);
                updated++;
            }
            new Notification(updated > 0
                    ? tr("Strava heatmap: login refreshed, reloading the heatmap.")
                    : tr("Strava heatmap: login received. Add the heatmap from the {0} menu.", tr("Imagery")))
                    .setIcon(JOptionPane.INFORMATION_MESSAGE).show();
        }));
        MainApplication.getMenu().imageryMenu.add(buildMenu());
        // Warn when the cookies of an open heatmap layer expire
        Timer timer = new Timer(60_000, e -> checkExpiry());
        timer.setRepeats(true);
        timer.start();
    }

    private static JMenu buildMenu() {
        JMenu menu = new JMenu(tr("Strava heatmap"));
        for (Map.Entry<String, String> sport : SPORTS.entrySet()) {
            menu.add(new JMenuItem(new AbstractAction(tr("Add heatmap: {0}", sport.getValue())) {
                {
                    // lets users put the action on the JOSM toolbar
                    putValue("toolbar", "strava-heatmap-" + sport.getKey());
                }

                @Override
                public void actionPerformed(ActionEvent e) {
                    addLayer(sport.getKey());
                }
            }));
        }
        menu.addSeparator();
        JMenu colors = new JMenu(trc("strava menu", "Colour"));
        ButtonGroup group = new ButtonGroup();
        String current = Config.getPref().get(PREF_COLOR, "hot");
        for (Map.Entry<String, String> color : COLORS.entrySet()) {
            JRadioButtonMenuItem item = new JRadioButtonMenuItem(color.getValue(), color.getKey().equals(current));
            item.addActionListener(e -> Config.getPref().put(PREF_COLOR, color.getKey()));
            group.add(item);
            colors.add(item);
        }
        menu.add(colors);
        menu.addSeparator();
        menu.add(new JMenuItem(new AbstractAction(tr("Refresh Strava login (opens browser)")) {
            {
                putValue("toolbar", "strava-heatmap-refresh");
            }

            @Override
            public void actionPerformed(ActionEvent e) {
                OpenBrowser.displayUrl(HEATMAP_PAGE);
            }
        }));
        menu.add(new JMenuItem(new AbstractAction(tr("Setup and status...")) {
            {
                putValue("toolbar", "strava-heatmap-setup");
            }

            @Override
            public void actionPerformed(ActionEvent e) {
                showSetupDialog();
            }
        }));
        return menu;
    }

    static void addLayer(String sport) {
        if (!StravaCookies.isUsable()) {
            showSetupDialog();
            if (!StravaCookies.isUsable()) return;
        }
        String color = Config.getPref().get(PREF_COLOR, "hot");
        int minZoom = Config.getPref().getInt(PREF_MIN_ZOOM, 3);
        int maxZoom = Config.getPref().getInt(PREF_MAX_ZOOM, 15);
        String url = String.format("tms[%d,%d]:" + TILE_URL, minZoom, maxZoom, sport, color);
        String name = tr("Strava heatmap ({0}, {1})", SPORTS.get(sport), COLORS.getOrDefault(color, color));
        ImageryInfo info = new ImageryInfo(name, url, "tms", null, StravaCookies.get());
        info.setAttributionText("© Strava");
        info.setAttributionLinkURL(HEATMAP_PAGE);
        info.setPermissionReferenceURL(PERMISSION_URL);
        info.setTransparent(true);
        StravaHeatmapLayer layer = new StravaHeatmapLayer(info);
        MainApplication.getLayerManager().addLayer(layer);
        // Drop tiles cached as empty in an earlier session whose cookies had expired
        layer.clearTileCache();
        checkAccessAsync();
    }

    /** Checks in the background that the stored cookies give access to the tiles. */
    static void checkAccessAsync() {
        String cookies = StravaCookies.get();
        if (cookies.isEmpty()) return;
        MainApplication.worker.submit(() -> {
            int status;
            try {
                HttpClient.Response response = HttpClient.create(URI.create(PROBE_TILE).toURL())
                        .setHeader("Cookie", cookies).setConnectTimeout(10_000).setReadTimeout(10_000).connect();
                status = response.getResponseCode();
                response.disconnect();
            } catch (Exception e) {
                Logging.warn(e);
                status = -1;
            }
            lastCheckStatus = status;
            if (status == 401 || status == 403) {
                GuiHelper.runInEDT(() -> warnLoginExpired(cookies,
                        tr("Strava refused the heatmap login (HTTP {0}).", lastCheckStatus)));
            }
        });
    }

    private static void checkExpiry() {
        if (MainApplication.getLayerManager().getLayersOfType(StravaHeatmapLayer.class).isEmpty()) return;
        String cookies = StravaCookies.get();
        Instant exp = StravaCookies.expiry(cookies);
        if (exp != null && exp.isBefore(Instant.now())) {
            warnLoginExpired(cookies, tr("The Strava heatmap login has expired."));
        }
    }

    private static void warnLoginExpired(String cookies, String message) {
        if (cookies.equals(warnedFor)) return;
        warnedFor = cookies;
        JPanel panel = new JPanel(new java.awt.GridBagLayout());
        panel.add(new JLabel("<html>" + message + "<br>"
                + tr("Open the Strava heatmap in your browser while logged in: the extension sends the new login to JOSM.")
                + "</html>"), GBC.eol().fill(GBC.HORIZONTAL));
        JButton refresh = new JButton(tr("Open Strava heatmap"));
        refresh.addActionListener(e -> OpenBrowser.displayUrl(HEATMAP_PAGE));
        panel.add(refresh, GBC.eol().anchor(GBC.EAST));
        new Notification().setContent(panel).setIcon(JOptionPane.WARNING_MESSAGE)
                .setDuration(Notification.TIME_VERY_LONG).show();
    }

    static int lastCheckStatus() {
        return lastCheckStatus;
    }

    static void showSetupDialog() {
        SetupDialog.show(Config.getPref().get(PREF_EXTENSION_URL, DEFAULT_EXTENSION_URL));
    }
}
