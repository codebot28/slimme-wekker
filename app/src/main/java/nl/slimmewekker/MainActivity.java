package nl.slimmewekker;

import android.Manifest;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.HapticFeedbackConstants;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.NestedScrollView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import org.json.JSONObject;

import java.util.ArrayList;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends AppCompatActivity {
    private View root;
    private LinearLayout topBox, alarmList, empty;
    private SwipeRefreshLayout refresh;
    private ExtendedFloatingActionButton fab;
    private final ExecutorService ex = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Werkt "over 7 u 12 min" elke minuut bij. */
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            render();
            handler.postDelayed(this, 60_000 - System.currentTimeMillis() % 60_000 + 200);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        root = findViewById(R.id.root);
        topBox = findViewById(R.id.topBox);
        alarmList = findViewById(R.id.alarmList);
        empty = findViewById(R.id.empty);
        refresh = findViewById(R.id.refresh);
        fab = findViewById(R.id.fab);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setOnMenuItemClickListener(this::onMenu);

        refresh.setColorSchemeColors(U.color(root, androidx.appcompat.R.attr.colorPrimary));
        refresh.setProgressBackgroundColorSchemeColor(
                U.color(root, com.google.android.material.R.attr.colorSurfaceContainerHigh));
        refresh.setOnRefreshListener(() -> syncNow(true));

        fab.setOnClickListener(v -> startActivity(new Intent(this, EditAlarmActivity.class)));
        NestedScrollView scroll = findViewById(R.id.scroll);
        scroll.setOnScrollChangeListener((NestedScrollView.OnScrollChangeListener) (v, x, y, ox, oy) -> {
            if (y > oy + 6) fab.shrink();
            else if (y < oy - 6) fab.extend();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(tick);
        syncNow(false);
        checkUpdate();
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(tick);
        super.onPause();
    }

    private boolean onMenu(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_places) startActivity(new Intent(this, PlacesActivity.class));
        else if (id == R.id.action_log) startActivity(new Intent(this, LogActivity.class));
        else if (id == R.id.action_sync) {
            refresh.setRefreshing(true);
            syncNow(true);
        } else if (id == R.id.action_settings) startActivity(new Intent(this, SettingsActivity.class));
        else return false;
        return true;
    }

    // ---- updates ----

    /** Zoekt stil naar een update; alleen als er iets gebeurt, komt er een melding. */
    private void checkUpdate() {
        if (Sync.offline) return;
        new Thread(() -> Updater.check(getApplicationContext(), false, s -> runOnUiThread(() -> {
            if (s == null || isFinishing()) return;
            if (s.contains("downloaden") || s.contains("staat klaar") || s.contains("wacht")) {
                int i = s.indexOf('·');
                snack(U.cap(i >= 0 ? s.substring(i + 1).trim() : s));
            }
        }))).start();
    }

    // ---- sync ----

    private void syncNow(boolean manual) {
        if (Sync.offline) {
            refresh.setRefreshing(false);
            render();
            return;
        }
        ex.execute(() -> {
            Sync.run(getApplicationContext());
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                refresh.setRefreshing(false);
                render();
                String err = Store.lastError(this);
                if (manual && Supa.isLinked()) snack(err == null ? "Bijgewerkt" : err);
            });
        });
    }

    private void snack(String s) {
        Snackbar.make(root, s, Snackbar.LENGTH_LONG).setAnchorView(fab).show();
    }

    // ---- scherm ----

    private void render() {
        if (isDestroyed()) return;
        topBox.removeAllViews();
        boolean linked = Supa.isLinked();
        if (!linked) topBox.addView(linkCard());
        else {
            String err = Store.lastError(this);
            if (err != null) topBox.addView(errorCard(err));
            View setup = setupCard();
            if (setup != null) topBox.addView(setup);
        }

        alarmList.removeAllViews();
        List<Alarm> alarms = new ArrayList<>(Store.alarms(this));
        alarms.sort((x, y) -> (x.hour * 60 + x.minute) - (y.hour * 60 + y.minute));
        JSONObject sched = Store.scheduled(this);

        long first = Long.MAX_VALUE;
        for (Alarm a : alarms) if (a.enabled && sched.has(a.id)) first = Math.min(first, sched.optLong(a.id));
        if (linked && first != Long.MAX_VALUE) {
            TextView next = new TextView(this);
            next.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleMedium);
            next.setTextColor(U.color(root, com.google.android.material.R.attr.colorOnSurfaceVariant));
            next.setText("Volgende wekker gaat " + U.until(first));
            next.setPadding(0, U.dp(this, 2), 0, U.dp(this, 4));
            topBox.addView(next, 0);
        }

        LayoutInflater inf = getLayoutInflater();
        for (Alarm a : alarms) alarmList.addView(alarmCard(inf, a, sched));
        empty.setVisibility(linked && alarms.isEmpty() ? View.VISIBLE : View.GONE);
    }


    private View alarmCard(LayoutInflater inf, Alarm a, JSONObject sched) {
        View card = inf.inflate(R.layout.item_alarm, alarmList, false);
        TextView time = card.findViewById(R.id.time);
        TextView sub = card.findViewById(R.id.subtitle);
        MaterialSwitch toggle = card.findViewById(R.id.toggle);
        TextView condLabel = card.findViewById(R.id.condLabel);
        ChipGroup chips = card.findViewById(R.id.chips);
        View nextRow = card.findViewById(R.id.nextRow);
        TextView next = card.findViewById(R.id.next);

        time.setText(U.two(a.hour) + ":" + U.two(a.minute));
        sub.setText(a.label + " · " + U.days(a) + ("claude".equals(a.createdBy) ? " · via Claude" : ""));

        int n = a.conditions.length();
        if (n == 0) {
            condLabel.setVisibility(View.GONE);
            chips.setVisibility(View.GONE);
        } else {
            condLabel.setText(n == 1 ? "Alleen als" : "any".equals(a.match) ? "Als minstens één klopt" : "Als alles klopt");
            for (int i = 0; i < n; i++) {
                JSONObject c = a.conditions.optJSONObject(i);
                if (c == null) continue;
                Chip chip = (Chip) inf.inflate(R.layout.chip_condition, chips, false);
                chip.setText(U.cond(c));
                chip.setChipIconResource(U.condIcon(c.optString("type")));
                chips.addView(chip);
            }
        }

        MaterialButton skip = card.findViewById(R.id.skip);
        boolean skipping = a.skipDate != null && !a.skipDate.isBefore(LocalDate.now());
        if (!a.enabled) {
            nextRow.setVisibility(View.GONE);
        } else if (sched.has(a.id)) {
            long t = sched.optLong(a.id);
            if (skipping) {
                next.setText(U.cap(a.skipDate.format(DateTimeFormatter.ofPattern("EEE d MMM", U.NL)))
                        + " overgeslagen" + (t > 0 ? " · daarna "
                        + Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault())
                                .format(DateTimeFormatter.ofPattern("EEE d MMM", U.NL)) : ""));
                skip.setText("Toch afgaan");
            } else {
                next.setText(U.next(t));
                skip.setText("Overslaan");
            }
            // Eenmalige wekkers zet je gewoon uit; overslaan is voor herhalende.
            if (!a.isOneOff()) {
                skip.setVisibility(View.VISIBLE);
                LocalDate day = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalDate();
                skip.setOnClickListener(v -> setSkip(a, skipping ? null : day));
            }
        } else {
            next.setText("Niet meer gepland");
        }

        float alpha = a.enabled ? 1f : 0.5f;
        time.setAlpha(alpha);
        sub.setAlpha(alpha);
        condLabel.setAlpha(alpha);
        chips.setAlpha(alpha);

        toggle.setChecked(a.enabled);
        toggle.setContentDescription(a.label + (a.enabled ? " staat aan" : " staat uit"));
        toggle.setOnCheckedChangeListener((v, on) -> {
            v.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
            toggle(a, on);
        });
        card.setOnClickListener(v -> startActivity(new Intent(this, EditAlarmActivity.class).putExtra("id", a.id)));
        return card;
    }

    /** Sla de wekker op één dag over (of zet dat terug met null). */
    private void setSkip(Alarm a, LocalDate day) {
        LocalDate before = a.skipDate;
        Store.patchLocal(this, a.id, "skip_date", day == null ? null : day.toString());
        Scheduler.rescheduleAll(getApplicationContext());
        render();
        String msg = day == null ? "Wekker gaat weer gewoon af"
                : a.label + " gaat " + day.format(DateTimeFormatter.ofPattern("EEEE d MMM", U.NL)) + " niet af";
        Snackbar.make(root, msg, Snackbar.LENGTH_LONG).setAnchorView(fab)
                .setAction("Ongedaan maken", v -> setSkip(a, before != null && !before.isBefore(LocalDate.now()) ? before : null))
                .show();
        ex.execute(() -> {
            try {
                Supa.updateAlarm(a.id, U.json("skip_date", day == null ? JSONObject.NULL : day.toString()));
            } catch (Exception e) {
                runOnUiThread(() -> snack("Kon dit niet opslaan bij Claude: " + e.getMessage()));
            }
        });
    }

    private void toggle(Alarm a, boolean on) {
        Store.setEnabledLocal(this, a.id, on);
        render();
        if (on) {
            // Laat meteen zien wanneer hij afgaat (na herplannen).
            ex.execute(() -> Scheduler.rescheduleAll(getApplicationContext()));
        }
        ex.execute(() -> {
            String err = null;
            try {
                JSONObject patch = U.json("enabled", on);
                // Een eenmalige wekker weer aanzetten: dan de eerstvolgende keer.
                if (on && a.isOneOff()) patch.put("alarm_date", Alarm.nextDate(a.hour, a.minute).toString());
                Supa.updateAlarm(a.id, patch);
            } catch (Exception e) {
                err = e.getMessage();
            }
            Sync.run(getApplicationContext());
            final String fe = err;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                render();
                if (fe != null) snack("Kon de wekker niet " + (on ? "aanzetten" : "uitzetten") + ": " + fe);
                else if (on) {
                    Long t = Store.scheduled(this).has(a.id) ? Store.scheduled(this).optLong(a.id) : null;
                    if (t != null) snack("Wekker gaat " + U.until(t));
                }
            });
        });
    }

    private View errorCard(String err) {
        View card = getLayoutInflater().inflate(R.layout.card_error, topBox, false);
        ((TextView) card.findViewById(R.id.subtitle)).setText(err.replaceFirst("^Sync mislukt: ", "") + ". Tik om het opnieuw te proberen.");
        card.setOnClickListener(v -> {
            refresh.setRefreshing(true);
            syncNow(true);
        });
        return card;
    }

    // ---- koppelen ----

    private View linkCard() {
        View card = getLayoutInflater().inflate(R.layout.card_link, topBox, false);
        TextInputLayout layout = card.findViewById(R.id.codeLayout);
        TextInputEditText code = card.findViewById(R.id.code);
        MaterialButton btn = card.findViewById(R.id.linkButton);
        btn.setOnClickListener(v -> {
            String k = code.getText() == null ? "" : code.getText().toString().replaceAll("\\s", "");
            if (k.isEmpty()) {
                layout.setError("Plak eerst de koppelcode");
                return;
            }
            layout.setError(null);
            btn.setEnabled(false);
            btn.setText("Controleren…");
            ex.execute(() -> {
                String err = null;
                try {
                    if (!Supa.checkKey(k)) err = "Deze koppelcode klopt niet";
                } catch (Exception e) {
                    err = "Controleren mislukt. Heb je internet?";
                }
                if (err == null) {
                    Store.setAppKey(getApplicationContext(), k);
                    Supa.appKey = k;
                    Sync.run(getApplicationContext());
                }
                final String fe = err;
                runOnUiThread(() -> {
                    if (isDestroyed()) return;
                    if (fe != null) {
                        btn.setEnabled(true);
                        btn.setText("Koppelen");
                        layout.setError(fe);
                    } else {
                        render();
                        snack("Gekoppeld");
                    }
                });
            });
        });
        return card;
    }

    // ---- toestemmingen ----

    private static final class Step {
        final int icon;
        final String title, sub;
        final Runnable action;

        Step(int icon, String title, String sub, Runnable action) {
            this.icon = icon;
            this.title = title;
            this.sub = sub;
            this.action = action;
        }
    }

    private boolean granted(String perm) {
        return checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
    }

    private Uri pkgUri() {
        return Uri.parse("package:" + getPackageName());
    }

    private void open(Intent i) {
        try {
            startActivity(i);
        } catch (Exception e) {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri()));
        }
    }

    /** Geeft null als alles geregeld is. */
    private View setupCard() {
        int total = 0;
        List<Step> todo = new ArrayList<>();

        if (Build.VERSION.SDK_INT >= 33) {
            total++;
            if (!granted(Manifest.permission.POST_NOTIFICATIONS))
                todo.add(new Step(R.drawable.ic_notifications, "Meldingen toestaan", "Nodig om de wekker te laten zien",
                        () -> requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1)));
        }
        total += 2;
        if (!granted(Manifest.permission.ACCESS_FINE_LOCATION)) {
            todo.add(new Step(R.drawable.ic_my_location, "Locatie toestaan", "Kies “Bij gebruik van de app” en zet “Precieze locatie” aan",
                    () -> requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION}, 2)));
            todo.add(new Step(R.drawable.ic_place, "Locatie op de achtergrond", "Kan na de vorige stap",
                    () -> U.toast(this, "Sta eerst locatie toe")));
        } else if (!granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)) {
            todo.add(new Step(R.drawable.ic_place, "Locatie: altijd toestaan", "Anders ziet de wekker niet waar je bent als de app dicht is",
                    () -> requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, 3)));
        }
        LocationManager lm = getSystemService(LocationManager.class);
        total++;
        if (lm != null && !lm.isLocationEnabled())
            todo.add(new Step(R.drawable.ic_my_location, "Locatie staat uit", "Zet locatie aan op je telefoon",
                    () -> open(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))));
        total++;
        if (!granted(Manifest.permission.READ_CALENDAR))
            todo.add(new Step(R.drawable.ic_event, "Agenda lezen", "Voor “alleen als ik vandaag een afspraak heb”",
                    () -> requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, 4)));
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 34) {
            total++;
            if (!nm.canUseFullScreenIntent())
                todo.add(new Step(R.drawable.ic_fullscreen, "Wekker op volledig scherm", "Zodat hij over je vergrendelscherm verschijnt",
                        () -> open(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkgUri()))));
        }
        AlarmManager am = getSystemService(AlarmManager.class);
        if (Build.VERSION.SDK_INT >= 31) {
            total++;
            if (!am.canScheduleExactAlarms())
                todo.add(new Step(R.drawable.ic_timer, "Exacte wekkers", "Zodat de wekker precies op tijd gaat",
                        () -> open(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkgUri()))));
        }
        PowerManager pm = getSystemService(PowerManager.class);
        total++;
        if (!pm.isIgnoringBatteryOptimizations(getPackageName()))
            todo.add(new Step(R.drawable.ic_battery, "Batterijbeperking uitzetten", "Zodat nieuwe wekkers van Claude op tijd binnenkomen",
                    () -> open(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri()))));
        if (!BuildConfig.DEBUG) {
            total++;
            if (!getPackageManager().canRequestPackageInstalls())
                todo.add(new Step(R.drawable.ic_update, "Updates zelf installeren", "Zet “Toestaan uit deze bron” aan",
                        () -> open(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkgUri()))));
        }
        if (todo.isEmpty()) return null;

        View card = getLayoutInflater().inflate(R.layout.card_setup, topBox, false);
        int done = total - todo.size();
        ((TextView) card.findViewById(R.id.setupSub)).setText(done + " van " + total + " geregeld. Tik op een stap om hem te regelen.");
        LinearProgressIndicator prog = card.findViewById(R.id.setupProgress);
        prog.setProgress(Math.round(100f * done / total));
        LinearLayout rows = card.findViewById(R.id.setupRows);
        for (Step s : todo) {
            View row = getLayoutInflater().inflate(R.layout.item_row, rows, false);
            ((ImageView) row.findViewById(R.id.icon)).setImageResource(s.icon);
            ((TextView) row.findViewById(R.id.title)).setText(s.title);
            ((TextView) row.findViewById(R.id.subtitle)).setText(s.sub);
            row.setOnClickListener(v -> s.action.run());
            rows.addView(row);
        }
        return card;
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        boolean denied = results.length == 0;
        for (int r : results) if (r != PackageManager.PERMISSION_GRANTED) denied = true;
        if (denied && perms.length > 0 && !shouldShowRequestPermissionRationale(perms[0])) {
            U.toast(this, "Regel het hier via Rechten");
            open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri()));
        }
        render();
        ex.execute(() -> Scheduler.rescheduleAll(getApplicationContext()));
    }
}
