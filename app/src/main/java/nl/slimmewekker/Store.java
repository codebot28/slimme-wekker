package nl.slimmewekker;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Lokale kopie van wekkers en plekken, zodat de wekker ook zonder internet werkt. */
final class Store {
    private Store() {}

    private static SharedPreferences p(Context c) {
        return c.getApplicationContext().getSharedPreferences("wekker", Context.MODE_PRIVATE);
    }

    private static JSONArray arr(Context c, String k) {
        try {
            return new JSONArray(p(c).getString(k, "[]"));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    private static JSONObject obj(Context c, String k) {
        try {
            return new JSONObject(p(c).getString(k, "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    // ---- koppelcode ----

    static String appKey(Context c) {
        return p(c).getString("appKey", "");
    }

    static void setAppKey(Context c, String key) {
        p(c).edit().putString("appKey", key).commit();
    }

    // ---- instellingen ----

    /** Gekozen wekkergeluid, of null voor het standaard wekkergeluid van de telefoon. */
    static String sound(Context c) {
        String s = p(c).getString("sound", null);
        return s == null || s.isEmpty() ? null : s;
    }

    static void setSound(Context c, String uri) {
        p(c).edit().putString("sound", uri).apply();
    }

    static boolean vibrate(Context c) {
        return p(c).getBoolean("vibrate", true);
    }

    static void setVibrate(Context c, boolean on) {
        p(c).edit().putBoolean("vibrate", on).apply();
    }

    static boolean fadeIn(Context c) {
        return p(c).getBoolean("fadeIn", false);
    }

    static void setFadeIn(Context c, boolean on) {
        p(c).edit().putBoolean("fadeIn", on).apply();
    }

    static int autoStopMin(Context c) {
        return p(c).getInt("autoStopMin", 10);
    }

    static void setAutoStopMin(Context c, int min) {
        p(c).edit().putInt("autoStopMin", min).apply();
    }

    static int defaultSnooze(Context c) {
        return p(c).getInt("defaultSnooze", 5);
    }

    static void setDefaultSnooze(Context c, int min) {
        p(c).edit().putInt("defaultSnooze", min).apply();
    }

    // ---- update-check ----

    static long lastUpdateCheck(Context c) {
        return p(c).getLong("lastUpdateCheck", 0);
    }

    static void setLastUpdateCheck(Context c, long t) {
        p(c).edit().putLong("lastUpdateCheck", t).apply();
    }

    // ---- wekkers ----

    static synchronized List<Alarm> alarms(Context c) {
        JSONArray a = arr(c, "alarms");
        List<Alarm> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            try {
                Alarm al = Alarm.fromJson(a.getJSONObject(i));
                if (al.id != null) out.add(al);
            } catch (Exception ignored) {
            }
        }
        out.sort((x, y) -> (x.hour * 60 + x.minute) - (y.hour * 60 + y.minute));
        return out;
    }

    static synchronized Alarm alarm(Context c, String id) {
        for (Alarm a : alarms(c)) if (a.id.equals(id)) return a;
        return null;
    }

    static synchronized void saveAlarms(Context c, JSONArray a) {
        p(c).edit().putString("alarms", a.toString()).commit();
    }

    static synchronized void setEnabledLocal(Context c, String id, boolean enabled) {
        patchLocal(c, id, "enabled", enabled);
    }

    /** Past één veld van een wekker lokaal aan (de sync met Supabase volgt los). */
    static synchronized void patchLocal(Context c, String id, String key, Object value) {
        JSONArray a = arr(c, "alarms");
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && id.equals(U.str(o, "id"))) {
                try {
                    o.put(key, value == null ? JSONObject.NULL : value);
                } catch (JSONException ignored) {
                }
            }
        }
        saveAlarms(c, a);
    }

    static boolean mathStop(Context c) {
        return p(c).getBoolean("mathStop", false);
    }

    static void setMathStop(Context c, boolean on) {
        p(c).edit().putBoolean("mathStop", on).apply();
    }

    // ---- plekken ----

    static synchronized List<Place> places(Context c) {
        JSONArray a = arr(c, "places");
        List<Place> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) out.add(Place.fromJson(o));
        }
        return out;
    }

    static synchronized void savePlaces(Context c, JSONArray a) {
        p(c).edit().putString("places", a.toString()).commit();
    }

    static Place place(Context c, String name) {
        if (name == null) return null;
        for (Place p : places(c)) if (p.name != null && p.name.equalsIgnoreCase(name.trim())) return p;
        return null;
    }

    // ---- sync-status ----

    static synchronized void setSync(Context c, long time, String error) {
        SharedPreferences.Editor e = p(c).edit().putLong("lastSync", time);
        if (error == null) e.remove("lastError");
        else e.putString("lastError", error);
        e.commit();
    }

    static long lastSync(Context c) {
        return p(c).getLong("lastSync", 0);
    }

    static String lastError(Context c) {
        return p(c).getString("lastError", null);
    }

    // ---- ingeplande tijden (id -> millis) ----

    static synchronized JSONObject scheduled(Context c) {
        return obj(c, "scheduled");
    }

    static synchronized void setScheduled(Context c, JSONObject o) {
        p(c).edit().putString("scheduled", o.toString()).commit();
    }

    // ---- eenmalige wekkers die al geweest zijn ----

    static synchronized void markFired(Context c, Alarm a) {
        JSONObject f = obj(c, "fired");
        try {
            f.put(a.id, a.updatedAt == null ? "" : a.updatedAt);
        } catch (JSONException ignored) {
        }
        p(c).edit().putString("fired", f.toString()).commit();
    }

    /** True als deze versie van een eenmalige wekker al is afgegaan of overgeslagen. */
    static synchronized boolean wasFired(Context c, Alarm a) {
        JSONObject f = obj(c, "fired");
        return f.has(a.id) && f.optString(a.id).equals(a.updatedAt == null ? "" : a.updatedAt);
    }
}
