package com.reachalarm;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** One travel alarm or reminder, and the small on-device list of them. */
final class Alarm {
    static final int TRAVEL = 0, ARRIVE = 1, LEAVE = 2, TIME = 3;

    int id;
    int kind = TRAVEL;
    String text = "";
    String place = "";
    double lat, lng;
    /** Travel: ring this many minutes, or metres, before. One of them is zero. */
    int minutes = 10, metres;
    /** Reminders: size of the area around the place. */
    int radius = 200;
    /** Reminders: only on this day, from this time, both as read on a clock at the place. */
    LocalDate date;
    LocalTime time;
    boolean repeat;
    boolean on = true;
    /** Ringtone address; null for the phone's own alarm sound, empty for silent. */
    String sound;
    int vibration = Sounds.STRONG;
    long lastRang;

    ZoneId zone() { return Zones.at(lat, lng); }

    String title() { return text.isEmpty() ? place : text; }

    /** When a dated reminder starts to count, or 0 for any time. */
    long from() {
        return date == null ? 0 : Zones.millis(date, time == null ? LocalTime.MIN : time, zone());
    }

    /** End of the chosen day, or 0 for never. */
    long until() {
        return date == null ? 0 : Zones.millis(date.plusDays(1), LocalTime.MIN, zone());
    }

    /** Next ring of a clock reminder, or 0 when it is over. */
    long nextTime(long now) {
        if (date == null || time == null) return 0;
        ZoneId z = zone();
        long at = from();
        if (at > now) return at;
        if (!repeat) return 0;
        LocalDate d = java.time.Instant.ofEpochMilli(now).atZone(z).toLocalDate();
        at = Zones.millis(d, time, z);
        return at > now ? at : Zones.millis(d.plusDays(1), time, z);
    }

    JSONObject json() throws JSONException {
        return new JSONObject().put("id", id).put("kind", kind).put("text", text).put("place", place)
                .put("lat", lat).put("lng", lng).put("minutes", minutes).put("metres", metres).put("radius", radius)
                .put("date", date == null ? null : date.toString()).put("time", time == null ? null : time.toString())
                .put("repeat", repeat).put("on", on).put("sound", sound).put("vibration", vibration)
                .put("rang", lastRang);
    }

    static Alarm from(JSONObject o) throws JSONException {
        Alarm a = new Alarm();
        a.id = o.getInt("id");
        a.kind = o.getInt("kind");
        a.text = o.getString("text");
        a.place = o.getString("place");
        a.lat = o.getDouble("lat");
        a.lng = o.getDouble("lng");
        a.minutes = o.getInt("minutes");
        a.metres = o.getInt("metres");
        a.radius = o.getInt("radius");
        a.date = o.has("date") ? LocalDate.parse(o.getString("date")) : null;
        a.time = o.has("time") ? LocalTime.parse(o.getString("time")) : null;
        a.repeat = o.getBoolean("repeat");
        a.on = o.getBoolean("on");
        a.sound = o.has("sound") ? o.getString("sound") : null;
        a.vibration = o.getInt("vibration");
        a.lastRang = o.optLong("rang");
        return a;
    }

    // ---- Store: read and written from the main thread only ------------------------------------

    static SharedPreferences prefs(Context c) { return Place.prefs(c); }

    static List<Alarm> all(Context c) {
        List<Alarm> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("alarms", "[]"));
            for (int i = 0; i < a.length(); i++) out.add(from(a.getJSONObject(i)));
        } catch (JSONException e) {
            android.util.Log.e("Alarm", "Unreadable list", e);
        }
        return out;
    }

    static Alarm get(Context c, int id) {
        for (Alarm a : all(c)) if (a.id == id) return a;
        return null;
    }

    /** Adds it, or replaces the one with the same id. Newest first. */
    static void put(Context c, Alarm alarm) {
        List<Alarm> list = all(c);
        if (alarm.id == 0) {
            alarm.id = prefs(c).getInt("last_id", 0) + 1;
            prefs(c).edit().putInt("last_id", alarm.id).apply();
            list.add(0, alarm);
        } else {
            list.replaceAll(a -> a.id == alarm.id ? alarm : a);
        }
        write(c, list);
    }

    static void delete(Context c, int id) {
        List<Alarm> list = all(c);
        list.removeIf(a -> a.id == id);
        write(c, list);
    }

    private static void write(Context c, List<Alarm> list) {
        JSONArray a = new JSONArray();
        try {
            for (Alarm x : list) a.put(x.json());
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
        prefs(c).edit().putString("alarms", a.toString()).apply();
    }
}
