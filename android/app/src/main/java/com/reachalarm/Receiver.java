package com.reachalarm;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.location.LocationManager;
import android.os.Build;
import android.util.Log;

import com.google.android.gms.location.Geofence;
import com.google.android.gms.location.GeofencingEvent;

/** Woken by the phone when a place is reached or left, a time comes, or the phone restarts. */
public class Receiver extends BroadcastReceiver {
    static final String FENCE = "com.reachalarm.FENCE", CLOCK = "com.reachalarm.CLOCK",
            WINDOW = "com.reachalarm.WINDOW", SNOOZED = "com.reachalarm.SNOOZED", BACKUP = "com.reachalarm.BACKUP";
    private static final long QUIET = 10 * 60_000; // walking along the edge of an area must not ring again and again

    @Override public void onReceive(Context c, Intent i) {
        String action = i.getAction();
        if (action == null) return;
        Log.i("Receiver", action);
        int id = i.getIntExtra("id", 0);
        switch (action) {
            case FENCE:
                fence(c, GeofencingEvent.fromIntent(i));
                break;
            case CLOCK: {
                Alarm a = Alarm.get(c, id);
                if (a == null || !a.on) return;
                RingService.ring(c, id, a.place.isEmpty() ? "" : a.place);
                if (a.repeat) Reminders.arm(c, a, false);
                break;
            }
            case WINDOW: {
                Alarm a = Alarm.get(c, id);
                if (a != null && a.on) Reminders.arm(c, a, true);
                break;
            }
            case SNOOZED: {
                Alarm a = Alarm.get(c, id);
                if (a != null) RingService.ring(c, id, a.text.isEmpty() ? c.getString(R.string.ring_again) : a.place);
                break;
            }
            case BACKUP:
                TripService.onBackup(c);
                break;
            case Intent.ACTION_BOOT_COMPLETED:
            case Intent.ACTION_MY_PACKAGE_REPLACED:
                Reminders.armAll(c, true);
                TripService.resume(c);
                break;
            case Intent.ACTION_TIME_CHANGED:
            case Intent.ACTION_TIMEZONE_CHANGED:
                Reminders.armAll(c, false);
                break;
            case LocationManager.PROVIDERS_CHANGED_ACTION: // turning location off forgets every area
                if (Reminders.locationOn(c)) Reminders.armAll(c, true);
                break;
            default:
        }
    }

    private static void fence(Context c, GeofencingEvent e) {
        if (e == null || e.hasError() || e.getTriggeringGeofences() == null) {
            Log.w("Receiver", "Area event failed: " + (e == null ? "empty" : e.getErrorCode()));
            return;
        }
        boolean entered = e.getGeofenceTransition() == Geofence.GEOFENCE_TRANSITION_ENTER;
        long now = System.currentTimeMillis();
        for (Geofence g : e.getTriggeringGeofences()) {
            Alarm a = Alarm.get(c, Integer.parseInt(g.getRequestId()));
            if (a == null || !a.on || a.kind != (entered ? Alarm.ARRIVE : Alarm.LEAVE)) continue;
            if (now < a.from() || a.until() > 0 && now >= a.until() || now - a.lastRang < QUIET) continue;
            RingService.ring(c, a.id, c.getString(entered ? R.string.ring_arrived : R.string.ring_left, a.place));
        }
    }

    static PendingIntent pending(Context c, String action, int id) {
        Intent i = new Intent(c, Receiver.class).setAction(action).putExtra("id", id);
        // Google fills in the event, so only that one may be changeable.
        int change = action.equals(FENCE) && Build.VERSION.SDK_INT >= 31
                ? PendingIntent.FLAG_MUTABLE : action.equals(FENCE) ? 0 : PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, id, i, PendingIntent.FLAG_UPDATE_CURRENT | change);
    }

    static void exact(Context c, long at, PendingIntent p) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
        } else {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p);
        }
    }
}
