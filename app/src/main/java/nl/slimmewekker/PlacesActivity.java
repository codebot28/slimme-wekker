package nl.slimmewekker;

import android.location.Location;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.slider.Slider;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import org.json.JSONObject;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class PlacesActivity extends AppCompatActivity {
    private View root;
    private LinearLayout list, empty;
    private ExtendedFloatingActionButton fab;
    private volatile Location here;
    private final ExecutorService ex = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_places);
        root = findViewById(R.id.root);
        list = findViewById(R.id.list);
        empty = findViewById(R.id.empty);
        fab = findViewById(R.id.fab);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        fab.setOnClickListener(v -> addHere());
        NestedScrollView scroll = findViewById(R.id.scroll);
        scroll.setOnScrollChangeListener((NestedScrollView.OnScrollChangeListener) (v, x, y, ox, oy) -> {
            if (y > oy + 6) fab.shrink();
            else if (y < oy - 6) fab.extend();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
        if (Locator.hasPermission(this) && !Sync.offline) {
            ex.execute(() -> {
                here = Locator.get(getApplicationContext(), 15_000);
                runOnUiThread(this::render);
            });
        }
    }

    private void snack(String s) {
        Snackbar.make(root, s, Snackbar.LENGTH_LONG).setAnchorView(fab).show();
    }

    private void render() {
        if (isDestroyed()) return;
        list.removeAllViews();
        List<Place> ps = Store.places(this);
        empty.setVisibility(ps.isEmpty() ? View.VISIBLE : View.GONE);
        Location l = here;
        for (Place pl : ps) {
            View card = getLayoutInflater().inflate(R.layout.item_place, list, false);
            ((TextView) card.findViewById(R.id.name)).setText(pl.name);
            String sub = "Straal " + pl.radius + " m" + (pl.wifi != null ? " · wifi " + pl.wifi : "");
            ((TextView) card.findViewById(R.id.subtitle)).setText(sub);
            TextView status = card.findViewById(R.id.status);
            if (l != null) {
                float[] d = new float[1];
                Location.distanceBetween(l.getLatitude(), l.getLongitude(), pl.lat, pl.lng, d);
                boolean inside = d[0] <= pl.radius;
                status.setText(inside ? "Je bent hier" : U.distance(d[0]) + " hiervandaan");
                if (!inside) {
                    status.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                            U.color(card, com.google.android.material.R.attr.colorSurfaceContainerHighest)));
                    status.setTextColor(U.color(card, com.google.android.material.R.attr.colorOnSurfaceVariant));
                }
                status.setVisibility(View.VISIBLE);
            }
            card.setOnClickListener(v -> placeDialog(pl, here, null));
            list.addView(card);
        }
    }

    private void addHere() {
        if (!Locator.hasPermission(this)) {
            snack("Sta eerst locatie toe (zie het hoofdscherm)");
            return;
        }
        fab.setEnabled(false);
        fab.setText("Locatie bepalen…");
        ex.execute(() -> {
            Location l = Locator.get(getApplicationContext(), 25_000);
            String ssid = ConditionChecker.wifiState(getApplicationContext()).ssid;
            here = l;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                fab.setEnabled(true);
                fab.setText("Plek hier");
                if (l == null) snack("Kon je locatie niet bepalen. Staat locatie aan?");
                else placeDialog(null, l, ssid);
            });
        });
    }

    private static int snap(int r) {
        int v = Math.round(r / 25f) * 25;
        return Math.max(25, Math.min(2000, v));
    }

    private void placeDialog(Place existing, Location loc, String ssid) {
        View form = getLayoutInflater().inflate(R.layout.dialog_place, null);
        TextInputLayout nameLayout = form.findViewById(R.id.nameLayout);
        TextInputEditText name = form.findViewById(R.id.name);
        TextInputEditText wifi = form.findViewById(R.id.wifi);
        TextInputLayout wifiLayout = form.findViewById(R.id.wifiLayout);
        Slider radius = form.findViewById(R.id.radius);
        TextView radiusValue = form.findViewById(R.id.radiusValue);
        MaterialSwitch move = form.findViewById(R.id.move);
        TextView acc = form.findViewById(R.id.accuracy);

        if (existing != null) name.setText(existing.name);
        String w = existing != null ? existing.wifi : ssid;
        wifi.setText(w == null ? "" : w);
        if (existing == null && ssid != null) wifiLayout.setHelperText("Je bent nu verbonden met dit netwerk");

        radius.setValue(snap(existing != null ? existing.radius : 150));
        radiusValue.setText((int) radius.getValue() + " m");
        radius.addOnChangeListener((s, v, u) -> radiusValue.setText((int) v + " m"));

        if (existing != null && loc != null) move.setVisibility(View.VISIBLE);
        if (existing == null && loc != null) {
            acc.setText("Nauwkeurigheid van je locatie: ±" + Math.round(loc.getAccuracy()) + " m");
            acc.setVisibility(View.VISIBLE);
        }

        MaterialAlertDialogBuilder b = new MaterialAlertDialogBuilder(this)
                .setTitle(existing == null ? "Nieuwe plek" : existing.name)
                .setView(form)
                .setPositiveButton("Opslaan", null)
                .setNegativeButton("Annuleren", null);
        if (existing != null) b.setNeutralButton("Verwijderen", (d, x) -> delete(existing));
        AlertDialog dlg = b.show();
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(x -> {
            String n = name.getText() == null ? "" : name.getText().toString().trim();
            if (n.isEmpty()) {
                nameLayout.setError("Geef de plek een naam");
                return;
            }
            String wf = wifi.getText() == null ? "" : wifi.getText().toString().trim();
            JSONObject body = U.json("name", n, "radius_m", (int) radius.getValue(),
                    "wifi_ssid", wf.isEmpty() ? JSONObject.NULL : wf);
            try {
                if (existing == null || move.isChecked()) {
                    body.put("lat", loc.getLatitude());
                    body.put("lng", loc.getLongitude());
                }
            } catch (Exception ignored) {
            }
            dlg.dismiss();
            save(existing, body);
        });
        if (existing == null) name.requestFocus();
    }

    private void save(Place existing, JSONObject body) {
        ex.execute(() -> {
            try {
                if (existing == null) Supa.insertPlace(body);
                else Supa.updatePlace(existing.id, body);
                Sync.run(getApplicationContext());
                runOnUiThread(() -> {
                    snack(body.optString("name") + " opgeslagen");
                    render();
                });
            } catch (Exception e) {
                runOnUiThread(() -> snack("Opslaan mislukt: " + e.getMessage()));
            }
        });
    }

    private void delete(Place pl) {
        new MaterialAlertDialogBuilder(this)
                .setIcon(R.drawable.ic_delete)
                .setTitle(pl.name + " verwijderen?")
                .setMessage("Wekkers die deze plek gebruiken gaan dan voor de zekerheid altijd af.")
                .setPositiveButton("Verwijderen", (d, w) -> ex.execute(() -> {
                    try {
                        Supa.deletePlace(pl.id);
                        Sync.run(getApplicationContext());
                        runOnUiThread(() -> {
                            snack(pl.name + " verwijderd");
                            render();
                        });
                    } catch (Exception e) {
                        runOnUiThread(() -> snack("Verwijderen mislukt: " + e.getMessage()));
                    }
                }))
                .setNegativeButton("Annuleren", null)
                .show();
    }
}
