package nl.slimmewekker;

import android.content.Context;
import android.view.View;
import android.widget.Toast;

import com.google.android.material.color.MaterialColors;

import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Locale;
import java.util.TreeSet;

/** Kleine hulpfuncties voor tekst en opmaak. */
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

    static int color(View v, int attr) {
        return MaterialColors.getColor(v, attr);
    }

    static void toast(Context c, String s) {
        Toast.makeText(c, s, Toast.LENGTH_LONG).show();
    }

    static String cap(String s) {
        return s == null || s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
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
        for (int d : a.days) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(DAYS[d - 1]);
        }
        return cap(sb.toString());
    }

    /** Korte tekst voor een voorwaarde, zoals op een chip. */
    static String cond(JSONObject c) {
        boolean not = c.optBoolean("not", false);
        String t = c.optString("type");
        switch (t) {
            case "place":
                return (not ? "Niet bij " : "Bij ") + c.optString("place");
            case "wifi":
                return (not ? "Niet op wifi " : "Op wifi ") + c.optString("ssid");
            case "charging":
                return not ? "Niet aan de oplader" : "Aan de oplader";
            case "calendar": {
                String k = str(c, "keyword");
                k = k == null ? "" : k.trim();
                return (not ? "Geen afspraak" : "Afspraak") + " vandaag"
                        + (k.isEmpty() ? "" : " met “" + k + "”");
            }
            case "holiday":
                return not ? "Geen feestdag" : "Feestdag";
            case "week": {
                boolean even = !"odd".equals(str(c, "parity"));
                return not ? "Niet in " + (even ? "even weken" : "oneven weken") : (even ? "Even weken" : "Oneven weken");
            }
            case "period": {
                String p = period(str(c, "from"), str(c, "to"));
                return not ? "Niet " + p : cap(p);
            }
            case "weather": {
                boolean frost = "frost".equals(str(c, "kind"));
                if (frost) return not ? "Geen vorst" : "Vorst";
                return not ? "Droog weer" : "Regen";
            }
            default:
                return "Onbekend: " + t;
        }
    }

    static int condIcon(String type) {
        switch (type == null ? "" : type) {
            case "place": return R.drawable.ic_place;
            case "wifi": return R.drawable.ic_wifi;
            case "charging": return R.drawable.ic_battery;
            case "calendar": return R.drawable.ic_event;
            case "holiday": return R.drawable.ic_flag;
            case "week": return R.drawable.ic_repeat;
            case "period": return R.drawable.ic_date_range;
            case "weather": return R.drawable.ic_water_drop;
            default: return R.drawable.ic_alarm;
        }
    }

    /** "van 20 dec t/m 4 jan" */
    static String period(String from, String to) {
        try {
            DateTimeFormatter f = DateTimeFormatter.ofPattern("d MMM", NL);
            return "van " + LocalDate.parse(from).format(f) + " t/m " + LocalDate.parse(to).format(f);
        } catch (Exception e) {
            return "in een periode";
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

    /** "vandaag", "gisteren" of "ma 7 dec" */
    static String day(long ms) {
        LocalDate d = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate();
        LocalDate today = LocalDate.now();
        if (d.equals(today)) return "Vandaag";
        if (d.equals(today.minusDays(1))) return "Gisteren";
        return cap(d.format(DateTimeFormatter.ofPattern(
                d.getYear() == today.getYear() ? "EEEE d MMMM" : "EEEE d MMMM yyyy", NL)));
    }

    /** "over 7 u 12 min" */
    static String until(long ms) {
        long min = (long) Math.ceil((ms - System.currentTimeMillis()) / 60_000.0);
        if (min <= 0) return "nu";
        if (min < 60) return "over " + min + " min";
        long h = min / 60, m = min % 60;
        if (h < 24) return "over " + h + " u" + (m == 0 ? "" : " " + m + " min");
        long d = h / 24;
        h = h % 24;
        return "over " + d + (d == 1 ? " dag" : " dagen") + (h == 0 ? "" : " en " + h + " u");
    }

    /** Wanneer gaat hij af, voor op een wekkerkaart. */
    static String next(long ms) {
        long diff = ms - System.currentTimeMillis();
        if (diff < 24 * 3_600_000L) return cap(until(ms));
        ZonedDateTime z = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault());
        return cap(z.format(DateTimeFormatter.ofPattern("EEEE d MMM", NL))) + " · " + until(ms);
    }

    static String distance(float m) {
        if (m < 1000) return Math.round(m) + " m";
        return String.format(NL, "%.1f km", m / 1000f);
    }
}
