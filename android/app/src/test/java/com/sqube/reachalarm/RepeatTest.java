package com.sqube.reachalarm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/** When repeating reminders ring next. 26 December 2026 is a Saturday. */
public class RepeatTest {
    private static Alarm alarm(int kind, int every, int days, String date, String time) {
        Alarm a = new Alarm();
        a.kind = kind;
        a.place = "Cubbon Park";
        a.lat = 12.9763;
        a.lng = 77.5929;
        a.every = every;
        a.days = days;
        a.date = date == null ? null : LocalDate.parse(date);
        a.time = time == null ? null : LocalTime.parse(time);
        return a;
    }

    private static long at(Alarm a, String t) { return LocalDateTime.parse(t).atZone(a.zone()).toInstant().toEpochMilli(); }

    private static void next(Alarm a, String now, String want) {
        long n = a.nextTime(at(a, now));
        assertEquals(want, n == 0 ? "never" : Instant.ofEpochMilli(n).atZone(a.zone()).toLocalDateTime().toString());
    }

    @Test public void once() {
        Alarm a = alarm(Alarm.TIME, Alarm.ONCE, 0, "2026-12-26", "18:00");
        next(a, "2026-12-26T10:00", "2026-12-26T18:00");
        next(a, "2026-12-26T18:00", "never");
    }

    @Test public void daily() {
        Alarm a = alarm(Alarm.TIME, Alarm.DAILY, 0, null, "07:30");
        next(a, "2026-12-26T07:00", "2026-12-26T07:30");
        next(a, "2026-12-26T07:30", "2026-12-27T07:30");
        a.date = LocalDate.parse("2027-01-05");
        next(a, "2026-12-26T07:00", "2027-01-05T07:30");
    }

    @Test public void weekly() {
        next(alarm(Alarm.TIME, Alarm.WEEKLY, Alarm.WEEKDAYS, null, "07:30"), "2026-12-25T08:00", "2026-12-28T07:30");
        next(alarm(Alarm.TIME, Alarm.WEEKLY, 1 << 5, null, "07:30"), "2026-12-26T07:30", "2027-01-02T07:30");
    }

    @Test public void monthly() {
        Alarm a = alarm(Alarm.TIME, Alarm.MONTHLY, 0, "2026-12-31", "09:00");
        next(a, "2026-12-26T10:00", "2026-12-31T09:00");
        next(a, "2027-01-31T09:00", "2027-02-28T09:00"); // short month: its last day
        next(a, "2027-02-28T09:00", "2027-03-31T09:00");
        next(alarm(Alarm.TIME, Alarm.MONTHLY, 0, "2026-12-01", "09:00"), "2026-12-01T09:00", "2027-01-01T09:00");
    }

    @Test public void placesOnChosenDays() {
        Alarm a = alarm(Alarm.LEAVE, Alarm.WEEKLY, Alarm.WEEKDAYS, null, "17:00");
        assertTrue(a.counts(at(a, "2026-12-28T17:30")));
        assertFalse("too early", a.counts(at(a, "2026-12-28T13:00")));
        assertFalse("Saturday", a.counts(at(a, "2026-12-26T17:30")));
        assertTrue(alarm(Alarm.ARRIVE, Alarm.DAILY, 0, null, null).counts(at(a, "2026-12-26T03:00")));
        assertTrue(alarm(Alarm.ARRIVE, Alarm.ONCE, 0, null, null).counts(at(a, "2026-12-26T03:00")));
        assertFalse(alarm(Alarm.ARRIVE, Alarm.ONCE, 0, "2026-12-27", null).counts(at(a, "2026-12-26T03:00")));
    }

    @Test public void readsVersionOneAndItself() throws Exception {
        JSONObject old = alarm(Alarm.TIME, Alarm.ONCE, 0, "2026-12-26", "07:30").json();
        old.remove("every");
        old.remove("days");
        assertEquals(Alarm.DAILY, Alarm.from(old.put("repeat", true)).every);
        assertEquals(Alarm.ONCE, Alarm.from(old.put("repeat", false)).every);
        Alarm a = Alarm.from(alarm(Alarm.TIME, Alarm.WEEKLY, 21, null, "07:30").json());
        assertEquals(Alarm.WEEKLY, a.every);
        assertEquals(21, a.days);
    }
}
