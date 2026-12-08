package nl.slimmewekker;

import android.content.res.ColorStateList;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.google.android.material.appbar.MaterialToolbar;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.OffsetDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Wat er met je wekkers gebeurd is: afgegaan, overgeslagen, gesnoozed. */
public class LogActivity extends AppCompatActivity {
    private LinearLayout list;
    private TextView message;
    private SwipeRefreshLayout refresh;
    private final ExecutorService ex = Executors.newSingleThreadExecutor();
    /** Alleen voor tests: vaste inhoud in plaats van Supabase. */
    static JSONArray testData;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_log);
        list = findViewById(R.id.list);
        message = findViewById(R.id.message);
        refresh = findViewById(R.id.refresh);
        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());
        View root = findViewById(R.id.root);
        refresh.setColorSchemeColors(U.color(root, androidx.appcompat.R.attr.colorPrimary));
        refresh.setProgressBackgroundColorSchemeColor(
                U.color(root, com.google.android.material.R.attr.colorSurfaceContainerHigh));
        refresh.setOnRefreshListener(this::load);
        refresh.setRefreshing(true);
        load();
    }

    private void load() {
        if (testData != null) {
            show(testData, null);
            return;
        }
        ex.execute(() -> {
            JSONArray arr = null;
            String err = null;
            try {
                arr = Supa.log(60);
            } catch (Exception e) {
                err = e.getMessage();
            }
            final JSONArray fa = arr;
            final String fe = err;
            runOnUiThread(() -> show(fa, fe));
        });
    }

    private void show(JSONArray arr, String err) {
        if (isDestroyed()) return;
        refresh.setRefreshing(false);
        list.removeAllViews();
        if (arr == null || arr.length() == 0) {
            message.setVisibility(View.VISIBLE);
            message.setText(arr == null ? "Kon het logboek niet laden.\n" + (err == null ? "" : err)
                    : "Nog niets gebeurd. Hier zie je straks wanneer een wekker afging of werd overgeslagen, en waarom.");
            return;
        }
        message.setVisibility(View.GONE);
        String lastDay = null;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String ts = U.str(o, "scheduled_for");
            if (ts == null) ts = U.str(o, "logged_at");
            long ms = 0;
            try {
                ms = OffsetDateTime.parse(ts).toInstant().toEpochMilli();
            } catch (Exception ignored) {
            }
            String day = ms == 0 ? "Onbekend" : U.day(ms);
            if (!day.equals(lastDay)) {
                TextView h = new TextView(this);
                h.setText(day);
                h.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_TitleSmall);
                h.setTextColor(U.color(list, androidx.appcompat.R.attr.colorPrimary));
                h.setPadding(U.dp(this, 20), U.dp(this, lastDay == null ? 8 : 20), U.dp(this, 20), U.dp(this, 4));
                list.addView(h);
                lastDay = day;
            }
            list.addView(row(o, ms));
        }
    }

    private View row(JSONObject o, long ms) {
        View row = getLayoutInflater().inflate(R.layout.item_log, list, false);
        String outcome = U.str(o, "outcome");
        ImageView icon = row.findViewById(R.id.icon);
        int iconRes;
        String what;
        boolean warn = false;
        switch (outcome == null ? "" : outcome) {
            case "rang":
                iconRes = R.drawable.ic_alarm;
                what = "afgegaan";
                break;
            case "skipped":
                iconRes = R.drawable.ic_cancel;
                what = "overgeslagen";
                warn = true;
                break;
            case "snoozed":
                iconRes = R.drawable.ic_snooze;
                what = "gesnoozed";
                break;
            case "dismissed":
                iconRes = R.drawable.ic_check;
                what = "uitgezet";
                break;
            default:
                iconRes = R.drawable.ic_history;
                what = outcome == null ? "" : outcome;
        }
        icon.setImageResource(iconRes);
        if (warn) {
            icon.setBackgroundResource(R.drawable.bg_circle_tertiary);
            icon.setImageTintList(ColorStateList.valueOf(
                    U.color(row, com.google.android.material.R.attr.colorOnTertiaryContainer)));
        }
        String label = U.str(o, "label");
        ((TextView) row.findViewById(R.id.title)).setText((label == null ? "Wekker" : label) + " " + what);
        ((TextView) row.findViewById(R.id.time)).setText(ms == 0 ? "" : U.time(ms));
        TextView det = row.findViewById(R.id.details);
        String d = U.str(o, "details");
        if (d == null || d.trim().isEmpty()) det.setVisibility(View.GONE);
        else det.setText(d.trim());
        return row;
    }
}
