package com.sqube.reachalarm;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.core.content.ContextCompat;

/** Rings until the user answers. Runs on its own so that nothing else can cut the sound short. */
public class RingService extends Service {
    static final String STOP = "com.sqube.reachalarm.RING_STOP", SNOOZE = "com.sqube.reachalarm.RING_SNOOZE";
    private static final String CHANNEL = "ring", MISSED = "missed";
    private static final int NOTE = 2, MISSED_NOTE = 3;
    private static final long LONGEST = 10 * 60_000;

    /** What is ringing now, for the full-screen page; null when quiet. */
    static Alarm ringing;
    static String message = "";
    static Runnable onEnd;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable giveUp = () -> {
        missed();
        end();
    };
    /** Extra safety: if the screen is still dark after two seconds, ask the phone again to open the page. */
    private final Runnable insist = new Runnable() {
        @Override public void run() {
            if (ringing == null || asked++ >= 3 || RingActivity.visible
                    || getSystemService(PowerManager.class).isInteractive()) return;
            Log.w("Ring", "Page didn't open, asking again");
            getSystemService(NotificationManager.class).notify(NOTE, note());
            handler.postDelayed(this, 2000);
        }
    };
    private int asked;
    private Sounds sounds;
    private PowerManager.WakeLock awake;

    static void ring(Context c, int id, String message) {
        ContextCompat.startForegroundService(c, new Intent(c, RingService.class)
                .putExtra("id", id).putExtra("message", message));
    }

    static int snoozeMinutes(Alarm a) { return a.kind == Alarm.TRAVEL ? 2 : 10; }

    @Override public void onCreate() {
        sounds = new Sounds(this);
        NotificationManager nm = getSystemService(NotificationManager.class);
        NotificationChannel ch = new NotificationChannel(CHANNEL, getString(R.string.channel_ring),
                NotificationManager.IMPORTANCE_HIGH);
        ch.setSound(null, null); // played by this service, on the alarm channel
        ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
        nm.createNotificationChannel(ch);
        nm.createNotificationChannel(new NotificationChannel(MISSED, getString(R.string.channel_missed),
                NotificationManager.IMPORTANCE_DEFAULT));
    }

    @Override public int onStartCommand(Intent i, int flags, int startId) {
        String action = i == null ? STOP : i.getAction();
        if (STOP.equals(action) || SNOOZE.equals(action)) {
            if (ringing != null && SNOOZE.equals(action)) snooze();
            end();
            return START_NOT_STICKY;
        }
        Alarm a = Alarm.get(this, i.getIntExtra("id", 0));
        if (a != null) {
            if (ringing != null && ringing.id != a.id) missed(); // two at once: keep a note of the first
            ringing = a;
            message = i.getStringExtra("message");
        }
        // Must be called after every startForegroundService, even if the alarm was deleted meanwhile.
        ServiceCompat.startForeground(this, NOTE, note(), Build.VERSION.SDK_INT >= 29
                ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK : 0);
        if (a == null) {
            if (ringing == null) end();
            return START_NOT_STICKY;
        }
        Log.i("Ring", "Ringing " + a.id + ": " + message);
        a.lastRang = System.currentTimeMillis();
        if (a.kind != Alarm.TRAVEL && !a.repeats()) a.on = false;
        Alarm.put(this, a);
        if (awake == null) {
            awake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "reach:ring");
            awake.acquire(LONGEST + 5000);
        }
        sounds.start(a.sound, a.vibration);
        handler.removeCallbacks(giveUp);
        handler.postDelayed(giveUp, LONGEST);
        asked = 0;
        handler.removeCallbacks(insist);
        handler.postDelayed(insist, 2000);
        return START_NOT_STICKY;
    }

    private Notification note() {
        PendingIntent open = PendingIntent.getActivity(this, 1, new Intent(this, RingActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_alarm)
                .setContentTitle(ringing == null ? getString(R.string.ui_app_name) : ringing.title())
                .setContentText(message)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setColor(getColor(R.color.launcher_bg))
                .setContentIntent(open)
                .setFullScreenIntent(open, true)
                .addAction(0, getString(R.string.stop), service(STOP));
        if (ringing != null) b.addAction(0, getString(R.string.snooze, snoozeMinutes(ringing)), service(SNOOZE));
        return b.build();
    }

    private PendingIntent service(String action) {
        return PendingIntent.getService(this, 0, new Intent(this, RingService.class).setAction(action),
                PendingIntent.FLAG_IMMUTABLE);
    }

    private void snooze() {
        long at = System.currentTimeMillis() + snoozeMinutes(ringing) * 60_000L;
        Receiver.exact(this, at, Receiver.pending(this, Receiver.SNOOZED, ringing.id));
    }

    /** Leaves a normal notification, so that an unanswered alarm isn't lost. */
    private void missed() {
        getSystemService(NotificationManager.class).notify(MISSED_NOTE + ringing.id, new NotificationCompat.Builder(this, MISSED)
                .setSmallIcon(R.drawable.ic_alarm).setContentTitle(ringing.title()).setContentText(message)
                .setAutoCancel(true).setColor(getColor(R.color.launcher_bg))
                .setContentIntent(PendingIntent.getActivity(this, 2, new Intent(this, MainActivity.class),
                        PendingIntent.FLAG_IMMUTABLE)).build());
    }

    private void end() {
        ringing = null;
        handler.removeCallbacks(insist);
        handler.removeCallbacks(giveUp);
        sounds.stop();
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
        stopSelf();
        if (onEnd != null) onEnd.run();
    }

    @Override public void onDestroy() {
        handler.removeCallbacks(insist);
        handler.removeCallbacks(giveUp);
        sounds.stop();
        ringing = null;
        if (awake != null && awake.isHeld()) awake.release();
    }

    @Override public IBinder onBind(Intent i) { return null; }
}
