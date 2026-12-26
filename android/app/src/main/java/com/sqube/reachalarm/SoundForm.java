package com.sqube.reachalarm;

import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

/** Ringtone, music file, vibration and test: the same block in both forms. */
final class SoundForm {
    String sound;
    int vibration;

    private final MainActivity app;
    private final Sounds player;
    private final TextView tone, test;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable quiet = this::stop;
    private boolean testing;

    SoundForm(MainActivity app, View form, String sound, int vibration) {
        this.app = app;
        this.sound = sound;
        this.vibration = vibration;
        player = new Sounds(app);
        tone = form.findViewById(R.id.tone);
        test = form.findViewById(R.id.test);
        tone.setText(Sounds.name(app, sound));
        tone.setOnClickListener(v -> {
            stop();
            app.pickTone(this.sound, this::chosen);
        });
        form.findViewById(R.id.song).setOnClickListener(v -> {
            stop();
            app.pickSong(u -> chosen(u.toString()));
        });
        test.setOnClickListener(v -> {
            if (testing) stop();
            else play();
        });
        ChipGroup group = form.findViewById(R.id.vibrations);
        for (int i = 0; i < Sounds.VIBRATIONS.length; i++) {
            Chip c = new Chip(app, null, com.google.android.material.R.attr.chipStyle);
            c.setCheckable(true);
            c.setText(Sounds.VIBRATIONS[i]);
            int id = Sounds.VIBRATION_IDS[i];
            group.addView(c);
            c.setChecked(id == vibration);
            c.setOnClickListener(v -> {
                this.vibration = id;
                play(); // feel it at once
            });
        }
    }

    private void chosen(String s) {
        sound = s;
        tone.setText(Sounds.name(app, s));
    }

    private void play() {
        testing = true;
        test.setText(R.string.test_stop);
        player.start(sound, vibration);
        handler.removeCallbacks(quiet);
        handler.postDelayed(quiet, 6000);
    }

    void stop() {
        handler.removeCallbacks(quiet);
        if (!testing) return;
        testing = false;
        test.setText(R.string.test);
        player.stop();
    }

    /** Keeps the choice for the next alarm. */
    void remember() {
        Place.prefs(app).edit().putString("sound", sound).putInt("vibration", vibration).apply();
    }

    static Uri uri(String sound) { return sound == null || sound.isEmpty() ? null : Uri.parse(sound); }
}
