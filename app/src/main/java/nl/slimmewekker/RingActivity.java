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
            if (Store.mathStop(this)) askSum();
            else stop();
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

    private void stop() {
        send(AlarmService.ACTION_STOP);
        finish();
    }

    /** Eerst een rekensom, zodat je echt wakker bent. Snoozen kan altijd zonder. */
    private void askSum() {
        java.util.Random r = new java.util.Random();
        int x = 12 + r.nextInt(78), y = 12 + r.nextInt(78);
        boolean plus = r.nextBoolean() || x == y;
        if (!plus && y > x) {
            int t = x;
            x = y;
            y = t;
        }
        final int answer = plus ? x + y : x - y;
        View v = getLayoutInflater().inflate(R.layout.dialog_text, null);
        com.google.android.material.textfield.TextInputLayout lay = v.findViewById(R.id.inputLayout);
        com.google.android.material.textfield.TextInputEditText in = v.findViewById(R.id.input);
        lay.setHint("Antwoord");
        lay.setEndIconMode(com.google.android.material.textfield.TextInputLayout.END_ICON_NONE);
        in.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED);
        androidx.appcompat.app.AlertDialog dlg = new com.google.android.material.dialog.MaterialAlertDialogBuilder(this)
                .setTitle(x + (plus ? " + " : " − ") + y + " = ?")
                .setView(v)
                .setPositiveButton("Stop", null)
                .setNegativeButton("Terug", null)
                .show();
        dlg.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(b -> {
            String s = in.getText() == null ? "" : in.getText().toString().trim();
            try {
                if (Integer.parseInt(s) == answer) {
                    dlg.dismiss();
                    stop();
                    return;
                }
            } catch (NumberFormatException ignored) {
            }
            lay.setError("Niet goed, probeer het nog eens");
            in.setText("");
        });
        in.requestFocus();
        dlg.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
    }

    private void send(String action) {
        startService(new Intent(this, AlarmService.class).setAction(action));
    }
}
