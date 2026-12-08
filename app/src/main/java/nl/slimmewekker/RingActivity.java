package nl.slimmewekker;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Scherm dat over het vergrendelscherm verschijnt als de wekker afgaat. */
public class RingActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Sluit dit scherm zodra de wekker ergens anders (melding, automatisch) is gestopt. */
    private final Runnable watch = new Runnable() {
        @Override
        public void run() {
            if (AlarmService.ringingId == null) finish();
            else handler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        LinearLayout root = U.vbox(this);
        root.setGravity(Gravity.CENTER);
        int p = U.dp(this, 32);
        root.setPadding(p, p, p, p);
        root.setBackgroundColor(0xFF101826);

        TextView time = U.bold(this, U.time(System.currentTimeMillis()), 76);
        time.setTextColor(Color.WHITE);
        time.setGravity(Gravity.CENTER);
        root.addView(time);

        TextView label = U.text(this, AlarmService.ringingLabel == null ? "Wekker" : AlarmService.ringingLabel, 28);
        label.setTextColor(Color.WHITE);
        label.setGravity(Gravity.CENTER);
        root.addView(label);

        if (AlarmService.ringingDetails != null) {
            TextView det = U.text(this, AlarmService.ringingDetails, 13);
            det.setTextColor(0xFFB8C4D6);
            det.setGravity(Gravity.CENTER);
            det.setPadding(0, U.dp(this, 16), 0, 0);
            root.addView(det);
        }

        Button stop = U.button(this, "Stop", v -> {
            send(AlarmService.ACTION_STOP);
            finish();
        });
        stop.setTextSize(26);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, U.dp(this, 84));
        lp.topMargin = U.dp(this, 48);
        root.addView(stop, lp);

        Button snooze = U.button(this, "Snooze " + AlarmService.ringingSnooze + " min", v -> {
            send(AlarmService.ACTION_SNOOZE);
            U.toast(this, "Snooze: over " + AlarmService.ringingSnooze + " minuten weer");
            finish();
        });
        snooze.setTextSize(18);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, U.dp(this, 64));
        lp2.topMargin = U.dp(this, 12);
        root.addView(snooze, lp2);

        setContentView(root);

    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.removeCallbacks(watch);
        handler.post(watch);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(watch);
        super.onPause();
    }

    private void send(String action) {
        startService(new Intent(this, AlarmService.class).setAction(action));
    }

    @SuppressWarnings("deprecation")
    @Override
    public void onBackPressed() {
        // Niet per ongeluk wegvegen: gebruik Stop of Snooze.
    }
}
