// License: GPL v3. For details, see LICENSE file.
package org.openstreetmap.josm.plugins.stravaheatmap;

import java.util.Map;

import org.openstreetmap.gui.jmapviewer.interfaces.TemplatedTileSource;
import org.openstreetmap.josm.data.imagery.ImageryInfo;
import org.openstreetmap.josm.gui.layer.TMSLayer;

/**
 * A TMS layer for the Strava heatmap whose cookies can be replaced while it is open.
 */
public class StravaHeatmapLayer extends TMSLayer {

    /**
     * @param info imagery info, with the cookies already set
     */
    public StravaHeatmapLayer(ImageryInfo info) {
        super(info);
    }

    /**
     * Sends the new cookies with every following tile request and reloads the tiles.
     * @param cookies the new {@code Cookie} header value
     */
    void updateCookies(String cookies) {
        info.setCookies(cookies);
        if (tileSource instanceof TemplatedTileSource) {
            // The tile loader keeps a live view of this map, so changing it is enough
            Map<String, String> headers = ((TemplatedTileSource) tileSource).getHeaders();
            headers.put("Cookie", cookies);
        }
        // JOSM caches tiles refused with 401/403 as empty: drop them so they load again
        clearTileCache();
        invalidate();
    }
}
