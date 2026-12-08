package nl.slimmewekker;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.datepicker.MaterialDatePicker;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.slider.Slider;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.android.material.timepicker.MaterialTimePicker;
import com.google.android.material.timepicker.TimeFormat;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public class EditAlarmActivity extends AppCompatActivity {
    private static final int[] DAY_IDS = {R.id.d1, R.id.d2, R.id.d3, R.id.d4, R.id.d5, R.id.d6, R.id.d7};

    private Alarm a;
    private boolean isNew, dirty, busy;
    private View root;
    private TextView timeView, nextHint, dayHint, condHint, snoozeValue;
    private TextInputEditText label;
    private MaterialButtonToggleGroup days, match;
    private Slider snooze;
    private LinearLayout condList;
    private JSONArray conds;
    private final ExecutorService ex = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String id = getIntent().getStringExtra("id");
        a = id == null ? null : Store.alarm(this, id);
        isNew = a == null;
        if (isNew) {
            a = new Alarm();
            a.snoozeMinutes = Store.defaultSnooze(this);
        }
        try {
            conds = new JSONArray(a.conditions.toString());
        } catch (JSONException e) {
            conds = new JSONArray();
        }

        setContentView(R.layout.activity_edit);
        root = findViewById(R.id.root);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setTitle(isNew ? "Nieuwe wekker" : "Wekker bewerken");
        toolbar.setNavigationOnClickListener(v -> close());
        toolbar.getMenu().findItem(R.id.action_delete).setVisible(!isNew);
        toolbar.getMenu().findItem(R.id.action_copy).setVisible(!isNew);
        toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_save) save();
            else if (item.getItemId() == R.id.action_delete) delete();
            else if (item.getItemId() == R.id.action_copy) duplicate();
            return true;
        });

        timeView = findViewById(R.id.time);
        nextHint = findViewById(R.id.nextHint);
        timeView.setOnClickListener(v -> pickTime());
        timeView.setContentDescription("Tijd, tik om te wijzigen");

        label = findViewById(R.id.label);
        if (!isNew) label.setText(a.label);
        label.setOnEditorActionListener((v, act, e) -> {
            if (act == EditorInfo.IME_ACTION_DONE) v.clearFocus();
            return false;
        });
        label.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
            public void onTextChanged(CharSequence s, int st, int bf, int c) {}
            public void afterTextChanged(Editable s) {
                dirty = true;
            }
        });

        days = findViewById(R.id.days);
        dayHint = findViewById(R.id.dayHint);
        for (int i = 0; i < 7; i++) if (a.days.contains(i + 1)) days.check(DAY_IDS[i]);
        days.addOnButtonCheckedListener((g, bid, checked) -> {
            dirty = true;
            g.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            renderTime();
        });

        condHint = findViewById(R.id.condHint);
        condList = findViewById(R.id.condList);
        match = findViewById(R.id.match);
        match.check("any".equals(a.match) ? R.id.matchAny : R.id.matchAll);
        match.addOnButtonCheckedListener((g, bid, checked) -> {
            if (checked) {
                dirty = true;
                renderConds();
            }
        });
        findViewById(R.id.addCond).setOnClickListener(v -> addCondition());

        snooze = findViewById(R.id.snooze);
        snoozeValue = findViewById(R.id.snoozeValue);
        snooze.setValue(Math.max(1, Math.min(30, a.snoozeMinutes)));
        snoozeValue.setText((int) snooze.getValue() + " min");
        snooze.addOnChangeListener((s, v, fromUser) -> {
            snoozeValue.setText((int) v + " min");
            if (fromUser) dirty = true;
        });

        findViewById(R.id.test).setOnClickListener(v -> test());

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                close();
            }
        });

        renderTime();
        renderConds();
    }

    // ---- tijd ----

    private void renderTime() {
        timeView.setText(U.two(a.hour) + ":" + U.two(a.minute));
        boolean once = days.getCheckedButtonIds().isEmpty();
        Alarm x = new Alarm();
        x.hour = a.hour;
        x.minute = a.minute;
        for (int i = 0; i < 7; i++) if (days.getCheckedButtonIds().contains(DAY_IDS[i])) x.days.add(i + 1);
        if (once) x.date = Alarm.nextDate(a.hour, a.minute);
        ZonedDateTime n = x.next(ZonedDateTime.now(ZoneId.systemDefault()));
        nextHint.setText(n == null ? "" : "Gaat af " + U.until(n.toInstant().toEpochMilli()));
        dayHint.setText(once ? "Geen dag gekozen: de wekker gaat één keer af." : U.days(x));
    }

    private void pickTime() {
        MaterialTimePicker p = new MaterialTimePicker.Builder()
                .setTimeFormat(TimeFormat.CLOCK_24H)
                .setHour(a.hour)
                .setMinute(a.minute)
                .setTitleText("Hoe laat?")
                .setPositiveButtonText("OK")
                .setNegativeButtonText("Annuleren")
                .build();
        p.addOnPositiveButtonClickListener(v -> {
            a.hour = p.getHour();
            a.minute = p.getMinute();
            dirty = true;
            renderTime();
        });
        p.show(getSupportFragmentManager(), "time");
    }

    // ---- voorwaarden ----

    private void renderConds() {
        condList.removeAllViews();
        int n = conds.length();
        condHint.setText(n == 0 ? "Zonder voorwaarden gaat de wekker altijd af."
                : n == 1 ? "De wekker gaat alleen af als dit klopt. Anders wordt hij overgeslagen."
                : "Moeten ze allemaal kloppen, of is één genoeg?");
        match.setVisibility(n > 1 ? View.VISIBLE : View.GONE);
        for (int i = 0; i < n; i++) {
            JSONObject c = conds.optJSONObject(i);
            if (c == null) continue;
            final int idx = i;
            View row = getLayoutInflater().inflate(R.layout.item_condition, condList, false);
            ((ImageView) row.findViewById(R.id.icon)).setImageResource(U.condIcon(c.optString("type")));
            ((TextView) row.findViewById(R.id.title)).setText(U.cond(c));
            ((TextView) row.findViewById(R.id.subtitle)).setText(explain(c));
            row.findViewById(R.id.remove).setOnClickListener(v -> {
                JSONObject removed = conds.optJSONObject(idx);
                conds.remove(idx);
                dirty = true;
                renderConds();
                Snackbar.make(root, "Voorwaarde verwijderd", Snackbar.LENGTH_LONG)
                        .setAction("Ongedaan maken", u -> {
                            insertAt(idx, removed);
                            renderConds();
                        }).show();
            });
            condList.addView(row);
        }
    }

    private void insertAt(int idx, JSONObject c) {
        JSONArray out = new JSONArray();
        for (int i = 0; i < conds.length(); i++) {
            if (i == idx) out.put(c);
            out.put(conds.opt(i));
        }
        if (idx >= conds.length()) out.put(c);
        conds = out;
    }

    private String explain(JSONObject c) {
        boolean not = c.optBoolean("not", false);
        switch (c.optString("type")) {
            case "place": {
                Place p = Store.place(this, c.optString("place"));
                if (p == null) return "Deze plek bestaat niet (meer); telt als goed";
                return (not ? "Buiten " : "Binnen ") + p.radius + " m" + (p.wifi != null ? " of op wifi " + p.wifi : "");
            }
            case "wifi":
                return not ? "Overgeslagen als je met dit netwerk verbonden bent" : "Alleen als je met dit netwerk verbonden bent";
            case "charging":
                return not ? "Overgeslagen als de telefoon aan de oplader ligt" : "Handig: alleen 's nachts thuis aan de lader";
            case "calendar":
                return not ? "Overgeslagen als er vandaag iets in je agenda staat" : "Kijkt in alle agenda's op je telefoon";
            case "weather":
                return "frost".equals(c.optString("kind")) ? "Temperatuur rond of onder 0 \u00b0C, op je locatie"
                        : "Regen nu of in de komende 3 uur, op je locatie";
            case "holiday": {
                String h = Holidays.name(java.time.LocalDate.now());
                return h != null ? "Vandaag is het " + h : "Nieuwjaar, Pasen, Koningsdag, Hemelvaart, Pinksteren, Kerst";
            }
            case "period":
                return not ? "Gaat in deze periode niet af" : "Gaat alleen in deze periode af";
            case "week": {
                int w = java.time.LocalDate.now().get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR);
                return "Deze week is week " + w + (w % 2 == 0 ? " (even)" : " (oneven)");
            }
            default:
                return "";
        }
    }

    private void addCondition() {
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        View v = getLayoutInflater().inflate(R.layout.sheet_add_condition, null);
        MaterialButtonToggleGroup mode = v.findViewById(R.id.mode);
        LinearLayout box = v.findViewById(R.id.options);
        int[] icons = {R.drawable.ic_place, R.drawable.ic_wifi, R.drawable.ic_battery, R.drawable.ic_event,
                R.drawable.ic_water_drop, R.drawable.ic_flag, R.drawable.ic_date_range, R.drawable.ic_repeat};
        View[] opts = new View[icons.length];
        for (int i = 0; i < icons.length; i++) {
            opts[i] = getLayoutInflater().inflate(R.layout.item_row, box, false);
            ((ImageView) opts[i].findViewById(R.id.icon)).setImageResource(icons[i]);
            box.addView(opts[i]);
        }
        Runnable label = () -> {
            boolean not = mode.getCheckedButtonId() == R.id.modeNo;
            String[][] t = not ? new String[][]{
                    {"Ik ben n\u00edet op een plek", "Bijvoorbeeld: niet thuis"},
                    {"Ik ben n\u00edet op een wifi-netwerk", "Bijvoorbeeld: niet op het wifi van je werk"},
                    {"Telefoon ligt n\u00edet aan de oplader", "Bijvoorbeeld: alleen als je onderweg bent"},
                    {"Ik heb vandaag g\u00e9\u00e9n afspraak", "Eventueel met een woord in de titel"},
                    {"Het regent of vriest n\u00edet", "Bijvoorbeeld: alleen bij fietsweer"},
                    {"Het is vandaag g\u00e9\u00e9n feestdag", "Uitslapen op Pasen, Koningsdag, Kerst\u2026"},
                    {"Vandaag valt n\u00edet in een periode", "Bijvoorbeeld: niet tijdens je vakantie"},
                    {"Even of oneven week", "Voor roosters die om de week wisselen"}
            } : new String[][]{
                    {"Ik ben op een plek", "Bijvoorbeeld: alleen als ik thuis ben"},
                    {"Ik ben op een wifi-netwerk", "Werkt binnenshuis vaak beter dan gps"},
                    {"Telefoon ligt aan de oplader", "Dan lig je waarschijnlijk in bed"},
                    {"Ik heb vandaag een afspraak", "Eventueel met een woord in de titel"},
                    {"Het regent of vriest", "Bijvoorbeeld: eerder op als je moet krabben"},
                    {"Het is vandaag een feestdag", "Nederlandse feestdagen"},
                    {"Vandaag valt in een periode", "Bijvoorbeeld: alleen tijdens een stage"},
                    {"Even of oneven week", "Voor roosters die om de week wisselen"}
            };
            for (int i = 0; i < opts.length; i++) {
                ((TextView) opts[i].findViewById(R.id.title)).setText(t[i][0]);
                ((TextView) opts[i].findViewById(R.id.subtitle)).setText(t[i][1]);
            }
        };
        label.run();
        mode.addOnButtonCheckedListener((g, id, checked) -> {
            if (checked) label.run();
        });
        for (int i = 0; i < opts.length; i++) {
            final int which = i;
            opts[i].setOnClickListener(x -> {
                boolean not = mode.getCheckedButtonId() == R.id.modeNo;
                sheet.dismiss();
                chosen(which, not);
            });
        }
        sheet.setContentView(v);
        sheet.show();
    }

    private void chosen(int which, boolean not) {
        switch (which) {
            case 0:
                choosePlace(not);
                break;
            case 1: {
                String now = ConditionChecker.wifiState(this).ssid;
                askText(not ? "Niet op welk wifi-netwerk?" : "Op welk wifi-netwerk?", "Naam van het netwerk",
                        now == null ? "" : now, now != null ? "Je bent nu verbonden met " + now : null, false,
                        s -> add(U.json("type", "wifi", "ssid", s, "not", not)));
                break;
            }
            case 2:
                add(U.json("type", "charging", "not", not));
                break;
            case 3:
                askText(not ? "Geen afspraak vandaag" : "Afspraak vandaag", "Woord in de titel (mag leeg)", "",
                        "Leeg laten = elke afspraak telt", true, s -> {
                            JSONObject c = s.isEmpty() ? U.json("type", "calendar", "not", not)
                                    : U.json("type", "calendar", "keyword", s, "not", not);
                            add(c);
                        });
                break;
            case 4: {
                String[] kinds = not ? new String[]{"Droog weer (geen regen)", "Geen vorst"}
                        : new String[]{"Regen", "Vorst (rond of onder 0 \u00b0C)"};
                new MaterialAlertDialogBuilder(this).setTitle(not ? "Alleen als het\u2026" : "Alleen bij\u2026")
                        .setItems(kinds, (d, w) -> add(U.json("type", "weather", "kind", w == 0 ? "rain" : "frost", "not", not)))
                        .show();
                break;
            }
            case 5:
                add(U.json("type", "holiday", "not", not));
                break;
            case 6: {
                MaterialDatePicker<androidx.core.util.Pair<Long, Long>> p = MaterialDatePicker.Builder.dateRangePicker()
                        .setTitleText(not ? "Niet in deze periode" : "Alleen in deze periode")
                        .setPositiveButtonText("Kiezen")
                        .build();
                p.addOnPositiveButtonClickListener(sel -> {
                    if (sel == null || sel.first == null || sel.second == null) return;
                    String from = java.time.Instant.ofEpochMilli(sel.first).atZone(java.time.ZoneOffset.UTC).toLocalDate().toString();
                    String to = java.time.Instant.ofEpochMilli(sel.second).atZone(java.time.ZoneOffset.UTC).toLocalDate().toString();
                    add(U.json("type", "period", "from", from, "to", to, "not", not));
                });
                p.show(getSupportFragmentManager(), "period");
                break;
            }
            case 7: {
                int w = java.time.LocalDate.now().get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR);
                String[] opts = {"Even weken" + (w % 2 == 0 ? " (nu: week " + w + ")" : ""),
                        "Oneven weken" + (w % 2 == 1 ? " (nu: week " + w + ")" : "")};
                new MaterialAlertDialogBuilder(this).setTitle("Alleen in\u2026")
                        .setItems(opts, (d, i) -> add(U.json("type", "week", "parity", i == 0 ? "even" : "odd")))
                        .show();
                break;
            }
        }
    }

    private void choosePlace(boolean not) {
        List<Place> ps = Store.places(this);
        if (ps.isEmpty()) {
            new MaterialAlertDialogBuilder(this)
                    .setIcon(R.drawable.ic_place)
                    .setTitle("Nog geen plekken")
                    .setMessage("Maak eerst een plek aan, zoals Thuis. Ga daarvoor op die plek staan en tik op “Plek hier”.")
                    .setPositiveButton("Naar plekken", (d, w) -> startActivity(new Intent(this, PlacesActivity.class)))
                    .setNegativeButton("Annuleren", null)
                    .show();
            return;
        }
        String[] names = new String[ps.size()];
        for (int i = 0; i < names.length; i++) names[i] = ps.get(i).name;
        new MaterialAlertDialogBuilder(this).setTitle(not ? "Niet bij welke plek?" : "Bij welke plek?")
                .setItems(names, (d, w) -> add(U.json("type", "place", "place", names[w], "not", not)))
                .show();
    }

    private void askText(String title, String hint, String prefill, String helper, boolean allowEmpty, Consumer<String> done) {
        View v = getLayoutInflater().inflate(R.layout.dialog_text, null);
        TextInputLayout lay = v.findViewById(R.id.inputLayout);
        TextInputEditText in = v.findViewById(R.id.input);
        lay.setHint(hint);
        if (helper != null) lay.setHelperText(helper);
        in.setText(prefill);
        androidx.appcompat.app.AlertDialog dlg = new MaterialAlertDialogBuilder(this).setTitle(title).setView(v)
                .setPositiveButton("Toevoegen", null)
                .setNegativeButton("Annuleren", null)
                .show();
        dlg.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(x -> {
            String s = in.getText() == null ? "" : in.getText().toString().trim();
            if (!allowEmpty && s.isEmpty()) {
                lay.setError("Vul een naam in");
                return;
            }
            dlg.dismiss();
            done.accept(s);
        });
        in.requestFocus();
    }

    private void add(JSONObject c) {
        conds.put(c);
        dirty = true;
        renderConds();
    }

    // ---- opslaan ----

    private Alarm collect() {
        String l = label.getText() == null ? "" : label.getText().toString().trim();
        a.label = l.isEmpty() ? "Wekker" : l;
        a.days.clear();
        for (int i = 0; i < 7; i++) if (days.getCheckedButtonIds().contains(DAY_IDS[i])) a.days.add(i + 1);
        a.match = match.getCheckedButtonId() == R.id.matchAny ? "any" : "all";
        a.conditions = conds;
        a.snoozeMinutes = (int) snooze.getValue();
        a.date = a.days.isEmpty() ? Alarm.nextDate(a.hour, a.minute) : null;
        return a;
    }

    private void close() {
        if (!dirty) {
            finish();
            return;
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("Wijzigingen opslaan?")
                .setPositiveButton("Opslaan", (d, w) -> save())
                .setNegativeButton("Weggooien", (d, w) -> finish())
                .setNeutralButton("Annuleren", null)
                .show();
    }

    private void save() {
        if (busy) return;
        if (!Supa.isLinked()) {
            Snackbar.make(root, "Koppel de app eerst (zie het hoofdscherm)", Snackbar.LENGTH_LONG).show();
            return;
        }
        busy = true;
        Alarm x = collect();
        x.enabled = true;
        ex.execute(() -> {
            try {
                JSONObject body = x.toJson();
                if (isNew) Supa.insertAlarm(body);
                else Supa.updateAlarm(x.id, body);
                Sync.run(getApplicationContext());
                runOnUiThread(() -> {
                    U.toast(this, x.label + " opgeslagen");
                    finish();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    busy = false;
                    Snackbar.make(root, "Opslaan mislukt: " + e.getMessage(), Snackbar.LENGTH_LONG)
                            .setAction("Opnieuw", v -> save()).show();
                });
            }
        });
    }

    /** Maakt een kopie met dezelfde instellingen (zoals ze nu op het scherm staan). */
    private void duplicate() {
        if (busy) return;
        busy = true;
        Alarm x = collect();
        ex.execute(() -> {
            try {
                JSONObject body = x.toJson();
                body.put("label", x.label + " (kopie)");
                body.put("enabled", true);
                Supa.insertAlarm(body);
                Sync.run(getApplicationContext());
                runOnUiThread(() -> {
                    U.toast(this, "Kopie gemaakt");
                    finish();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    busy = false;
                    Snackbar.make(root, "Kopi\u00ebren mislukt: " + e.getMessage(), Snackbar.LENGTH_LONG).show();
                });
            }
        });
    }

    private void delete() {
        new MaterialAlertDialogBuilder(this)
                .setIcon(R.drawable.ic_delete)
                .setTitle(a.label + " verwijderen?")
                .setMessage("Ook Claude ziet deze wekker dan niet meer.")
                .setPositiveButton("Verwijderen", (d, w) -> ex.execute(() -> {
                    try {
                        Supa.deleteAlarm(a.id);
                        Sync.run(getApplicationContext());
                        runOnUiThread(() -> {
                            U.toast(this, "Wekker verwijderd");
                            finish();
                        });
                    } catch (Exception e) {
                        runOnUiThread(() -> Snackbar.make(root, "Verwijderen mislukt: " + e.getMessage(),
                                Snackbar.LENGTH_LONG).show());
                    }
                }))
                .setNegativeButton("Annuleren", null)
                .show();
    }

    // ---- testen ----

    private void test() {
        Alarm x = collect();
        BottomSheetDialog sheet = new BottomSheetDialog(this);
        View v = getLayoutInflater().inflate(R.layout.sheet_test, null);
        sheet.setContentView(v);
        sheet.show();
        v.findViewById(R.id.close).setOnClickListener(c -> sheet.dismiss());
        ex.execute(() -> {
            ConditionChecker.Result r = ConditionChecker.evaluate(getApplicationContext(), x);
            runOnUiThread(() -> {
                if (isDestroyed() || !sheet.isShowing()) return;
                showResult(v, r);
            });
        });
    }

    private void showResult(View v, ConditionChecker.Result r) {
        v.findViewById(R.id.loading).setVisibility(View.GONE);
        v.findViewById(R.id.result).setVisibility(View.VISIBLE);
        ImageView icon = v.findViewById(R.id.resultIcon);
        icon.setImageResource(r.pass ? R.drawable.ic_alarm : R.drawable.ic_snooze);
        if (!r.pass) {
            icon.setBackgroundResource(R.drawable.bg_circle_tertiary);
            icon.setImageTintList(android.content.res.ColorStateList.valueOf(
                    U.color(v, com.google.android.material.R.attr.colorOnTertiaryContainer)));
        }
        ((TextView) v.findViewById(R.id.resultTitle)).setText(r.pass ? "Hij zou nu afgaan" : "Hij zou nu worden overgeslagen");
        ((TextView) v.findViewById(R.id.resultSub)).setText(r.lines.isEmpty() ? "Er zijn geen voorwaarden"
                : r.lines.size() == 1 ? "Op dit moment, hier" : r.any ? "Minstens één moet kloppen" : "Alles moet kloppen");
        LinearLayout lines = v.findViewById(R.id.lines);
        int ok = U.color(v, androidx.appcompat.R.attr.colorPrimary);
        int bad = U.color(v, androidx.appcompat.R.attr.colorError);
        for (ConditionChecker.Line l : r.lines) {
            View row = getLayoutInflater().inflate(R.layout.item_row, lines, false);
            ImageView ic = row.findViewById(R.id.icon);
            ic.setImageResource(l.ok ? R.drawable.ic_check_circle : R.drawable.ic_cancel);
            ic.setImageTintList(android.content.res.ColorStateList.valueOf(l.ok ? ok : bad));
            ((TextView) row.findViewById(R.id.title)).setText(l.text);
            ((TextView) row.findViewById(R.id.subtitle)).setText(U.cap(l.why)
                    + (l.unknown ? ". Telt voor de zekerheid als goed." : ""));
            row.findViewById(R.id.chevron).setVisibility(View.GONE);
            row.setClickable(false);
            row.setBackground(null);
            lines.addView(row);
        }
    }
}
