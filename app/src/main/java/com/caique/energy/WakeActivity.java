package com.caique.energy;

import android.app.Activity;
import android.app.NotificationManager;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class WakeActivity extends Activity {
    static final long RING_MS = 5 * 60_000L;
    static final String EXTRA_TITLE = "title";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Vibrator vibrator;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER);
        column.setBackgroundColor(Color.rgb(12, 22, 30));
        TextView title = new TextView(this);
        String text = getIntent().getStringExtra(EXTRA_TITLE);
        title.setText(text == null ? "Bom dia" : text);
        title.setTag("title");
        title.setTextSize(24);
        title.setTextColor(Color.WHITE);
        title.setGravity(Gravity.CENTER);
        column.addView(title);
        Button stop = new Button(this);
        stop.setText("Acordei");
        stop.setTag("stop");
        stop.setOnClickListener(v -> finish());
        column.addView(stop);
        setContentView(column);
        vibrator = getSystemService(Vibrator.class);
        vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 800, 400}, 0));
        handler.postDelayed(this::finish, RING_MS);
    }

    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        vibrator.cancel();
        getSystemService(NotificationManager.class).cancel(Alarm.RING_NOTIFICATION);
        super.onDestroy();
    }
}
