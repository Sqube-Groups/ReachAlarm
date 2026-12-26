package com.sqube.reachalarm;

import android.location.Address;
import android.location.Geocoder;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Place search: coordinates, Google Maps links, OpenStreetMap places, then street addresses. Blocking. */
final class Search {
    private static final String NUM = "(-?\\d{1,3}\\.\\d+)";
    private static final Pattern URL_IN_TEXT = Pattern.compile("https?://\\S+");
    private static final Pattern[] LINK = { // most exact first
            Pattern.compile("!3d" + NUM + "!4d" + NUM),
            Pattern.compile("[?&](?:q|ll|query|destination|daddr)=(?:loc:)?" + NUM + "(?:,|%2C)\\+?(?:%20)?" + NUM),
            Pattern.compile("/(?:search|place)/" + NUM + "(?:,|%2C)\\+?(?:%20)?" + NUM),
            Pattern.compile("@" + NUM + "," + NUM),
    };

    private Search() {}

    static List<Place> run(Geocoder geocoder, String text, double lat, double lng) throws IOException {
        List<Place> out = new ArrayList<>();
        Place typed = Place.parse(text);
        if (typed != null) {
            out.add(typed);
            return out;
        }
        Matcher link = URL_IN_TEXT.matcher(text);
        if (link.find()) {
            String url = expand(link.group());
            Place p = fromLink(url);
            if (p != null) {
                out.add(p);
                return out;
            }
            text = nameInLink(url);
            if (text == null) return out;
        }

        IOException failure = null;
        try {
            photon(text, lat, lng, out);
        } catch (IOException e) {
            failure = e;
        }
        try {
            addresses(geocoder, text, out);
        } catch (IOException e) {
            if (failure != null) throw e; // both sources are down
        }
        return out;
    }

    private static void photon(String q, double lat, double lng, List<Place> out) throws IOException {
        String json = Http.get(String.format(Locale.US,
                "https://photon.komoot.io/api/?limit=7&lang=en&lat=%.2f&lon=%.2f&q=%s", lat, lng, Uri.encode(q)));
        try {
            JSONArray fs = new JSONObject(json).getJSONArray("features");
            for (int i = 0; i < fs.length(); i++) {
                JSONObject p = fs.getJSONObject(i).getJSONObject("properties");
                JSONArray c = fs.getJSONObject(i).getJSONObject("geometry").getJSONArray("coordinates");
                String street = (p.optString("housenumber") + " " + p.optString("street")).trim();
                String name = p.optString("name", street);
                if (name.isEmpty()) continue;
                StringBuilder d = new StringBuilder();
                for (String part : new String[]{street, p.optString("district"), p.optString("city"),
                        p.optString("state"), p.optString("country")}) {
                    if (part.isEmpty() || part.equals(name) || d.indexOf(part) >= 0) continue;
                    if (d.length() > 0) d.append(", ");
                    d.append(part);
                }
                add(out, new Place(name, d.toString(), c.getDouble(1), c.getDouble(0)));
            }
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    @SuppressWarnings("deprecation") // the async variant needs API 33
    private static void addresses(Geocoder geocoder, String q, List<Place> out) throws IOException {
        List<Address> list = geocoder.getFromLocationName(q, 3);
        if (list == null) return;
        for (Address a : list) {
            String line = a.getMaxAddressLineIndex() >= 0 ? a.getAddressLine(0) : "";
            String n = shortName(a);
            add(out, new Place(n == null ? q : n, line, a.getLatitude(), a.getLongitude()));
        }
    }

    private static void add(List<Place> out, Place p) {
        for (Place o : out) if (Eta.metres(o.lat, o.lng, p.lat, p.lng) < 150) return;
        out.add(p);
    }

    /** Follows a maps.app.goo.gl style short link to the full Google Maps address. */
    private static String expand(String url) throws IOException {
        for (int i = 0; i < 5 && fromLink(url) == null; i++) {
            String host = new URL(url).getHost();
            if (!host.endsWith("goo.gl") && !host.contains("google.")) break;
            HttpURLConnection c = Http.open(url.replaceFirst("^http:", "https:"));
            try {
                c.setInstanceFollowRedirects(false);
                String next = c.getHeaderField("Location");
                if (next == null) break;
                url = new URL(new URL(url), next).toString();
                String inner = Uri.parse(url).getQueryParameter("continue"); // cookie consent page
                if (inner != null) url = inner;
            } finally {
                c.disconnect();
            }
        }
        return url;
    }

    static Place fromLink(String url) {
        for (Pattern p : LINK) {
            Matcher m = p.matcher(url);
            if (!m.find()) continue;
            Place at = Place.parse(m.group(1) + "," + m.group(2));
            if (at == null) continue;
            String n = nameInLink(url);
            return n == null || Place.parse(n) != null ? at : new Place(n, Place.format(at.lat, at.lng), at.lat, at.lng);
        }
        return null;
    }

    private static String nameInLink(String url) {
        Matcher m = Pattern.compile("/place/([^/@?]+)").matcher(url);
        if (m.find()) return Uri.decode(m.group(1).replace('+', ' '));
        Uri u = Uri.parse(url);
        String q = u.isHierarchical() ? u.getQueryParameter("q") : null;
        return q == null || q.isEmpty() ? null : q;
    }

    static String shortName(Address a) {
        String feature = a.getFeatureName();
        boolean useful = feature != null && !feature.matches("[\\d\\s/\\-,.#]*") && !feature.contains("+");
        String[] order = {useful ? feature : null, a.getThoroughfare(), a.getSubLocality(), a.getLocality(),
                a.getSubAdminArea(), a.getAdminArea(), a.getCountryName()};
        String first = null;
        for (String s : order) {
            if (s == null || s.isEmpty() || s.equalsIgnoreCase("Unnamed Road")) continue;
            if (first == null) first = s;
            else if (!s.equals(first)) return first + ", " + s;
        }
        return first;
    }
}
