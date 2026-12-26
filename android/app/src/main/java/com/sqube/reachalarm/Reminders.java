package com.sqube.reachalarm;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.os.Build;
import android.util.Log;

import androidx.core.content.ContextCompat;
import androidx.core.location.LocationManagerCompat;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingClient;
import com.google.android.gms.location.GeofencingRequest;
import com.google.android.gms.location.LocationServices;

import java.util.Collections;

/** Hands reminders over to the phone, which watches places and times with the app closed. */
final class Reminders {
    interface Failed { void run(Exception e); }

    static Failed onFailed;

    private Reminders() {}

    static boolean allowed(Context c) {
        return ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION)
                == PackageManager.PERMISSION_GRANTED && (Build.VERSION.SDK_INT < 29
                || ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                == PackageManager.PERMISSION_GRANTED);
    }

    static boolean locationOn(Context c) {
        return LocationManagerCompat.isLocationEnabled(c.getSystemService(LocationManager.class));
    }

    static void armAll(Context c, boolean ringIfThere) {
        for (Alarm a : Alarm.all(c)) {
            // After a restart, "ring if there" would repeat a reminder for a place you never left.
            if (a.kind != Alarm.TRAVEL && a.on) arm(c, a, ringIfThere && !a.repeats() && a.date != null);
        }
    }

    /** @param ringIfThere also ring if the phone is already inside the area */
    @SuppressLint("MissingPermission") // checked by allowed()
    static void arm(Context c, Alarm a, boolean ringIfThere) {
        disarm(c, a);
        if (!a.on) return;
        long now = System.currentTimeMillis();
        if (a.kind == Alarm.TIME) {
            long at = a.nextTime(now);
            if (at > 0) Receiver.exact(c, at, Receiver.pending(c, Receiver.CLOCK, a.id));
            return;
        }
        if (a.until() > 0 && now >= a.until()) return;
        if (a.from() > now) { // start watching when its day comes
            Receiver.exact(c, a.from(), Receiver.pending(c, Receiver.WINDOW, a.id));
            return;
        }
        if (!allowed(c)) {
            Log.w("Reminders", "Background location isn't allowed");
            return;
        }
        boolean arrive = a.kind == Alarm.ARRIVE;
        Geofence g = new Geofence.Builder().setRequestId(String.valueOf(a.id))
                .setCircularRegion(a.lat, a.lng, a.radius)
                .setTransitionTypes(arrive ? Geofence.GEOFENCE_TRANSITION_ENTER : Geofence.GEOFENCE_TRANSITION_EXIT)
                .setExpirationDuration(a.until() > 0 ? a.until() - now : Geofence.NEVER_EXPIRE)
                .setNotificationResponsiveness(10_000)
                .build();
        client(c).addGeofences(new GeofencingRequest.Builder()
                        .setInitialTrigger(arrive && ringIfThere ? GeofencingRequest.INITIAL_TRIGGER_ENTER : 0)
                        .addGeofence(g).build(), Receiver.pending(c, Receiver.FENCE, 0))
                .addOnSuccessListener(v -> Log.i("Reminders", "Watching " + a.id))
                .addOnFailureListener(e -> {
                    Log.w("Reminders", "Can't watch " + a.id, e);
                    if (onFailed != null) onFailed.run(e);
                });
    }

    static void disarm(Context c, Alarm a) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        for (String s : new String[]{Receiver.CLOCK, Receiver.WINDOW, Receiver.SNOOZED}) {
            am.cancel(Receiver.pending(c, s, a.id));
        }
        client(c).removeGeofences(Collections.singletonList(String.valueOf(a.id)));
    }

    private static GeofencingClient client(Context c) {
        return LocationServices.getGeofencingClient(c.getApplicationContext());
    }
}
