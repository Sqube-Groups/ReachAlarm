package com.sqube.reachalarm;

import com.skedgo.converter.TimezoneMapper;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

/** Time zone of any point on the map, offline. */
final class Zones {
    private Zones() {}

    static ZoneId at(double lat, double lng) {
        try {
            return ZoneId.of(TimezoneMapper.latLngToTimezoneString(lat, lng));
        } catch (DateTimeException | ArrayIndexOutOfBoundsException e) { // open sea, or a name this phone doesn't know
            return ZoneId.systemDefault();
        }
    }

    static boolean differs(ZoneId zone, long at) {
        Instant i = Instant.ofEpochMilli(at);
        return !zone.getRules().getOffset(i).equals(ZoneId.systemDefault().getRules().getOffset(i));
    }

    static long millis(LocalDate date, LocalTime time, ZoneId zone) {
        return date.atTime(time).atZone(zone).toInstant().toEpochMilli();
    }
}
