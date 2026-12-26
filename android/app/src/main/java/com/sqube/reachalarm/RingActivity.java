package com.sqube.reachalarm;

import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.TextView;

import androidx.activity.EdgeToEdge;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

/** Full-screen page over the lock screen while an alarm rings. Never shows ads. */
public class RingActivity extends AppCompatActivity {
    static boolean visible;

    private final Runnable finish = this::finish;

    @Override protected void onCreate(Bundle state) {
        EdgeToEdge.enable(this);
        super.onCreate(state);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_ring);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root), (v, insets) -> {
            Insets b = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(b.left, b.top, b.right, b.bottom);
            return insets;
        });
        findViewById(R.id.ring_stop).setOnClickListener(v -> answer(RingService.STOP));
        findViewById(R.id.ring_snooze).setOnClickListener(v -> answer(RingService.SNOOZE));
        // Going back would leave it ringing with no page to stop it from.
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override public void handleOnBackPressed() {}
        });
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        show();
    }

    @Override protected void onStart() {
        super.onStart();
        visible = true;
        show();
    }

    @Override protected void onStop() {
        visible = false;
        super.onStop();
    }

    private void show() {
        Alarm a = RingService.ringing;
        if (a == null) {
            finish();
            return;
        }
        RingService.onEnd = finish;
        ((TextView) findViewById(R.id.ring_title)).setText(a.title());
        ((TextView) findViewById(R.id.ring_message)).setText(RingService.message);
        ((TextView) findViewById(R.id.ring_snooze)).setText(getString(R.string.snooze, RingService.snoozeMinutes(a)));
    }

    private void answer(String action) {
        startService(new Intent(this, RingService.class).setAction(action));
        finish();
    }

    @Override protected void onDestroy() {
        if (RingService.onEnd == finish) RingService.onEnd = null;
        super.onDestroy();
    }
}
