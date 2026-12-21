// License: GPL v3. For details, see LICENSE file.
package org.openstreetmap.josm.plugins.stravaheatmap;

import static org.openstreetmap.josm.tools.I18n.tr;
import static org.openstreetmap.josm.tools.I18n.trc;

import java.awt.GridBagLayout;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.Timer;

import org.openstreetmap.josm.gui.MainApplication;
import org.openstreetmap.josm.io.remotecontrol.RemoteControl;
import org.openstreetmap.josm.tools.GBC;
import org.openstreetmap.josm.tools.OpenBrowser;

/**
 * Walks the user through the three setup steps, and shows whether a login was received.
 * The dialog refreshes itself, so it turns green as soon as the browser extension sends the cookies.
 */
final class SetupDialog {

    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault());

    private SetupDialog() {
        // utility class
    }

    static void show(String extensionUrl) {
        JPanel panel = new JPanel(new GridBagLayout());

        JLabel rcStatus = new JLabel();
        JButton enableRc = new JButton(tr("Enable Remote Control"));
        enableRc.addActionListener(e -> {
            RemoteControl.PROP_REMOTECONTROL_ENABLED.put(true);
            RemoteControl.start();
        });
        step(panel, "1", tr("Let the browser extension talk to JOSM (Remote Control)."), rcStatus, enableRc);

        JButton install = new JButton(tr("Install browser extension"));
        install.addActionListener(e -> OpenBrowser.displayUrl(extensionUrl));
        step(panel, "2", tr("Install the Strava Heatmap for JOSM extension in Firefox or Chrome."), null, install);

        JButton open = new JButton(tr("Open Strava heatmap"));
        open.addActionListener(e -> OpenBrowser.displayUrl(StravaHeatmapPlugin.HEATMAP_PAGE));
        step(panel, "3", tr("Log in to Strava and open the global heatmap. The extension then sends the login to JOSM automatically."),
                null, open);

        JLabel loginStatus = new JLabel();
        loginStatus.setBorder(BorderFactory.createEmptyBorder(12, 0, 0, 0));
        panel.add(loginStatus, GBC.eol().fill(GBC.HORIZONTAL));

        JLabel note = new JLabel("<html><small>" + tr("Strava allows tracing from its heatmap into OpenStreetMap only.")
                + " " + tr("Your Strava password never goes through JOSM; only the heatmap cookies do.") + "</small></html>");
        note.setBorder(BorderFactory.createEmptyBorder(12, 0, 0, 0));
        panel.add(note, GBC.eol().fill(GBC.HORIZONTAL));

        Runnable refresh = () -> {
            boolean rc = RemoteControl.PROP_REMOTECONTROL_ENABLED.get();
            rcStatus.setText(rc ? "<html><font color='green'>✔ " + trc("strava remote control", "Enabled") + "</font></html>"
                    : "<html><font color='red'>✘ " + trc("strava remote control", "Disabled") + "</font></html>");
            enableRc.setVisible(!rc);
            loginStatus.setText(loginText(StravaHeatmapPlugin.lastCheckStatus()));
        };
        refresh.run();
        Timer timer = new Timer(1000, e -> refresh.run());
        timer.start();

        JOptionPane pane = new JOptionPane(panel, JOptionPane.PLAIN_MESSAGE, JOptionPane.DEFAULT_OPTION);
        JDialog dialog = pane.createDialog(MainApplication.getMainFrame(), tr("Strava heatmap setup"));
        dialog.setResizable(true);
        dialog.setVisible(true);
        timer.stop();
        dialog.dispose();
    }

    private static void step(JPanel panel, String number, String text, JLabel status, JButton button) {
        JLabel label = new JLabel("<html><b>" + number + ".</b> " + text + "</html>");
        label.setBorder(BorderFactory.createEmptyBorder(8, 0, 2, 0));
        panel.add(label, GBC.eol().fill(GBC.HORIZONTAL));
        JPanel row = new JPanel(new GridBagLayout());
        if (status != null) row.add(status, GBC.std().insets(16, 0, 8, 0));
        row.add(button, GBC.std().insets(status == null ? 16 : 0, 0, 0, 0));
        row.add(new JLabel(), GBC.eol().fill(GBC.HORIZONTAL));
        panel.add(row, GBC.eol().fill(GBC.HORIZONTAL));
    }

    private static String loginText(int lastCheckStatus) {
        String cookies = StravaCookies.get();
        Instant received = StravaCookies.receivedAt();
        if (cookies.isEmpty() || received == null) {
            return "<html><b>" + tr("Strava login:") + "</b> " + tr("waiting for the browser extension...") + "</html>";
        }
        Instant exp = StravaCookies.expiry(cookies);
        boolean expired = exp != null && exp.isBefore(Instant.now());
        boolean refused = lastCheckStatus == 401 || lastCheckStatus == 403;
        String color = expired || refused ? "red" : "green";
        StringBuilder sb = new StringBuilder("<html><b>").append(tr("Strava login:")).append("</b> <font color='")
                .append(color).append("'>");
        if (expired) {
            sb.append(tr("expired, open the Strava heatmap in your browser to refresh it"));
        } else if (refused) {
            sb.append(tr("refused by Strava (HTTP {0}), open the Strava heatmap in your browser", lastCheckStatus));
        } else {
            sb.append(trc("strava login", "received"));
        }
        sb.append("</font><br>").append(tr("Received: {0}", TIME.format(received)));
        if (exp != null) sb.append("<br>").append(tr("Valid until: {0}", TIME.format(exp)));
        return sb.append("</html>").toString();
    }
}
