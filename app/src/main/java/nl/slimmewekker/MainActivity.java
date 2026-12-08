package nl.slimmewekker;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private LinearLayout linkBox, permBox, list;
    private TextView syncText, versionText;
    private final ExecutorService ex = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("Slimme Wekker");
        ScrollView sv = new ScrollView(this);
        LinearLayout root = U.vbox(this);
        int p = U.dp(this, 16);
        root.setPadding(p, p, p, U.dp(this, 40));
        sv.addView(root);

        linkBox = U.vbox(this);
        root.addView(linkBox);
        permBox = U.vbox(this);
        root.addView(permBox);

        LinearLayout row = U.hbox(this);
        syncText = U.muted(this, "", 13);
        row.addView(syncText, U.weight(1));
        row.addView(U.button(this, "Sync nu", v -> syncNow()));
        root.addView(row, U.marginTop(this, 8));

        list = U.vbox(this);
        root.addView(list);

        LinearLayout btns = U.hbox(this);
        btns.addView(U.button(this, "+ Wekker", v -> startActivity(new Intent(this, EditAlarmActivity.class))), U.weight(1));
        btns.addView(U.button(this, "Plekken", v -> startActivity(new Intent(this, PlacesActivity.class))), U.weight(1));
        btns.addView(U.button(this, "Logboek", v -> showLog()), U.weight(1));
        root.addView(btns, U.marginTop(this, 16));

        versionText = U.muted(this, "Versie " + BuildConfig.VERSION_NAME, 12);
        versionText.setOnClickListener(v -> checkUpdate(true));
        root.addView(versionText, U.marginTop(this, 24));

        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        renderLink();
        refreshPerms();
        render();
        syncNow();
        checkUpdate(false);
    }

    // ---- updates ----

    private void checkUpdate(boolean force) {
        new Thread(() -> Updater.check(getApplicationContext(), force,
                s -> runOnUiThread(() -> versionText.setText(s)))).start();
    }

    // ---- koppelen ----

    private void renderLink() {
        linkBox.removeAllViews();
        if (Supa.isLinked()) return;
        LinearLayout card = U.card(this);
        card.addView(U.bold(this, "Koppel de app", 17));
        card.addView(U.muted(this, "Plak de koppelcode die je van Claude kreeg. Dit hoeft maar één keer.", 13));
        android.widget.EditText code = new android.widget.EditText(this);
        code.setHint("Koppelcode");
        code.setSingleLine(true);
        card.addView(code);
        card.addView(U.button(this, "Koppelen", v -> {
            String k = code.getText().toString().replaceAll("\\s", "");
            if (k.isEmpty()) return;
            U.toast(this, "Controleren…");
            ex.execute(() -> {
                String err = null;
                try {
                    if (!Supa.checkKey(k)) err = "Deze koppelcode klopt niet";
                } catch (Exception e) {
                    err = "Controleren mislukt: " + e.getMessage();
                }
                if (err == null) {
                    Store.setAppKey(getApplicationContext(), k);
                    Supa.appKey = k;
                    Sync.run(getApplicationContext());
                }
                final String fe = err;
                runOnUiThread(() -> {
                    U.toast(this, fe == null ? "Gekoppeld!" : fe);
                    renderLink();
                    render();
                });
            });
        }));
        linkBox.addView(card);
    }

    private void syncNow() {
        syncText.setText("Synchroniseren…");
        ex.execute(() -> {
            Sync.run(getApplicationContext());
            runOnUiThread(this::render);
        });
    }

    private void render() {
        if (isDestroyed()) return;
        long t = Store.lastSync(this);
        String err = Store.lastError(this);
        if (!Supa.isLinked()) {
            syncText.setText("Nog niet gekoppeld");
            return;
        }
        syncText.setText((t == 0 ? "Nog niet gesynchroniseerd" : "Laatste sync: " + U.when(t))
                + (err == null ? "" : "\n⚠ " + err));
        list.removeAllViews();
        List<Alarm> alarms = Store.alarms(this);
        if (alarms.isEmpty()) {
            TextView e = U.text(this, "Nog geen wekkers. Maak er een met \"+ Wekker\" of vraag het aan Claude.", 15);
            e.setPadding(0, U.dp(this, 24), 0, U.dp(this, 8));
            list.addView(e);
        }
        JSONObject sched = Store.scheduled(this);
        for (Alarm a : alarms) list.addView(card(a, sched));
    }

    private View card(Alarm a, JSONObject sched) {
        LinearLayout card = U.card(this);
        LinearLayout top = U.hbox(this);
        LinearLayout left = U.vbox(this);
        TextView time = U.bold(this, U.two(a.hour) + ":" + U.two(a.minute), 34);
        if (!a.enabled) time.setAlpha(0.45f);
        left.addView(time);
        left.addView(U.text(this, a.label + " · " + U.days(a)
                + ("claude".equals(a.createdBy) ? " · via Claude" : ""), 14));
        top.addView(left, U.weight(1));
        Switch sw = new Switch(this);
        sw.setChecked(a.enabled);
        sw.setOnCheckedChangeListener((v, on) -> toggle(a, on));
        top.addView(sw);
        card.addView(top);

        for (int i = 0; i < a.conditions.length(); i++) {
            JSONObject c = a.conditions.optJSONObject(i);
            if (c != null) card.addView(U.text(this, "• " + U.cond(c), 13));
        }
        if (a.conditions.length() > 1) {
            card.addView(U.muted(this, "any".equals(a.match) ? "(minstens één moet kloppen)" : "(alles moet kloppen)", 12));
        }
        if (a.conditions.length() == 0) card.addView(U.muted(this, "Geen voorwaarden: gaat altijd af", 12));

        String next;
        if (sched.has(a.id)) next = "Volgende keer: " + U.when(sched.optLong(a.id));
        else next = a.enabled ? "Niet meer gepland" : "Staat uit";
        TextView nt = U.muted(this, next, 12);
        nt.setPadding(0, U.dp(this, 6), 0, 0);
        card.addView(nt);
        card.setOnClickListener(v -> startActivity(new Intent(this, EditAlarmActivity.class).putExtra("id", a.id)));
        return card;
    }

    private void toggle(Alarm a, boolean on) {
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
                if (fe != null) U.toast(this, "Mislukt: " + fe);
                render();
            });
        });
    }

    private void showLog() {
        ex.execute(() -> {
            String text;
            try {
                JSONArray arr = Supa.log(40);
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject o = arr.getJSONObject(i);
                    String ts = U.str(o, "scheduled_for");
                    if (ts == null) ts = U.str(o, "logged_at");
                    String when = "";
                    try {
                        when = U.when(OffsetDateTime.parse(ts).toInstant().toEpochMilli());
                    } catch (Exception ignored) {
                    }
                    sb.append(when).append(" · ").append(U.str(o, "label")).append(" · ").append(outcome(U.str(o, "outcome"))).append('\n');
                    String d = U.str(o, "details");
                    if (d != null && !d.isEmpty()) sb.append(d).append('\n');
                    sb.append('\n');
                }
                text = sb.length() == 0 ? "Nog niets gelogd." : sb.toString().trim();
            } catch (Exception e) {
                text = "Kon het logboek niet laden: " + e.getMessage();
            }
            final String ft = text;
            runOnUiThread(() -> {
                if (!isDestroyed()) new AlertDialog.Builder(this).setTitle("Logboek").setMessage(ft)
                        .setPositiveButton("OK", null).show();
            });
        });
    }

    private static String outcome(String o) {
        if (o == null) return "";
        switch (o) {
            case "rang": return "afgegaan";
            case "skipped": return "overgeslagen";
            case "snoozed": return "gesnoozed";
            case "dismissed": return "uitgezet";
            default: return o;
        }
    }

    // ---- toestemmingen ----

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

    private void refreshPerms() {
        permBox.removeAllViews();
        List<View> rows = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33 && !granted(Manifest.permission.POST_NOTIFICATIONS)) {
            rows.add(permRow("Meldingen toestaan", "Nodig om de wekker te laten zien.",
                    () -> requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1)));
        }
        if (!granted(Manifest.permission.ACCESS_FINE_LOCATION)) {
            rows.add(permRow("Locatie toestaan", "Kies \"Bij gebruik van de app\" en zet \"Precieze locatie\" aan.",
                    () -> requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION}, 2)));
        } else if (!granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)) {
            rows.add(permRow("Locatie: altijd toestaan",
                    "Anders ziet de wekker je locatie niet als de app dicht is. Kies \"Altijd toestaan\".",
                    () -> requestPermissions(new String[]{Manifest.permission.ACCESS_BACKGROUND_LOCATION}, 3)));
        }
        LocationManager lm = getSystemService(LocationManager.class);
        if (lm != null && !lm.isLocationEnabled()) {
            rows.add(permRow("Locatie staat uit", "Zet locatie aan op je telefoon.",
                    () -> open(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))));
        }
        if (!granted(Manifest.permission.READ_CALENDAR)) {
            rows.add(permRow("Agenda lezen", "Voor voorwaarden als \"alleen als ik vandaag een afspraak heb\".",
                    () -> requestPermissions(new String[]{Manifest.permission.READ_CALENDAR}, 4)));
        }
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 34 && !nm.canUseFullScreenIntent()) {
            rows.add(permRow("Wekker op volledig scherm", "Zodat de wekker over je vergrendelscherm verschijnt.",
                    () -> open(new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkgUri()))));
        }
        AlarmManager am = getSystemService(AlarmManager.class);
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
            rows.add(permRow("Exacte wekkers", "Zodat de wekker precies op tijd gaat.",
                    () -> open(new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkgUri()))));
        }
        PowerManager pm = getSystemService(PowerManager.class);
        if (!pm.isIgnoringBatteryOptimizations(getPackageName())) {
            rows.add(permRow("Batterijbeperking uitzetten",
                    "Zodat de app op de achtergrond nieuwe wekkers (van Claude) kan ophalen.",
                    () -> open(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkgUri()))));
        }
        if (!BuildConfig.DEBUG && !getPackageManager().canRequestPackageInstalls()) {
            rows.add(permRow("Updates zelf installeren", "Zet \"Toestaan uit deze bron\" aan, zodat de app zichzelf kan bijwerken.",
                    () -> open(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkgUri()))));
        }
        if (rows.isEmpty()) return;
        permBox.addView(U.bold(this, "Nog even instellen", 17));
        for (View v : rows) permBox.addView(v);
    }

    private View permRow(String title, String sub, Runnable action) {
        LinearLayout card = U.card(this);
        LinearLayout row = U.hbox(this);
        LinearLayout texts = U.vbox(this);
        texts.addView(U.bold(this, title, 15));
        texts.addView(U.muted(this, sub, 13));
        row.addView(texts, U.weight(1));
        row.addView(U.button(this, "Regelen", v -> action.run()));
        card.addView(row);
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
        refreshPerms();
        ex.execute(() -> Scheduler.rescheduleAll(getApplicationContext()));
    }
}
