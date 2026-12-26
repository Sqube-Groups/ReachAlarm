package com.sqube.reachalarm;

import java.util.ArrayDeque;

/**
 * Decides when a travel alarm rings, from GPS fixes alone. No Android classes, so it can be tested by simulation.
 * Whenever the numbers are uncertain it leans towards ringing early: a missed stop is worse than a short wait.
 */
final class Eta {
    enum Ring { NO, TIME, DISTANCE, HERE, PASSED }

    private static final double WINDOW = 300, RECENT = 60;
    static final double HERE_METRES = 250;

    final double lat, lng;
    /** One of these is zero. */
    final int leadSeconds, leadMetres;

    private static final class Sample {
        final double t, odo, left;
        Sample(double t, double odo, double left) { this.t = t; this.odo = odo; this.left = left; }
    }

    private final ArrayDeque<Sample> samples = new ArrayDeque<>();
    private double anchorLat, anchorLng, odo, lastT = Double.NaN;
    private double factor = 1.3; // road length / straight line, until the real road is known
    private double nearest = Double.MAX_VALUE;
    /** Last speed while really moving: a train standing at a signal has not become infinitely slow. */
    private double cruise;
    /** Last rate at which the straight line was shrinking. */
    private double closing;

    /** Straight line and estimated road distance left, metres. */
    double straight = -1, road = -1;
    /** Average metres per second over the last minutes, stops included. */
    double speed;
    /** Seconds to the destination, or -1 before there is any movement to judge by. */
    double eta = -1;

    Eta(double lat, double lng, int leadSeconds, int leadMetres) {
        this.lat = lat;
        this.lng = lng;
        this.leadSeconds = leadSeconds;
        this.leadMetres = leadMetres;
    }

    /** Tells how long the road from this point really is. */
    void setRoad(double fromLat, double fromLng, double metres) {
        double s = metres(fromLat, fromLng, lat, lng);
        if (s > 300) factor = Math.max(1, Math.min(3, metres / s));
    }

    /** @param t seconds on a steady clock */
    Ring update(double t, double la, double ln, double accuracy) {
        double d = metres(la, ln, lat, lng);
        if (!Double.isNaN(lastT) && t - lastT < 0.5) return Ring.NO;
        if (accuracy > 200 && accuracy > d / 10) return Ring.NO; // too vague to act on this close
        if (Double.isNaN(lastT)) {
            anchorLat = la;
            anchorLng = ln;
        } else {
            double step = metres(anchorLat, anchorLng, la, ln);
            if (step / Math.max(1, t - lastT) > 350 && step > 2000) return Ring.NO; // glitch, not travel
            // Ignore wobble while standing still; slow walking still adds up.
            if (step > 10 + Math.min(accuracy, 40)) {
                odo += step;
                anchorLat = la;
                anchorLng = ln;
            }
        }
        lastT = t;
        samples.addLast(new Sample(t, odo, d));
        while (samples.size() > 2 && t - second().t >= WINDOW) samples.removeFirst();

        straight = d;
        road = d * factor;
        speed = averageSpeed(t);
        if (speed >= 0.6) cruise = speed;
        Sample first = samples.peekFirst();
        if (speed >= 0.6 && t - first.t >= 60) closing = (first.left - d) / (t - first.t);
        eta = cruise > 0 ? road / cruise : -1;
        // The road is the one for cars. A train often runs straighter, so believe the approach itself when it is faster.
        if (eta >= 0 && closing > 0.6) eta = Math.min(eta, d / closing);

        nearest = Math.min(nearest, d);
        if (leadMetres > 0 && d <= leadMetres) return Ring.DISTANCE;
        if (d <= HERE_METRES) return Ring.HERE;
        if (leadSeconds > 0 && eta >= 0 && eta <= leadSeconds) return Ring.TIME;
        if (nearest < 1500 && d > nearest + 800) return Ring.PASSED;
        return Ring.NO;
    }

    private Sample second() {
        java.util.Iterator<Sample> i = samples.iterator();
        i.next();
        return i.next();
    }

    private double averageSpeed(double t) {
        Sample first = samples.peekFirst();
        double span = t - first.t;
        if (span < 20) return 0;
        double all = (odo - first.odo) / span;
        Sample from = first;
        for (Sample s : samples) {
            if (t - s.t < RECENT) break;
            from = s;
        }
        double recent = (odo - from.odo) / (t - from.t);
        return Math.max(all, (all + recent) / 2); // speeding up counts at once, slowing down gradually
    }

    /** Seconds until it should ring at the present speed, or -1 if unknown. */
    double ringIn() {
        if (eta < 0) return -1;
        return Math.max(0, leadMetres > 0 ? (straight - leadMetres) / cruise : eta - leadSeconds);
    }

    /** How often to ask for the position: rarely when far away, to save battery. */
    int intervalSeconds() {
        double r = ringIn();
        return r < 0 ? 10 : r > 3600 ? 60 : r > 1200 ? 30 : r > 300 ? 10 : 4;
    }

    static double metres(double la1, double ln1, double la2, double ln2) {
        double p1 = Math.toRadians(la1), p2 = Math.toRadians(la2);
        double a = Math.pow(Math.sin((p2 - p1) / 2), 2)
                + Math.cos(p1) * Math.cos(p2) * Math.pow(Math.sin(Math.toRadians(ln2 - ln1) / 2), 2);
        return 2 * 6371008.8 * Math.asin(Math.min(1, Math.sqrt(a)));
    }
}
