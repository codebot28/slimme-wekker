package nl.slimmewekker;

import android.content.Intent;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.snackbar.Snackbar;

import org.json.JSONArray;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public class SettingsActivity extends AppCompatActivity {
    private View root;
    private LinearLayout list;
    private String updateStatus;
    private boolean syncing;
    private final ExecutorService ex = Executors.newSingleThreadExecutor();

    private final ActivityResultLauncher<Intent> pickSound = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(), res -> {
                if (res.getResultCode() != RESULT_OK || res.getData() == null) return;
                Uri u = res.getData().getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI);
                boolean standard = u == null || u.equals(Settings.System.DEFAULT_ALARM_ALERT_URI);
                Store.setSound(this, standard ? null : u.toString());
                render();
            });

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_settings);
        root = findViewById(R.id.root);
        list = findViewById(R.id.list);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void snack(String s) {
        Snackbar.make(root, s, Snackbar.LENGTH_LONG).show();
    }

    private void render() {
        if (isDestroyed()) return;
        list.removeAllViews();

        section("Wekker");
        row(R.drawable.ic_music, "Wekkergeluid", soundName(), v -> chooseSound());
        toggle(R.drawable.ic_vibrate, "Trillen", "Trilt mee met het geluid", Store.vibrate(this),
                on -> Store.setVibrate(this, on));
        toggle(R.drawable.ic_volume_up, "Langzaam harder", "Het geluid zwelt in 30 seconden aan",
                Store.fadeIn(this), on -> Store.setFadeIn(this, on));
        toggle(R.drawable.ic_calculate, "Rekensom om te stoppen", "Zodat je echt wakker bent. Snoozen kan zonder.",
                Store.mathStop(this), on -> Store.setMathStop(this, on));
        row(R.drawable.ic_timer, "Automatisch stoppen", "Na " + Store.autoStopMin(this) + " minuten",
                v -> choose("Automatisch stoppen na", new int[]{5, 10, 15, 30}, Store.autoStopMin(this),
                        m -> Store.setAutoStopMin(this, m)));
        row(R.drawable.ic_snooze, "Snooze voor nieuwe wekkers", Store.defaultSnooze(this) + " minuten",
                v -> choose("Snooze voor nieuwe wekkers", new int[]{5, 9, 10, 15, 20}, Store.defaultSnooze(this),
                        m -> Store.setDefaultSnooze(this, m)));

        section("Koppeling met Claude");
        if (Supa.isLinked()) {
            long t = Store.lastSync(this);
            String err = Store.lastError(this);
            String sub = syncing ? "Bezig…"
                    : err != null ? err
                    : t > 0 ? "Gekoppeld · laatst bijgewerkt " + U.day(t).toLowerCase(U.NL) + " om " + U.time(t)
                    : "Gekoppeld";
            row(R.drawable.ic_sync, "Nu synchroniseren", sub, v -> syncNow());
            row(R.drawable.ic_link_off, "Ontkoppelen", "Haal de koppelcode van deze telefoon", v -> unlink());
        } else {
            row(R.drawable.ic_key, "Niet gekoppeld", "Vul de koppelcode in op het hoofdscherm", v -> finish());
        }

        section("Toestemmingen");
        row(R.drawable.ic_notifications, "Meldingen", "Welke meldingen de app mag tonen",
                v -> open(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())));
        row(R.drawable.ic_settings, "Alle rechten van de app", "Locatie, agenda en meer",
                v -> open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkgUri())));

        section("Updates");
        String status = updateStatus != null ? updateStatus
                : BuildConfig.DEBUG ? "Testversie, werkt zichzelf niet bij"
                : "Tik om te zoeken naar een nieuwe versie";
        row(R.drawable.ic_update, "Versie " + BuildConfig.VERSION_NAME, status, v -> checkUpdate());
        if (!BuildConfig.DEBUG) {
            boolean can = getPackageManager().canRequestPackageInstalls();
            row(can ? R.drawable.ic_check_circle : R.drawable.ic_cancel, "Updates zelf installeren",
                    can ? "Staat aan" : "Staat uit: tik om “Toestaan uit deze bron” aan te zetten",
                    v -> open(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, pkgUri())));
        }
        row(R.drawable.ic_open, "Alle versies", "Bekijk wat er nieuw is op GitHub",
                v -> open(new Intent(Intent.ACTION_VIEW,
                        Uri.parse("https://github.com/" + BuildConfig.UPDATE_REPO + "/releases"))));

        section("Over");
        row(R.drawable.ic_info, "Slimme Wekker",
                "Een wekker die alleen afgaat als jouw voorwaarden kloppen. Claude kan wekkers voor je zetten via de koppeling.",
                null);
    }

    // ---- bouwstenen ----

    private void section(String title) {
        TextView t = (TextView) getLayoutInflater().inflate(R.layout.item_section, list, false);
        t.setText(title);
        list.addView(t);
    }

    private void row(int icon, String title, String sub, View.OnClickListener click) {
        View r = getLayoutInflater().inflate(R.layout.item_row, list, false);
        ((ImageView) r.findViewById(R.id.icon)).setImageResource(icon);
        ((TextView) r.findViewById(R.id.title)).setText(title);
        TextView s = r.findViewById(R.id.subtitle);
        if (sub == null || sub.isEmpty()) s.setVisibility(View.GONE);
        else s.setText(sub);
        r.findViewById(R.id.chevron).setVisibility(View.GONE);
        if (click == null) {
            r.setClickable(false);
            r.setFocusable(false);
            r.setBackground(null);
        } else r.setOnClickListener(click);
        list.addView(r);
    }

    private void toggle(int icon, String title, String sub, boolean on, Consumer<Boolean> change) {
        View r = getLayoutInflater().inflate(R.layout.item_switch, list, false);
        ((ImageView) r.findViewById(R.id.icon)).setImageResource(icon);
        ((TextView) r.findViewById(R.id.title)).setText(title);
        ((TextView) r.findViewById(R.id.subtitle)).setText(sub);
        MaterialSwitch sw = r.findViewById(R.id.toggle);
        sw.setChecked(on);
        r.setOnClickListener(v -> {
            sw.setChecked(!sw.isChecked());
            change.accept(sw.isChecked());
        });
        list.addView(r);
    }

    private void choose(String title, int[] minutes, int current, Consumer<Integer> pick) {
        String[] labels = new String[minutes.length];
        int sel = -1;
        for (int i = 0; i < minutes.length; i++) {
            labels[i] = minutes[i] + " minuten";
            if (minutes[i] == current) sel = i;
        }
        new MaterialAlertDialogBuilder(this).setTitle(title)
                .setSingleChoiceItems(labels, sel, (d, w) -> {
                    pick.accept(minutes[w]);
                    d.dismiss();
                    render();
                })
                .setNegativeButton("Annuleren", null)
                .show();
    }

    private Uri pkgUri() {
        return Uri.parse("package:" + getPackageName());
    }

    private void open(Intent i) {
        try {
            startActivity(i);
        } catch (Exception e) {
            snack("Kon dit scherm niet openen");
        }
    }

    // ---- acties ----

    private String soundName() {
        String s = Store.sound(this);
        Uri u = s != null ? Uri.parse(s) : RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM);
        String name = null;
        try {
            Ringtone r = u == null ? null : RingtoneManager.getRingtone(this, u);
            if (r != null) name = r.getTitle(this);
        } catch (Exception ignored) {
        }
        if (s == null) return name == null ? "Standaard wekkergeluid" : "Standaard (" + name + ")";
        return name == null ? "Eigen geluid" : name;
    }

    private void chooseSound() {
        String s = Store.sound(this);
        Intent i = new Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Wekkergeluid")
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, Settings.System.DEFAULT_ALARM_ALERT_URI)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                        s == null ? Settings.System.DEFAULT_ALARM_ALERT_URI : Uri.parse(s));
        try {
            pickSound.launch(i);
        } catch (Exception e) {
            snack("Deze telefoon heeft geen geluidenkiezer");
        }
    }

    private void syncNow() {
        if (syncing || Sync.offline) return;
        syncing = true;
        render();
        ex.execute(() -> {
            Sync.run(getApplicationContext());
            runOnUiThread(() -> {
                syncing = false;
                render();
                String err = Store.lastError(this);
                snack(err == null ? "Bijgewerkt" : err);
            });
        });
    }

    private void unlink() {
        new MaterialAlertDialogBuilder(this)
                .setIcon(R.drawable.ic_link_off)
                .setTitle("Ontkoppelen?")
                .setMessage("De wekkers en plekken verdwijnen van deze telefoon en gaan niet meer af. "
                        + "Ze blijven bewaard bij Claude: koppel opnieuw met dezelfde code om ze terug te krijgen.")
                .setPositiveButton("Ontkoppelen", (d, w) -> {
                    Store.setAppKey(this, "");
                    Supa.appKey = null;
                    Store.saveAlarms(this, new JSONArray());
                    Store.savePlaces(this, new JSONArray());
                    Store.setSync(this, 0, null);
                    ex.execute(() -> Scheduler.rescheduleAll(getApplicationContext()));
                    render();
                    snack("Ontkoppeld");
                })
                .setNegativeButton("Annuleren", null)
                .show();
    }

    private void checkUpdate() {
        if (Sync.offline) return;
        updateStatus = "Zoeken…";
        render();
        new Thread(() -> Updater.check(getApplicationContext(), true, s -> runOnUiThread(() -> {
            String prefix = "Versie " + BuildConfig.VERSION_NAME;
            String t = s == null ? "" : s.startsWith(prefix) ? s.substring(prefix.length()).replaceFirst("^\\s*·\\s*", "") : s;
            t = t.trim();
            updateStatus = t.isEmpty() ? "Je hebt de nieuwste versie" : U.cap(t);
            render();
        }))).start();
    }
}
