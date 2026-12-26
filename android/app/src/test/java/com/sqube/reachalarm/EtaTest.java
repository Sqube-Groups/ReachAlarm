package com.sqube.reachalarm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Random;

/** Simulated journeys along a straight road to Cubbon Park, checking how early the alarm really rings. */
public class EtaTest {
    private static final double LAT = 12.9763, LNG = 77.5929;
    private static final double DEG = 111195; // metres per degree of latitude

    interface Speed { double at(double t, double left); }

    private double leftAtRing, secondsLeft;

    /** Drives until it rings, then measures the real time that was left. */
    private Eta.Ring drive(Eta e, double metres, Speed speed, double noise, double gapFrom, double gapTo) {
        Random r = new Random(7);
        double left = metres, nextFix = 0;
        for (double t = 0; t < 40_000; t++) {
            left -= speed.at(t, left);
            if (left < -5000) return Eta.Ring.NO;
            if (t < nextFix || t > gapFrom && t < gapTo) continue;
            Eta.Ring ring = e.update(t, LAT + left / DEG + r.nextGaussian() * noise / DEG,
                    LNG + r.nextGaussian() * noise / DEG, Math.max(5, noise * 1.5));
            nextFix = t + e.intervalSeconds();
            if (ring == Eta.Ring.NO) continue;
            leftAtRing = left;
            secondsLeft = 0;
            for (double l = left, u = t; l > 0 && secondsLeft < 40_000; secondsLeft++) l -= speed.at(++u, l);
            return ring;
        }
        return Eta.Ring.NO;
    }

    private static Eta byTime(int minutes) {
        Eta e = new Eta(LAT, LNG, minutes * 60, 0);
        e.setRoad(LAT + 0.5, LNG, 0.5 * DEG);
        return e;
    }

    private void minutesLeft(double low, double high) {
        assertTrue("rang " + secondsLeft / 60 + " min before", secondsLeft / 60 >= low && secondsLeft / 60 <= high);
    }

    @Test public void steadyBus() {
        assertEquals(Eta.Ring.TIME, drive(byTime(10), 40_000, (t, l) -> 11, 8, 0, 0));
        minutesLeft(9.3, 11);
    }

    @Test public void cityBusWithStops() { // 30 seconds at a stop every 2 minutes
        assertEquals(Eta.Ring.TIME, drive(byTime(10), 25_000, (t, l) -> t % 120 < 90 ? 9 : 0, 10, 0, 0));
        minutesLeft(9, 14);
    }

    @Test public void fastTrainThatStandsForTenMinutes() {
        assertEquals(Eta.Ring.TIME, drive(byTime(15), 90_000, (t, l) -> t > 1500 && t < 2100 ? 0 : 28, 15, 0, 0));
        minutesLeft(14, 18);
    }

    @Test public void slowCityThenHighway() {
        assertEquals(Eta.Ring.TIME, drive(byTime(10), 40_000, (t, l) -> t < 1500 ? 4 : 25, 8, 0, 0));
        minutesLeft(8, 11);
    }

    @Test public void slowsDownNearTheEnd() { // rings early rather than late
        assertEquals(Eta.Ring.TIME, drive(byTime(10), 40_000, (t, l) -> l > 8000 ? 20 : 8, 8, 0, 0));
        minutesLeft(9.5, 22); // nobody can know about the slow part beforehand
    }

    @Test public void walking() {
        assertEquals(Eta.Ring.TIME, drive(byTime(5), 3_000, (t, l) -> 1.3, 5, 0, 0));
        minutesLeft(4, 7);
    }

    @Test public void trainRunsStraighterThanTheRoad() { // the car road is nearly twice as long
        Eta e = new Eta(LAT, LNG, 600, 0);
        e.setRoad(LAT + 0.5, LNG, 0.9 * DEG);
        assertEquals(Eta.Ring.TIME, drive(e, 60_000, (t, l) -> 22, 10, 0, 0));
        minutesLeft(9.3, 11);
    }

    @Test public void byDistance() {
        assertEquals(Eta.Ring.DISTANCE, drive(new Eta(LAT, LNG, 0, 2000), 30_000, (t, l) -> 20, 8, 0, 0));
        assertEquals(2000, leftAtRing, 150);
    }

    @Test public void standingStillNeverRings() {
        assertEquals(Eta.Ring.NO, drive(byTime(10), 5_000, (t, l) -> 0, 12, 0, 0));
    }

    @Test public void signalBackOnlyAfterTheStop() {
        Eta e = new Eta(LAT, LNG, 0, 500);
        assertEquals(Eta.Ring.NO, e.update(0, LAT + 1400 / DEG, LNG, 10));
        assertEquals(Eta.Ring.PASSED, e.update(200, LAT - 2300 / DEG, LNG, 10));
    }

    @Test public void tunnelBeforeTheStop() { // no signal for 5 minutes, back just before the alarm point
        assertEquals(Eta.Ring.TIME, drive(byTime(10), 40_000, (t, l) -> 15, 8, 1600, 1900));
        minutesLeft(8.5, 11);
    }

    @Test public void vagueAndImpossibleFixesAreIgnored() {
        Eta e = byTime(10);
        assertEquals(Eta.Ring.NO, e.update(0, LAT + 0.3, LNG, 10));
        assertEquals(Eta.Ring.NO, e.update(10, LAT + 0.001, LNG, 1500));
        assertEquals(Eta.Ring.NO, e.update(20, LAT + 0.001, LNG, 10));
    }

    @Test public void zones() {
        assertEquals("Asia/Kolkata", Zones.at(12.9763, 77.5929).getId());
        assertEquals("Asia/Dubai", Zones.at(25.2048, 55.2708).getId());
        assertEquals("America/New_York", Zones.at(40.7128, -74.0060).getId());
        assertEquals("Europe/London", Zones.at(51.5074, -0.1278).getId());
    }
}
