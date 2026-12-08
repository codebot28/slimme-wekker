package nl.slimmewekker;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.TreeSet;

/** Een wekker zoals hij in Supabase (tabel alarms) staat. */
final class Alarm {
    String id;
    String label = "Wekker";
    int hour = 7, minute = 0;
    /** 1 = maandag ... 7 = zondag. Leeg = eenmalig. */
    final TreeSet<Integer> days = new TreeSet<>();
    /** Datum voor een eenmalige wekker (mag leeg zijn). */
    LocalDate date;
    boolean enabled = true;
    String match = "all";
    JSONArray conditions = new JSONArray();
    int snoozeMinutes = 5;
    String note;
    String createdBy = "app";
    String updatedAt = "";
    /** Op deze datum gaat een herhalende wekker één keer niet af. */
    LocalDate skipDate;

    static Alarm fromJson(JSONObject o) {
        Alarm a = new Alarm();
        a.id = U.str(o, "id");
        String label = U.str(o, "label");
        a.label = label == null || label.isEmpty() ? "Wekker" : label;
        String t = U.str(o, "alarm_time");
        if (t != null) {
            String[] p = t.split(":");
            a.hour = Integer.parseInt(p[0]);
            a.minute = Integer.parseInt(p[1]);
        }
        JSONArray d = o.optJSONArray("days");
        if (d != null) for (int i = 0; i < d.length(); i++) {
            int v = d.optInt(i);
            if (v >= 1 && v <= 7) a.days.add(v);
        }
        String ds = U.str(o, "alarm_date");
        a.date = ds == null || ds.isEmpty() ? null : LocalDate.parse(ds);
        String sk = U.str(o, "skip_date");
        try {
            a.skipDate = sk == null || sk.isEmpty() ? null : LocalDate.parse(sk);
        } catch (Exception e) {
            a.skipDate = null;
        }
        a.enabled = o.optBoolean("enabled", true);
        a.match = "any".equals(U.str(o, "match")) ? "any" : "all";
        JSONArray c = o.optJSONArray("conditions");
        a.conditions = c == null ? new JSONArray() : c;
        a.snoozeMinutes = o.optInt("snooze_minutes", 5);
        a.note = U.str(o, "note");
        String cb = U.str(o, "created_by");
        a.createdBy = cb == null ? "app" : cb;
        String up = U.str(o, "updated_at");
        a.updatedAt = up == null ? "" : up;
        return a;
    }

    /** Velden die de app naar Supabase stuurt bij opslaan. */
    JSONObject toJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("label", label);
        o.put("alarm_time", U.two(hour) + ":" + U.two(minute));
        JSONArray d = new JSONArray();
        for (int x : days) d.put(x);
        o.put("days", d);
        o.put("alarm_date", date == null ? JSONObject.NULL : date.toString());
        o.put("enabled", enabled);
        o.put("match", match);
        o.put("conditions", conditions);
        o.put("snooze_minutes", snoozeMinutes);
        return o;
    }

    boolean isOneOff() {
        return days.isEmpty();
    }

    /** Eerstvolgende datum waarop dit tijdstip nog moet komen (vandaag of morgen). */
    static LocalDate nextDate(int hour, int minute) {
        LocalTime now = LocalTime.now();
        LocalTime t = LocalTime.of(hour, minute);
        return t.isAfter(now) ? LocalDate.now() : LocalDate.now().plusDays(1);
    }

    /** Volgende moment waarop de wekker moet gaan, of null als hij niet meer gaat. */
    ZonedDateTime next(ZonedDateTime now) {
        if (!enabled) return null;
        LocalTime t = LocalTime.of(hour, minute);
        if (!days.isEmpty()) {
            for (int i = 0; i <= 14; i++) {
                LocalDate d = now.toLocalDate().plusDays(i);
                if (!days.contains(d.getDayOfWeek().getValue())) continue;
                if (d.equals(skipDate)) continue;
                ZonedDateTime c = ZonedDateTime.of(d, t, now.getZone());
                if (c.isAfter(now)) return c;
            }
            return null;
        }
        if (date != null) {
            ZonedDateTime c = ZonedDateTime.of(date, t, now.getZone());
            return c.isAfter(now) ? c : null;
        }
        ZonedDateTime c = ZonedDateTime.of(now.toLocalDate(), t, now.getZone());
        return c.isAfter(now) ? c : c.plusDays(1);
    }
}
