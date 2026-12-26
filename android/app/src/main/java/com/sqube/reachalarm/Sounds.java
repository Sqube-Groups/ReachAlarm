package com.sqube.reachalarm;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;

import java.io.IOException;

/** Plays the chosen sound and vibration on the phone's alarm channel, which rings even in silent mode. */
final class Sounds {
    static final int OFF = 0, STRONG = 1, PULSE = 2, HEARTBEAT = 3, SOS = 4;
    static final int[] VIBRATIONS = {R.string.vib_strong, R.string.vib_pulse, R.string.vib_heartbeat, R.string.vib_sos,
            R.string.vib_off};
    static final int[] VIBRATION_IDS = {STRONG, PULSE, HEARTBEAT, SOS, OFF};

    private static final AudioAttributes ALARM = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();

    private final Context c;
    private MediaPlayer player;
    private int oldVolume = -1;

    Sounds(Context c) { this.c = c.getApplicationContext(); }

    static long[] pattern(int kind) {
        switch (kind) {
            case STRONG: return new long[]{0, 1200, 300};
            case PULSE: return new long[]{0, 250, 250};
            case HEARTBEAT: return new long[]{0, 150, 120, 350, 700};
            case SOS: return new long[]{0, 200, 150, 200, 150, 200, 400, 600, 200, 600, 200, 600, 400,
                    200, 150, 200, 150, 200, 1000};
            default: return null;
        }
    }

    static int volume(Context c) { return Place.prefs(c).getInt("volume", 100); }

    static String name(Context c, String sound) {
        if (sound == null) return c.getString(R.string.sound_default);
        if (sound.isEmpty()) return c.getString(R.string.sound_silent);
        try {
            Ringtone r = RingtoneManager.getRingtone(c, Uri.parse(sound));
            if (r != null) return r.getTitle(c);
        } catch (RuntimeException e) {
            Log.w("Sounds", "No title for ringtone", e);
        }
        return c.getString(R.string.sound_chosen);
    }

    /** Tone and vibration in one line. */
    static String line(Context c, String sound, int vibration) {
        String tone = name(c, sound);
        for (int i = 0; i < VIBRATIONS.length; i++) {
            if (VIBRATION_IDS[i] == vibration && vibration != OFF) {
                return c.getString(R.string.sound_line, tone, c.getString(VIBRATIONS[i]));
            }
        }
        return c.getString(R.string.sound_line_off, tone);
    }

    void start(String sound, int vibration) {
        stop();
        if (sound == null || !sound.isEmpty()) {
            Uri own = RingtoneManager.getActualDefaultRingtoneUri(c, RingtoneManager.TYPE_ALARM);
            Uri chosen = sound == null ? own : Uri.parse(sound);
            // A deleted song or a phone without an alarm sound must not mean silence.
            Uri bundled = Uri.parse("android.resource://" + c.getPackageName() + "/" + R.raw.alarm);
            for (Uri u : new Uri[]{chosen, own, bundled}) if (u != null && play(u)) break;
            if (player != null) raiseVolume();
        }
        long[] p = pattern(vibration);
        Vibrator v = c.getSystemService(Vibrator.class);
        if (p == null || v == null || !v.hasVibrator()) return;
        int[] strength = new int[p.length];
        for (int i = 1; i < p.length; i += 2) strength[i] = 255; // full power
        VibrationEffect e = v.hasAmplitudeControl() ? VibrationEffect.createWaveform(p, strength, 0)
                : VibrationEffect.createWaveform(p, 0);
        if (Build.VERSION.SDK_INT >= 33) {
            v.vibrate(e, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM));
        } else {
            v.vibrate(e, ALARM);
        }
    }

    private boolean play(Uri u) {
        MediaPlayer p = new MediaPlayer();
        try {
            p.setAudioAttributes(ALARM);
            p.setDataSource(c, u);
            p.setLooping(true);
            p.prepare();
            p.start();
            player = p;
            return true;
        } catch (IOException | RuntimeException e) {
            Log.w("Sounds", "Can't play " + u, e);
            p.release();
            return false;
        }
    }

    private void raiseVolume() {
        AudioManager am = c.getSystemService(AudioManager.class);
        int max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM);
        int want = Math.max(1, Math.round(max * volume(c) / 100f));
        int now = am.getStreamVolume(AudioManager.STREAM_ALARM);
        if (now == want) return;
        try {
            am.setStreamVolume(AudioManager.STREAM_ALARM, want, 0);
            oldVolume = now;
        } catch (SecurityException e) { // total silence mode forbids it
            Log.w("Sounds", "Volume is locked", e);
        }
    }

    void stop() {
        if (player != null) {
            player.release();
            player = null;
        }
        Vibrator v = c.getSystemService(Vibrator.class);
        if (v != null) v.cancel();
        if (oldVolume >= 0) {
            try {
                c.getSystemService(AudioManager.class).setStreamVolume(AudioManager.STREAM_ALARM, oldVolume, 0);
            } catch (SecurityException e) {
                Log.w("Sounds", "Volume is locked", e);
            }
            oldVolume = -1;
        }
    }
}
