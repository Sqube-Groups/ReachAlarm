package com.sqube.reachalarm;

import android.content.Context;
import android.text.format.DateFormat;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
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
        return z.getId().substring(z.getId().lastIndexOf('/') + 1).replace('_', ' ');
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

    /** "Today", "Tomorrow" or the date. */
    static String nearDay(Context c, java.time.LocalDate d, ZoneId z) {
        long away = java.time.temporal.ChronoUnit.DAYS.between(java.time.LocalDate.now(z), d);
        return away == 0 ? c.getString(R.string.today) : away == 1 ? c.getString(R.string.tomorrow) : day(d);
    }

    /** "in 2 h 10 min", "in 3 days" */
    static String in(Context c, long ms) {
        long m = Math.max(1, (ms + 59_999) / 60_000);
        if (m >= 24 * 60) {
            int days = (int) Math.round(m / 1440.0);
            return c.getString(R.string.in, c.getResources().getQuantityString(R.plurals.days, days, days));
        }
        return c.getString(R.string.in, m >= 60 && m % 60 == 0 ? c.getString(R.string.hours_only, m / 60) : minutes(c, m * 60));
    }

    /** How often, in words; empty for once. */
    static String every(Context c, Alarm a) {
        switch (a.every) {
            case Alarm.DAILY: return c.getString(a.kind == Alarm.TIME ? R.string.every_day : R.string.every_time);
            case Alarm.MONTHLY: return a.date == null ? "" : c.getString(R.string.every_month, a.date.getDayOfMonth());
            case Alarm.WEEKLY:
                if (a.days == Alarm.ALL_DAYS) return c.getString(R.string.every_day);
                if (a.days == Alarm.WEEKDAYS) return c.getString(R.string.weekdays);
                if (a.days == Alarm.WEEKEND) return c.getString(R.string.weekends);
                StringBuilder b = new StringBuilder();
                for (java.time.DayOfWeek d : java.time.DayOfWeek.values()) {
                    if ((a.days >> (d.getValue() - 1) & 1) == 0) continue;
                    if (b.length() > 0) b.append(", ");
                    b.append(d.getDisplayName(java.time.format.TextStyle.SHORT, Locale.getDefault()));
                }
                return b.toString();
            default: return "";
        }
    }

    /** One line about an alarm: when or where, and how often. */
    static String summary(Context c, Alarm a) {
        return a.repeats() ? where(c, a) + " · " + every(c, a) : where(c, a);
    }

    /** The same without how often. */
    static String where(Context c, Alarm a) {
        if (a.kind == Alarm.TRAVEL) return lead(c, a);
        List<String> parts = new ArrayList<>();
        boolean clock = a.kind == Alarm.TIME;
        if (clock && a.time != null) parts.add(clock(c, a.time));
        if (!clock) parts.add(c.getString(a.kind == Alarm.ARRIVE ? R.string.sum_arrive : R.string.sum_leave, a.place));
        if (!a.repeats() && a.date != null) parts.add(nearDay(c, a.date, a.zone()));
        if (!clock && a.time != null) parts.add(c.getString(R.string.after_clock, clock(c, a.time)));
        if (a.time != null && Zones.differs(a.zone(), System.currentTimeMillis())) {
            parts.add(c.getString(R.string.zone_note, zone(a.zone())));
        }
        return String.join(" · ", parts);
    }
}
