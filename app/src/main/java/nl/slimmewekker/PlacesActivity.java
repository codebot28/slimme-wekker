package nl.slimmewekker;

import android.app.Activity;
import android.app.AlertDialog;
import android.location.Location;
import android.os.Bundle;
import android.text.InputType;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class PlacesActivity extends Activity {
    private LinearLayout list;
    private volatile Location here;
    private final ExecutorService ex = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setTitle("Plekken");
        ScrollView sv = new ScrollView(this);
        LinearLayout root = U.vbox(this);
        int p = U.dp(this, 16);
        root.setPadding(p, p, p, U.dp(this, 40));
        sv.addView(root);

        root.addView(U.muted(this, "Een plek is een punt met een straal eromheen. Ga op de plek staan en tik op de knop. "
                + "Koppel er ook je wifi aan: binnenshuis werkt dat betrouwbaarder dan gps.", 13));
        root.addView(U.button(this, "+ Plek op mijn huidige locatie", v -> addHere()), U.marginTop(this, 12));
        list = U.vbox(this);
        root.addView(list);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
        if (Locator.hasPermission(this)) {
            ex.execute(() -> {
                here = Locator.get(getApplicationContext(), 15_000);
                runOnUiThread(this::render);
            });
        }
    }

    private void render() {
        if (isDestroyed()) return;
        list.removeAllViews();
        List<Place> ps = Store.places(this);
        if (ps.isEmpty()) {
            TextView t = U.text(this, "Nog geen plekken.", 15);
            t.setPadding(0, U.dp(this, 20), 0, 0);
            list.addView(t);
        }
        Location l = here;
        for (Place pl : ps) {
            LinearLayout card = U.card(this);
            card.addView(U.bold(this, pl.name, 18));
            StringBuilder sb = new StringBuilder("Straal " + pl.radius + " m");
            if (pl.wifi != null) sb.append(" · wifi: ").append(pl.wifi);
            if (l != null) {
                float[] d = new float[1];
                Location.distanceBetween(l.getLatitude(), l.getLongitude(), pl.lat, pl.lng, d);
                sb.append("\nJe bent nu ").append(U.distance(d[0])).append(" hiervandaan")
                        .append(d[0] <= pl.radius ? " (binnen de straal)" : "");
            }
            card.addView(U.muted(this, sb.toString(), 13));
            card.setOnClickListener(v -> placeDialog(pl, here, null));
            list.addView(card);
        }
    }

    private void addHere() {
        if (!Locator.hasPermission(this)) {
            U.toast(this, "Geef eerst toestemming voor locatie (zie het hoofdscherm)");
            return;
        }
        U.toast(this, "Locatie bepalen…");
        ex.execute(() -> {
            Location l = Locator.get(getApplicationContext(), 25_000);
            String ssid = ConditionChecker.wifiState(getApplicationContext()).ssid;
            here = l;
            runOnUiThread(() -> {
                if (l == null) U.toast(this, "Kon je locatie niet bepalen. Staat locatie aan?");
                else placeDialog(null, l, ssid);
            });
        });
    }

    private void placeDialog(Place existing, Location loc, String ssid) {
        LinearLayout form = U.vbox(this);
        int p = U.dp(this, 20);
        form.setPadding(p, U.dp(this, 8), p, 0);

        EditText name = new EditText(this);
        name.setHint("Naam, bijvoorbeeld Thuis");
        name.setSingleLine(true);
        if (existing != null) name.setText(existing.name);
        form.addView(name);

        form.addView(U.muted(this, "Straal in meters", 12), U.marginTop(this, 8));
        EditText radius = new EditText(this);
        radius.setInputType(InputType.TYPE_CLASS_NUMBER);
        radius.setText(String.valueOf(existing != null ? existing.radius : 150));
        form.addView(radius);

        form.addView(U.muted(this, "Wifi-netwerk op deze plek (mag leeg)", 12), U.marginTop(this, 8));
        EditText wifi = new EditText(this);
        wifi.setSingleLine(true);
        wifi.setText(existing != null ? (existing.wifi == null ? "" : existing.wifi) : (ssid == null ? "" : ssid));
        form.addView(wifi);

        CheckBox move = new CheckBox(this);
        if (existing != null && loc != null) {
            move.setText("Verplaats naar waar ik nu ben");
            form.addView(move, U.marginTop(this, 8));
        }
        if (existing == null && loc != null) {
            form.addView(U.muted(this, "Nauwkeurigheid van je locatie: ±" + Math.round(loc.getAccuracy()) + " m", 12),
                    U.marginTop(this, 8));
        }

        AlertDialog.Builder dlg = new AlertDialog.Builder(this)
                .setTitle(existing == null ? "Nieuwe plek" : existing.name)
                .setView(form)
                .setPositiveButton("Opslaan", (d, w) -> {
                    String n = name.getText().toString().trim();
                    if (n.isEmpty()) {
                        U.toast(this, "Geef de plek een naam");
                        return;
                    }
                    int r;
                    try {
                        r = Integer.parseInt(radius.getText().toString().trim());
                    } catch (NumberFormatException e) {
                        r = 150;
                    }
                    r = Math.max(20, Math.min(5000, r));
                    String wf = wifi.getText().toString().trim();
                    JSONObject body = U.json("name", n, "radius_m", r, "wifi_ssid", wf.isEmpty() ? JSONObject.NULL : wf);
                    try {
                        if (existing == null || move.isChecked()) {
                            body.put("lat", loc.getLatitude());
                            body.put("lng", loc.getLongitude());
                        }
                    } catch (Exception ignored) {
                    }
                    save(existing, body);
                })
                .setNegativeButton("Annuleren", null);
        if (existing != null) dlg.setNeutralButton("Verwijderen", (d, w) -> delete(existing));
        dlg.show();
    }

    private void save(Place existing, JSONObject body) {
        ex.execute(() -> {
            try {
                if (existing == null) Supa.insertPlace(body);
                else Supa.updatePlace(existing.id, body);
                Sync.run(getApplicationContext());
                runOnUiThread(() -> {
                    U.toast(this, "Plek opgeslagen");
                    render();
                });
            } catch (Exception e) {
                runOnUiThread(() -> U.toast(this, "Opslaan mislukt: " + e.getMessage()));
            }
        });
    }

    private void delete(Place pl) {
        new AlertDialog.Builder(this)
                .setTitle(pl.name + " verwijderen?")
                .setMessage("Wekkers die deze plek gebruiken gaan dan voor de zekerheid altijd af.")
                .setPositiveButton("Verwijderen", (d, w) -> ex.execute(() -> {
                    try {
                        Supa.deletePlace(pl.id);
                        Sync.run(getApplicationContext());
                        runOnUiThread(this::render);
                    } catch (Exception e) {
                        runOnUiThread(() -> U.toast(this, "Verwijderen mislukt: " + e.getMessage()));
                    }
                }))
                .setNegativeButton("Annuleren", null)
                .show();
    }
}
