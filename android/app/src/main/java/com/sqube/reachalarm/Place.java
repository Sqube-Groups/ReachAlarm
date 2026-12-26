package com.sqube.reachalarm;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A named point, plus the small on-device store of saved places. */
final class Place {
    private static final Pattern COORDS =
            Pattern.compile("\\s*(-?\\d{1,3}(?:\\.\\d+)?)\\s*[,\\s]\\s*(-?\\d{1,3}(?:\\.\\d+)?)\\s*");

    final String name;
    final String detail;
    final double lat;
    final double lng;

    Place(String name, String detail, double lat, double lng) {
        this.name = name;
        this.detail = detail;
        this.lat = lat;
        this.lng = lng;
    }

    static String format(double lat, double lng) {
        return String.format(Locale.US, "%.6f, %.6f", lat, lng);
    }

    /** Within roughly 10 metres. */
    boolean isAt(double la, double ln) {
        return Math.abs(lat - la) < 1e-4 && Math.abs(lng - ln) < 1e-4;
    }

    /** Parses "12.97, 77.59"; null if the text is not a valid coordinate pair. */
    static Place parse(String text) {
        Matcher m = COORDS.matcher(text);
        if (!m.matches()) return null;
        double lat = Double.parseDouble(m.group(1));
        double lng = Double.parseDouble(m.group(2));
        if (Math.abs(lat) > 90 || Math.abs(lng) > 180) return null;
        return new Place(format(lat, lng), "", lat, lng);
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("reach", Context.MODE_PRIVATE);
    }

    /** Lists are "saved" and "recent". */
    static List<Place> load(Context c, String list) {
        List<Place> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString(list, "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                double la = o.getDouble("a"), ln = o.getDouble("o");
                out.add(new Place(o.getString("n"), format(la, ln), la, ln));
            }
        } catch (JSONException e) {
            out.clear();
        }
        return out;
    }

    static void store(Context c, String list, List<Place> places) {
        JSONArray a = new JSONArray();
        try {
            for (Place p : places) {
                a.put(new JSONObject().put("n", p.name).put("a", p.lat).put("o", p.lng));
            }
        } catch (JSONException e) {
            return;
        }
        prefs(c).edit().putString(list, a.toString()).apply();
    }

    static void addRecent(Context c, Place p) {
        List<Place> r = load(c, "recent");
        r.removeIf(x -> x.isAt(p.lat, p.lng));
        r.add(0, p);
        store(c, "recent", r.subList(0, Math.min(6, r.size())));
    }
}
