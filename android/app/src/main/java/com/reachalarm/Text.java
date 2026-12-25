package com.reachalarm;

import android.content.Context;
import android.text.format.DateFormat;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Locale;

/** Distances, times and one-line summaries in plain words. */
final class Text {
    private Text() {}

    static String distance(Context c, double m) {
        if (m < 950) return c.getString(R.string.metres, (int) Math.max(10, Math.round(m / 10) * 10));
        if (m < 9950) return c.getString(R.string.km_one, m / 1000);
        return c.getString(R.string.km, Math.round(m / 1000));
    }

    static String minutes(Context c, double seconds) {
        int m = (int) Math.max(1, Math.round(seconds / 60));
        if (m < 60) return c.getResources().getQuantityString(R.plurals.minutes, m, m);
        return c.getString(R.string.hours, m / 60, m % 60);
    }

    static String clock(Context c, LocalTime t) {
        return t.format(DateTimeFormatter.ofPattern(DateFormat.is24HourFormat(c) ? "HH:mm" : "h:mm a", Locale.getDefault()));
    }

    /** Clock time at the destination, with the zone named when it isn't the phone's own. */
    static String arrival(Context c, long at, double lat, double lng) {
        ZoneId z = Zones.at(lat, lng);
        String t = clock(c, Instant.ofEpochMilli(at).atZone(z).toLocalTime());
        return Zones.differs(z, at) ? c.getString(R.string.local_time, t, zone(z)) : t;
    }

    static String zone(ZoneId z) {
        String city = z.getId().substring(z.getId().lastIndexOf('/') + 1).replace('_', ' ');
        return city + ", " + z.getDisplayName(TextStyle.SHORT, Locale.getDefault());
    }

    static String live(Context c, Eta e) {
        if (e == null || e.straight < 0) return c.getString(R.string.finding_you);
        if (e.eta < 0) return c.getString(R.string.waiting_to_move, distance(c, e.road));
        return c.getString(R.string.live, distance(c, e.road), minutes(c, e.eta));
    }

    static String lead(Context c, Alarm a) {
        return a.metres > 0 ? c.getString(R.string.lead_before, distance(c, a.metres))
                : c.getString(R.string.lead_before, minutes(c, a.minutes * 60));
    }

    static String day(java.time.LocalDate d) {
        return d.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault()));
    }

    /** One line under each entry of the list. */
    static String summary(Context c, Alarm a) {
        if (a.kind == Alarm.TRAVEL) return lead(c, a);
        StringBuilder b = new StringBuilder();
        if (a.kind == Alarm.ARRIVE) b.append(c.getString(R.string.sum_arrive, a.place));
        else if (a.kind == Alarm.LEAVE) b.append(c.getString(R.string.sum_leave, a.place));
        if (a.date != null) {
            if (b.length() > 0) b.append(" · ");
            if (a.kind == Alarm.TIME && a.repeat) b.append(c.getString(R.string.every_day));
            else b.append(day(a.date));
            if (a.time != null) b.append(a.kind == Alarm.TIME ? ", " : " " + c.getString(R.string.from_time) + " ")
                    .append(clock(c, a.time));
            if (Zones.differs(a.zone(), a.from())) b.append(" (").append(zone(a.zone())).append(')');
        }
        if (a.kind != Alarm.TIME && a.repeat) b.append(" · ").append(c.getString(R.string.every_time));
        return b.toString();
    }
}
