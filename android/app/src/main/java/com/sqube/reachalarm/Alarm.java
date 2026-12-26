package com.sqube.reachalarm;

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
    /** How often. For places DAILY means every visit, and MONTHLY isn't offered. */
    static final int ONCE = 0, DAILY = 1, WEEKLY = 2, MONTHLY = 3;
    static final int WEEKDAYS = 0b0011111, WEEKEND = 0b1100000, ALL_DAYS = 0b1111111;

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
    int every = ONCE;
    /** WEEKLY: chosen days, bit 0 is Monday. */
    int days;
    boolean on = true;
    /** Ringtone address; null for the phone's own alarm sound, empty for silent. */
    String sound;
    int vibration = Sounds.STRONG;
    long lastRang;

    /** Without a place the phone's own clock counts, wherever it travels. */
    ZoneId zone() { return place.isEmpty() ? ZoneId.systemDefault() : Zones.at(lat, lng); }

    boolean repeats() { return every != ONCE; }

    private boolean on(LocalDate d) {
        switch (every) {
            case WEEKLY: return (days >> (d.getDayOfWeek().getValue() - 1) & 1) == 1;
            case MONTHLY: return date != null && d.getDayOfMonth() == Math.min(date.getDayOfMonth(), d.lengthOfMonth());
            default: return true;
        }
    }

    /** Whether reaching or leaving the place at this moment should ring. */
    boolean counts(long now) {
        if (now < from() || until() > 0 && now >= until()) return false;
        if (!repeats()) return true;
        java.time.ZonedDateTime t = java.time.Instant.ofEpochMilli(now).atZone(zone());
        return on(t.toLocalDate()) && (time == null || !t.toLocalTime().isBefore(time));
    }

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
        if (time == null) return 0;
        if (!repeats()) return from() > now ? from() : 0;
        ZoneId z = zone();
        LocalDate d = java.time.Instant.ofEpochMilli(now).atZone(z).toLocalDate();
        if (date != null && date.isAfter(d)) d = date;
        for (int i = 0; i < 40; i++, d = d.plusDays(1)) { // a month and a little covers every rule
            long at = on(d) ? Zones.millis(d, time, z) : 0;
            if (at > now) return at;
        }
        return 0;
    }

    JSONObject json() throws JSONException {
        return new JSONObject().put("id", id).put("kind", kind).put("text", text).put("place", place)
                .put("lat", lat).put("lng", lng).put("minutes", minutes).put("metres", metres).put("radius", radius)
                .put("date", date == null ? null : date.toString()).put("time", time == null ? null : time.toString())
                .put("every", every).put("days", days).put("on", on).put("sound", sound).put("vibration", vibration)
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
        a.every = o.has("every") ? o.getInt("every") : o.optBoolean("repeat") ? DAILY : ONCE; // version 1.0 had a yes/no
        a.days = o.optInt("days");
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
