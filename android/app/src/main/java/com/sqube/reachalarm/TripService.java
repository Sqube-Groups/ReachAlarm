package com.sqube.reachalarm;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;
import androidx.core.location.LocationListenerCompat;

import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;
import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;

import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Follows one journey and rings before the destination, with the screen off or the app closed. */
public class TripService extends Service {
    private static final String START = "start", STOP = "stop", CHANNEL = "trip";
    private static final int NOTE = 1;
    private static final long LOST = 90_000;

    /** The journey in progress, for the map screen; null when there is none. */
    static Alarm active;
    static Eta eta;
    static Location last;
    static long lastFixAt;
    static Runnable onChange;
    static boolean watched; // the app is on screen: update often

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService net = Executors.newSingleThreadExecutor();
    private FusedLocationProviderClient fused;
    private LocationManager manager;
    private PowerManager.WakeLock awake;
    private int interval;
    private long roadAt, startedAt;
    private boolean rang;

    private final LocationListenerCompat raw = this::onFix;
    private final LocationCallback callback = new LocationCallback() {
        @Override public void onLocationResult(LocationResult r) {
            for (Location l : r.getLocations()) onFix(l);
        }
    };
    private final Runnable tick = new Runnable() {
        @Override public void run() { // keeps "no signal" and the clock honest between fixes
            show();
            handler.postDelayed(this, 30_000);
        }
    };

    static void start(Context c, int id) {
        Alarm.prefs(c).edit().putInt("trip", id).putLong("trip_backup", 0).apply();
        ContextCompat.startForegroundService(c, new Intent(c, TripService.class).setAction(START));
    }

    static void stop(Context c) {
        clear(c);
        c.stopService(new Intent(c, TripService.class));
    }

    private static void clear(Context c) {
        Alarm.prefs(c).edit().remove("trip").remove("trip_backup").apply();
        c.getSystemService(AlarmManager.class).cancel(Receiver.pending(c, Receiver.BACKUP, 0));
        active = null;
        eta = null;
    }

    /** After a restart or update: carry on with the journey if there was one. */
    static void resume(Context c) {
        int id = Alarm.prefs(c).getInt("trip", 0);
        if (id == 0 || active != null) return;
        try {
            ContextCompat.startForegroundService(c, new Intent(c, TripService.class).setAction(START));
        } catch (IllegalStateException e) { // not allowed from the background: say so loudly instead
            Log.w("Trip", "Can't resume", e);
            RingService.ring(c, id, c.getString(R.string.ring_restarted));
            clear(c);
        }
    }

    /**
     * Safety net, set for just after the expected ring. If fixes are still coming the service is in charge; if the
     * signal is lost or the phone killed the service, ring anyway rather than let the stop go by.
     */
    static void onBackup(Context c) {
        int id = Alarm.prefs(c).getInt("trip", 0);
        if (id == 0) return;
        if (active != null && SystemClock.elapsedRealtime() - lastFixAt < LOST) return;
        RingService.ring(c, id, c.getString(R.string.ring_lost));
        stop(c);
    }

    @Override public void onCreate() {
        NotificationChannel ch = new NotificationChannel(CHANNEL, getString(R.string.channel_trip),
                NotificationManager.IMPORTANCE_LOW);
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
        manager = getSystemService(LocationManager.class);
        if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this) == ConnectionResult.SUCCESS) {
            fused = LocationServices.getFusedLocationProviderClient(this);
        }
        awake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "reach:trip");
    }

    @SuppressLint("WakelockTimeout") // held exactly as long as the journey; released in onDestroy
    @Override public int onStartCommand(Intent i, int flags, int startId) {
        int id = Alarm.prefs(this).getInt("trip", 0);
        Alarm a = id == 0 ? null : Alarm.get(this, id);
        try {
            ServiceCompat.startForeground(this, NOTE, note(a), Build.VERSION.SDK_INT >= 29
                    ? ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION : 0);
        } catch (IllegalStateException | SecurityException e) {
            Log.w("Trip", "Can't run in the background", e);
            stopSelf(); // the backup alarm still rings
            return START_NOT_STICKY;
        }
        if (a == null || ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
                != PackageManager.PERMISSION_GRANTED) {
            clear(this);
            stopSelf();
            return START_NOT_STICKY;
        }
        active = a;
        eta = new Eta(a.lat, a.lng, a.metres > 0 ? 0 : a.minutes * 60, a.metres);
        rang = false;
        roadAt = 0;
        startedAt = SystemClock.elapsedRealtime();
        lastFixAt = startedAt;
        if (!awake.isHeld()) awake.acquire();
        interval = 0;
        listen(watched ? 3 : 5);
        handler.removeCallbacks(tick);
        handler.post(tick);
        return START_STICKY;
    }

    @SuppressLint("MissingPermission") // checked in onStartCommand
    private void listen(int seconds) {
        if (seconds == interval) return;
        interval = seconds;
        Log.i("Trip", "Position every " + seconds + " s");
        long ms = seconds * 1000L;
        if (fused != null) {
            fused.requestLocationUpdates(new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, ms)
                    .setMinUpdateIntervalMillis(ms / 2).setWaitForAccurateLocation(false).build(),
                    callback, Looper.getMainLooper());
        }
        try { // straight from GPS too, in case Google's service is missing or stuck
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, ms, 0, raw, Looper.getMainLooper());
        } catch (IllegalArgumentException | SecurityException e) {
            Log.w("Trip", "No GPS provider", e);
        }
    }

    private void onFix(Location l) {
        if (l == null || active == null || rang) return;
        long age = SystemClock.elapsedRealtimeNanos() - l.getElapsedRealtimeNanos();
        if (age > 30_000_000_000L) return; // remembered from before
        last = l;
        lastFixAt = SystemClock.elapsedRealtime();
        Eta.Ring r = eta.update(l.getElapsedRealtimeNanos() / 1e9, l.getLatitude(), l.getLongitude(),
                l.hasAccuracy() ? l.getAccuracy() : 50);
        if (r != Eta.Ring.NO) {
            ring(r);
            return;
        }
        listen(watched ? Math.min(3, eta.intervalSeconds()) : eta.intervalSeconds());
        backup();
        checkRoad(l);
        show();
    }

    private void ring(Eta.Ring r) {
        rang = true;
        String text;
        if (r == Eta.Ring.TIME) text = getString(R.string.ring_minutes, Text.minutes(this, eta.eta), Text.distance(this, eta.road));
        else if (r == Eta.Ring.PASSED) text = getString(R.string.ring_passed);
        else text = getString(R.string.ring_distance, Text.distance(this, eta.straight));
        Log.i("Trip", "Ring " + r + " eta=" + Math.round(eta.eta) + " straight=" + Math.round(eta.straight));
        RingService.ring(this, active.id, text);
        clear(this);
        stopSelf();
    }

    private void backup() {
        double in = eta.ringIn();
        if (in < 0) return;
        long at = System.currentTimeMillis() + (long) (in * 1000) + LOST + 30_000;
        long set = Alarm.prefs(this).getLong("trip_backup", 0);
        if (Math.abs(at - set) < 60_000) return;
        Alarm.prefs(this).edit().putLong("trip_backup", at).apply();
        Receiver.exact(this, at, Receiver.pending(this, Receiver.BACKUP, 0));
    }

    /** Roads bend: every few minutes, ask how long the rest of the road really is. */
    private void checkRoad(Location l) {
        long now = SystemClock.elapsedRealtime();
        if (roadAt != 0 && now - roadAt < 180_000 || eta.straight < 500) return;
        roadAt = now;
        Eta mine = eta;
        double la = l.getLatitude(), ln = l.getLongitude();
        net.execute(() -> {
            try {
                Roads road = Roads.between(la, ln, mine.lat, mine.lng);
                handler.post(() -> mine.setRoad(la, ln, road.metres));
            } catch (IOException e) {
                Log.i("Trip", "Road length unknown, estimating"); // offline is normal on a journey
            }
        });
    }

    static boolean lost() {
        return active != null && SystemClock.elapsedRealtime() - lastFixAt > LOST;
    }

    private void show() {
        if (active == null) return;
        getSystemService(NotificationManager.class).notify(NOTE, note(active));
        if (onChange != null) onChange.run();
    }

    private Notification note(Alarm a) {
        String text = a == null ? "" : lost() ? getString(R.string.no_signal) : Text.live(this, eta);
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_alarm)
                .setContentTitle(a == null ? getString(R.string.ui_app_name) : getString(R.string.trip_to, a.place))
                .setContentText(text)
                .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
                .setColor(getColor(R.color.launcher_bg))
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                        PendingIntent.FLAG_IMMUTABLE));
        return b.build();
    }

    @Override public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        manager.removeUpdates(raw);
        if (fused != null) fused.removeLocationUpdates(callback);
        net.shutdownNow();
        if (awake.isHeld()) awake.release();
        active = null; // if the phone killed us, the stored journey and backup alarm remain
        if (onChange != null) onChange.run();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
