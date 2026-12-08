package nl.slimmewekker;

import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.Button;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/** Scherm dat over het vergrendelscherm verschijnt als de wekker afgaat. */
public class RingActivity extends AppCompatActivity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private ObjectAnimator pulse;
    /** Alleen voor tests: niet sluiten als er geen wekker afgaat. */
    static boolean keepOpen;
    /** Sluit dit scherm zodra de wekker ergens anders (melding, automatisch) is gestopt. */
    private final Runnable watch = new Runnable() {
        @Override
        public void run() {
            if (AlarmService.ringingId == null && !keepOpen) finish();
            else handler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_ring);

        ((TextView) findViewById(R.id.date)).setText(
                U.cap(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE d MMMM", U.NL))));
        String label = AlarmService.ringingLabel;
        ((TextView) findViewById(R.id.label)).setText(label == null ? "Wekker" : label);
        TextView det = findViewById(R.id.details);
        String d = AlarmService.ringingDetails;
        if (d == null || d.trim().isEmpty()) det.setVisibility(View.GONE);
        else det.setText(d.trim());

        Button snooze = findViewById(R.id.snooze);
        snooze.setText("Snooze " + AlarmService.ringingSnooze + " min");
        snooze.setOnClickListener(v -> {
            send(AlarmService.ACTION_SNOOZE);
            U.toast(this, "Over " + AlarmService.ringingSnooze + " minuten weer");
            finish();
        });
        findViewById(R.id.stop).setOnClickListener(v -> {
            send(AlarmService.ACTION_STOP);
            finish();
        });

        View bell = findViewById(R.id.bell);
        pulse = ObjectAnimator.ofFloat(bell, View.ROTATION, -12f, 12f);
        pulse.setDuration(380);
        pulse.setRepeatMode(ValueAnimator.REVERSE);
        pulse.setRepeatCount(ValueAnimator.INFINITE);
        pulse.setInterpolator(new AccelerateDecelerateInterpolator());

        // Niet per ongeluk wegvegen: gebruik Stop of Snooze.
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {}
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.removeCallbacks(watch);
        handler.post(watch);
        if (!keepOpen) pulse.start();
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(watch);
        pulse.cancel();
        super.onPause();
    }

    private void send(String action) {
        startService(new Intent(this, AlarmService.class).setAction(action));
    }
}
