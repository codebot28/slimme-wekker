package nl.slimmewekker;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public class EditAlarmActivity extends Activity {
    private Alarm a;
    private boolean isNew;
    private TextView timeView;
    private EditText label;
    private final boolean[] daySel = new boolean[7];
    private final TextView[] dayChips = new TextView[7];
    private LinearLayout condBox;
    private RadioButton rAny;
    private JSONArray conds;
    private final ExecutorService ex = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        String id = getIntent().getStringExtra("id");
        a = id == null ? null : Store.alarm(this, id);
        isNew = a == null;
        if (isNew) a = new Alarm();
        try {
            conds = new JSONArray(a.conditions.toString());
        } catch (JSONException e) {
            conds = new JSONArray();
        }
        setTitle(isNew ? "Nieuwe wekker" : "Wekker bewerken");

        ScrollView sv = new ScrollView(this);
        LinearLayout root = U.vbox(this);
        int p = U.dp(this, 16);
        root.setPadding(p, p, p, U.dp(this, 40));
        sv.addView(root);

        timeView = U.bold(this, U.two(a.hour) + ":" + U.two(a.minute), 60);
        timeView.setGravity(Gravity.CENTER);
        timeView.setOnClickListener(v -> pickTime());
        root.addView(timeView);
        TextView hint = U.muted(this, "Tik op de tijd om hem te veranderen", 12);
        hint.setGravity(Gravity.CENTER);
        root.addView(hint);

        label = new EditText(this);
        label.setHint("Naam, bijvoorbeeld Werk");
        label.setSingleLine(true);
        if (!isNew) label.setText(a.label);
        root.addView(label, U.marginTop(this, 12));

        root.addView(U.bold(this, "Herhalen", 17), U.marginTop(this, 20));
        LinearLayout days = U.hbox(this);
        for (int i = 0; i < 7; i++) {
            final int idx = i;
            daySel[i] = a.days.contains(i + 1);
            TextView chip = U.text(this, U.DAYS[i], 15);
            chip.setGravity(Gravity.CENTER);
            chip.setOnClickListener(v -> {
                daySel[idx] = !daySel[idx];
                styleChip(idx);
            });
            dayChips[i] = chip;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, U.dp(this, 42), 1);
            lp.setMargins(U.dp(this, 2), 0, U.dp(this, 2), 0);
            days.addView(chip, lp);
            styleChip(i);
        }
        root.addView(days, U.marginTop(this, 8));
        root.addView(U.muted(this, "Geen dag gekozen = gaat één keer af.", 12));

        root.addView(U.bold(this, "Gaat alleen af als…", 17), U.marginTop(this, 20));
        root.addView(U.muted(this, "Zonder voorwaarden gaat de wekker altijd af.", 12));
        condBox = U.vbox(this);
        root.addView(condBox);
        root.addView(U.button(this, "+ Voorwaarde toevoegen", v -> addCondition()), U.marginTop(this, 8));

        RadioGroup rg = new RadioGroup(this);
        RadioButton rAll = new RadioButton(this);
        rAll.setText("Alle voorwaarden moeten kloppen");
        rAll.setId(android.view.View.generateViewId());
        rAny = new RadioButton(this);
        rAny.setText("Minstens één voorwaarde moet kloppen");
        rAny.setId(android.view.View.generateViewId());
        rg.addView(rAll);
        rg.addView(rAny);
        rg.check("any".equals(a.match) ? rAny.getId() : rAll.getId());
        root.addView(rg, U.marginTop(this, 8));

        root.addView(U.button(this, "Test nu: zou hij afgaan?", v -> test()), U.marginTop(this, 20));
        root.addView(U.button(this, "Opslaan", v -> save()), U.marginTop(this, 4));
        if (!isNew) root.addView(U.button(this, "Verwijderen", v -> delete()), U.marginTop(this, 4));

        setContentView(sv);
        renderConds();
    }

    private void styleChip(int i) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(U.dp(this, 21));
        g.setColor(daySel[i] ? 0xFF3D7BF0 : 0x22888888);
        dayChips[i].setBackground(g);
        if (daySel[i]) dayChips[i].setTextColor(Color.WHITE);
        else dayChips[i].setTextColor(label != null ? label.getCurrentTextColor() : Color.GRAY);
    }

    private void pickTime() {
        new TimePickerDialog(this, (tp, h, m) -> {
            a.hour = h;
            a.minute = m;
            timeView.setText(U.two(h) + ":" + U.two(m));
        }, a.hour, a.minute, true).show();
    }

    private void renderConds() {
        condBox.removeAllViews();
        for (int i = 0; i < conds.length(); i++) {
            JSONObject c = conds.optJSONObject(i);
            if (c == null) continue;
            final int idx = i;
            LinearLayout card = U.card(this);
            LinearLayout row = U.hbox(this);
            row.addView(U.text(this, U.cond(c), 15), U.weight(1));
            row.addView(U.button(this, "✕", v -> {
                conds.remove(idx);
                renderConds();
            }));
            card.addView(row);
            condBox.addView(card);
        }
    }

    private void addCondition() {
        String[] opts = {
                "Ik ben op een plek",
                "Ik ben NIET op een plek",
                "Ik ben verbonden met een wifi-netwerk",
                "Ik ben NIET verbonden met een wifi-netwerk",
                "Mijn telefoon ligt aan de oplader",
                "Mijn telefoon ligt NIET aan de oplader",
                "Ik heb vandaag een afspraak in mijn agenda",
                "Ik heb vandaag GEEN afspraak in mijn agenda"
        };
        new AlertDialog.Builder(this).setTitle("Wekker gaat alleen af als…").setItems(opts, (d, which) -> {
            boolean not = which % 2 == 1;
            switch (which / 2) {
                case 0:
                    choosePlace(not);
                    break;
                case 1: {
                    String now = ConditionChecker.wifiState(this).ssid;
                    askText("Naam van het wifi-netwerk", now == null ? "" : now, false,
                            s -> add(U.json("type", "wifi", "ssid", s, "not", not)));
                    break;
                }
                case 2:
                    add(U.json("type", "charging", "not", not));
                    break;
                case 3:
                    askText("Alleen afspraken met dit woord in de titel (mag leeg blijven)", "", true, s -> {
                        JSONObject c = U.json("type", "calendar", "not", not);
                        if (!s.isEmpty()) c = U.json("type", "calendar", "keyword", s, "not", not);
                        add(c);
                    });
                    break;
            }
        }).show();
    }

    private void choosePlace(boolean not) {
        List<Place> ps = Store.places(this);
        if (ps.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("Nog geen plekken")
                    .setMessage("Maak eerst een plek aan, bijvoorbeeld \"Thuis\". Ga daarvoor op die plek staan.")
                    .setPositiveButton("Naar Plekken", (d, w) -> startActivity(new Intent(this, PlacesActivity.class)))
                    .setNegativeButton("Annuleren", null)
                    .show();
            return;
        }
        String[] names = new String[ps.size()];
        for (int i = 0; i < names.length; i++) names[i] = ps.get(i).name;
        new AlertDialog.Builder(this).setTitle(not ? "Niet op welke plek?" : "Op welke plek?")
                .setItems(names, (d, w) -> add(U.json("type", "place", "place", names[w], "not", not)))
                .show();
    }

    private void askText(String title, String prefill, boolean allowEmpty, Consumer<String> done) {
        EditText in = new EditText(this);
        in.setSingleLine(true);
        in.setInputType(InputType.TYPE_CLASS_TEXT);
        in.setText(prefill);
        LinearLayout wrap = U.vbox(this);
        int p = U.dp(this, 20);
        wrap.setPadding(p, U.dp(this, 8), p, 0);
        wrap.addView(in);
        new AlertDialog.Builder(this).setTitle(title).setView(wrap)
                .setPositiveButton("OK", (d, w) -> {
                    String s = in.getText().toString().trim();
                    if (!allowEmpty && s.isEmpty()) U.toast(this, "Vul iets in");
                    else done.accept(s);
                })
                .setNegativeButton("Annuleren", null)
                .show();
    }

    private void add(JSONObject c) {
        conds.put(c);
        renderConds();
    }

    private Alarm collect() {
        String l = label.getText().toString().trim();
        a.label = l.isEmpty() ? "Wekker" : l;
        a.days.clear();
        for (int i = 0; i < 7; i++) if (daySel[i]) a.days.add(i + 1);
        a.match = rAny.isChecked() ? "any" : "all";
        a.conditions = conds;
        a.date = a.days.isEmpty() ? Alarm.nextDate(a.hour, a.minute) : null;
        return a;
    }

    private void save() {
        Alarm x = collect();
        x.enabled = true;
        ex.execute(() -> {
            try {
                JSONObject body = x.toJson();
                if (isNew) Supa.insertAlarm(body);
                else Supa.updateAlarm(x.id, body);
                Sync.run(getApplicationContext());
                runOnUiThread(() -> {
                    U.toast(this, "Opgeslagen");
                    finish();
                });
            } catch (Exception e) {
                runOnUiThread(() -> U.toast(this, "Opslaan mislukt: " + e.getMessage()));
            }
        });
    }

    private void delete() {
        new AlertDialog.Builder(this).setTitle("Wekker verwijderen?")
                .setPositiveButton("Verwijderen", (d, w) -> ex.execute(() -> {
                    try {
                        Supa.deleteAlarm(a.id);
                        Sync.run(getApplicationContext());
                        runOnUiThread(this::finish);
                    } catch (Exception e) {
                        runOnUiThread(() -> U.toast(this, "Verwijderen mislukt: " + e.getMessage()));
                    }
                }))
                .setNegativeButton("Annuleren", null)
                .show();
    }

    private void test() {
        Alarm x = collect();
        U.toast(this, "Bezig met controleren…");
        ex.execute(() -> {
            ConditionChecker.Result r = ConditionChecker.evaluate(getApplicationContext(), x);
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                new AlertDialog.Builder(this)
                        .setTitle(r.pass ? "Ja, hij zou nu afgaan" : "Nee, hij zou nu overgeslagen worden")
                        .setMessage(r.details)
                        .setPositiveButton("OK", null)
                        .show();
            });
        });
    }
}
