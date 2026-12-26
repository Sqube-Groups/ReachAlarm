package com.sqube.reachalarm;

import static org.maplibre.android.style.expressions.Expression.exponential;
import static org.maplibre.android.style.expressions.Expression.interpolate;
import static org.maplibre.android.style.expressions.Expression.stop;
import static org.maplibre.android.style.expressions.Expression.zoom;

import org.maplibre.android.maps.Style;
import org.maplibre.android.style.expressions.Expression;
import org.maplibre.android.style.layers.Layer;
import org.maplibre.android.style.layers.PropertyFactory;

/**
 * Makes small roads visible. The ready-made styles hide village roads and tracks until the map is very close, and draw
 * them white on cream or black on black.
 */
final class Roadmap {
    private Roadmap() {}

    static void improve(Style style, String type) {
        switch (type) {
            case "dark":
                line(style, "highway_minor", 0xFF55595F, width(12, 0.8f, 14, 2.2f, 20, 16));
                line(style, "highway_path", 0xFF45484D, width(13, 0.8f, 16, 2, 20, 6));
                line(style, "highway_major_inner", 0xFF6B7078, null);
                line(style, "highway_major_subtle", 0xFF5A5E65, null);
                line(style, "highway_motorway_inner", 0xFF8A7434, null);
                break;
            default:
                int edge = 0xFFA8A297;
                for (String s : new String[]{"road_minor", "bridge_street"}) {
                    line(style, s + "_casing", edge, width(12, 1.4f, 14, 4.4f, 20, 21));
                    line(style, s, 0xFFFFFFFF, width(12, 0.6f, 14, 2.8f, 20, 18));
                }
                for (String s : new String[]{"road_service_track", "bridge_service_track"}) {
                    line(style, s + "_casing", edge, width(12.5f, 1.2f, 15, 3.4f, 20, 13));
                    line(style, s, 0xFFFFFFFF, width(12.5f, 0.3f, 15, 1.8f, 20, 10));
                }
                line(style, "road_path_pedestrian", 0xFFB59A6A, width(13, 0.8f, 16, 1.8f, 20, 6));
        }
        // Road names one step earlier.
        Layer names = style.getLayer("highway-name-minor");
        if (names != null) names.setMinZoom(14);
    }

    private static void line(Style style, String id, int color, Expression width) {
        Layer l = style.getLayer(id);
        if (l == null) return; // the style is loaded from the internet and may change
        l.setProperties(PropertyFactory.lineColor(color), PropertyFactory.lineOpacity(1f));
        if (width != null) l.setProperties(PropertyFactory.lineWidth(width));
    }

    private static Expression width(float z1, float w1, float z2, float w2, float z3, float w3) {
        return interpolate(exponential(1.2f), zoom(), stop(z1, w1), stop(z2, w2), stop(z3, w3));
    }
}
