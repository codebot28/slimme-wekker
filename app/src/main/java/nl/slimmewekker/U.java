package nl.slimmewekker;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Locale;
import java.util.TreeSet;

/** Kleine hulpfuncties voor tekst en schermopbouw. */
final class U {
    static final String[] DAYS = {"ma", "di", "wo", "do", "vr", "za", "zo"};
    static final Locale NL = new Locale("nl", "NL");

    private U() {}

    static String str(JSONObject o, String k) {
        return o == null || o.isNull(k) ? null : o.optString(k, null);
    }

    static JSONObject json(Object... kv) {
        JSONObject o = new JSONObject();
        try {
            for (int i = 0; i + 1 < kv.length; i += 2) o.put((String) kv[i], kv[i + 1]);
        } catch (Exception ignored) {
        }
        return o;
    }

    static String two(int n) {
        return n < 10 ? "0" + n : String.valueOf(n);
    }

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static TextView text(Context c, CharSequence s, float sp) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        return t;
    }

    static TextView bold(Context c, CharSequence s, float sp) {
        TextView t = text(c, s, sp);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    static TextView muted(Context c, CharSequence s, float sp) {
        TextView t = text(c, s, sp);
        t.setAlpha(0.7f);
        return t;
    }

    static Button button(Context c, String s, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    static LinearLayout vbox(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout hbox(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout card(Context c) {
        LinearLayout l = vbox(c);
        GradientDrawable g = new GradientDrawable();
        g.setColor(0x1F888888);
        g.setCornerRadius(dp(c, 16));
        l.setBackground(g);
        int p = dp(c, 14);
        l.setPadding(p, p, p, p);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, 10);
        l.setLayoutParams(lp);
        return l;
    }

    static LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
    }

    static LinearLayout.LayoutParams marginTop(Context c, int dp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, dp);
        return lp;
    }

    static void toast(Context c, String s) {
        Toast.makeText(c, s, Toast.LENGTH_LONG).show();
    }

    static String days(Alarm a) {
        if (a.days.isEmpty()) {
            if (a.date != null) return "Eenmalig, " + a.date.format(DateTimeFormatter.ofPattern("EEE d MMM", NL));
            return "Eenmalig";
        }
        if (a.days.size() == 7) return "Elke dag";
        if (a.days.equals(new TreeSet<>(Arrays.asList(1, 2, 3, 4, 5)))) return "Werkdagen";
        if (a.days.equals(new TreeSet<>(Arrays.asList(6, 7)))) return "Weekend";
        StringBuilder sb = new StringBuilder();
        for (int d : a.days) sb.append(DAYS[d - 1]).append(' ');
        return sb.toString().trim();
    }

    static String cond(JSONObject c) {
        boolean not = c.optBoolean("not", false);
        String t = c.optString("type");
        switch (t) {
            case "place":
                return (not ? "Niet op " : "Op ") + c.optString("place");
            case "wifi":
                return (not ? "Niet op wifi " : "Op wifi ") + c.optString("ssid");
            case "charging":
                return not ? "Niet aan de oplader" : "Aan de oplader";
            case "calendar": {
                String k = str(c, "keyword");
                k = k == null ? "" : k.trim();
                return (not ? "Geen afspraak" : "Afspraak") + " in agenda vandaag"
                        + (k.isEmpty() ? "" : " met \"" + k + "\"");
            }
            default:
                return "Onbekende voorwaarde: " + t;
        }
    }

    static String when(long ms) {
        ZonedDateTime z = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault());
        return z.format(DateTimeFormatter.ofPattern("EEE d MMM HH:mm", NL));
    }

    static String time(long ms) {
        ZonedDateTime z = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault());
        return z.format(DateTimeFormatter.ofPattern("HH:mm", NL));
    }

    static String distance(float m) {
        if (m < 1000) return Math.round(m) + " m";
        return String.format(NL, "%.1f km", m / 1000f);
    }
}
