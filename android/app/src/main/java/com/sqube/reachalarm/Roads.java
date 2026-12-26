package com.sqube.reachalarm;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.Locale;

/** Road length and usual driving time between two points. Blocking; needs internet. */
final class Roads {
    final double metres, seconds;

    private Roads(double metres, double seconds) {
        this.metres = metres;
        this.seconds = seconds;
    }

    static Roads between(double la1, double ln1, double la2, double ln2) throws IOException {
        String json = Http.get(String.format(Locale.US, "https://routing.openstreetmap.de/routed-car/route/v1/driving/"
                + "%.5f,%.5f;%.5f,%.5f?overview=false", ln1, la1, ln2, la2));
        try {
            JSONObject r = new JSONObject(json).getJSONArray("routes").getJSONObject(0);
            return new Roads(r.getDouble("distance"), r.getDouble("duration"));
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }
}
