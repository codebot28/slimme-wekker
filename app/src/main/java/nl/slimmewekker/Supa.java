package nl.slimmewekker;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

/** Praat met de Supabase REST API. Alles hier is blokkerend: nooit op de UI-thread aanroepen. */
final class Supa {
    private Supa() {}

    /** De koppelcode (x-app-key). Wordt bij het starten uit de opslag geladen. */
    static volatile String appKey = "";

    static boolean isLinked() {
        return appKey != null && !appKey.isEmpty();
    }

    /** Controleert een koppelcode bij Supabase. */
    static boolean checkKey(String key) throws IOException {
        String r = call("POST", "rpc/check_app_key", "{}", key).trim();
        return r.equals("true");
    }

    static String call(String method, String path, String body) throws IOException {
        if (!isLinked()) throw new IOException("De app is nog niet gekoppeld (vul de koppelcode in)");
        return call(method, path, body, appKey);
    }

    private static String call(String method, String path, String body, String key) throws IOException {
        URL url = new URL(BuildConfig.SUPABASE_URL + "/rest/v1/" + path);
        HttpURLConnection h = (HttpURLConnection) url.openConnection();
        try {
            h.setConnectTimeout(15000);
            h.setReadTimeout(20000);
            h.setRequestMethod(method);
            h.setRequestProperty("apikey", BuildConfig.SUPABASE_KEY);
            h.setRequestProperty("x-app-key", key);
            h.setRequestProperty("Accept", "application/json");
            if (body != null) {
                h.setDoOutput(true);
                h.setRequestProperty("Content-Type", "application/json");
                h.setRequestProperty("Prefer", "return=representation");
                try (OutputStream os = h.getOutputStream()) {
                    os.write(body.getBytes(StandardCharsets.UTF_8));
                }
            }
            int code = h.getResponseCode();
            InputStream in = code >= 400 ? h.getErrorStream() : h.getInputStream();
            String resp = in == null ? "" : read(in);
            if (code >= 400) {
                String msg = resp;
                try {
                    msg = new JSONObject(resp).optString("message", resp);
                } catch (Exception ignored) {
                }
                throw new IOException(msg.isEmpty() ? "HTTP " + code : msg);
            }
            return resp;
        } finally {
            h.disconnect();
        }
    }

    private static String read(InputStream in) throws IOException {
        try (InputStream i = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = i.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString("UTF-8");
        }
    }

    private static JSONArray array(String s) throws IOException {
        try {
            return new JSONArray(s.isEmpty() ? "[]" : s);
        } catch (Exception e) {
            throw new IOException("Onverwacht antwoord van Supabase");
        }
    }

    // ---- wekkers ----

    static JSONArray alarms() throws IOException {
        return array(call("GET", "alarms?select=*&order=alarm_time", null));
    }

    static void insertAlarm(JSONObject o) throws IOException {
        try {
            o.put("created_by", "app");
        } catch (Exception ignored) {
        }
        call("POST", "alarms", o.toString());
    }

    static void updateAlarm(String id, JSONObject o) throws IOException {
        call("PATCH", "alarms?id=eq." + id, o.toString());
    }

    static void deleteAlarm(String id) throws IOException {
        call("DELETE", "alarms?id=eq." + id, null);
    }

    // ---- plekken ----

    static JSONArray places() throws IOException {
        return array(call("GET", "places?select=*&order=name", null));
    }

    static void insertPlace(JSONObject o) throws IOException {
        call("POST", "places", o.toString());
    }

    static void updatePlace(String id, JSONObject o) throws IOException {
        call("PATCH", "places?id=eq." + id, o.toString());
    }

    static void deletePlace(String id) throws IOException {
        call("DELETE", "places?id=eq." + id, null);
    }

    // ---- logboek ----

    static JSONArray log(int limit) throws IOException {
        return array(call("GET", "alarm_log?select=*&order=logged_at.desc&limit=" + limit, null));
    }

    static void addLog(String alarmId, String label, long scheduledFor, String outcome, String details) {
        try {
            JSONObject o = new JSONObject();
            o.put("alarm_id", alarmId == null ? JSONObject.NULL : alarmId);
            o.put("label", label == null ? JSONObject.NULL : label);
            o.put("scheduled_for", scheduledFor > 0 ? Instant.ofEpochMilli(scheduledFor).toString() : JSONObject.NULL);
            o.put("outcome", outcome);
            o.put("details", details == null ? JSONObject.NULL : details);
            call("POST", "alarm_log", o.toString());
        } catch (Exception ignored) {
            // Logboek is handig, maar niet belangrijk genoeg om iets te laten mislukken.
        }
    }
}
