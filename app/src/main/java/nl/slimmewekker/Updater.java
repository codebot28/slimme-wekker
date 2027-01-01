package nl.slimmewekker;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.ConnectivityManager;
import android.os.Build;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Kijkt op GitHub Releases of er een nieuwere versie is en installeert die.
 * De eerste update vraagt Android om een tik op "Bijwerken"; daarna (Android 12+) gaat het vanzelf.
 */
final class Updater {
    private Updater() {}

    interface Listener {
        void status(String text);
    }

    static final class Release {
        int code;
        String name;
        String apkUrl;
    }

    private static final AtomicBoolean running = new AtomicBoolean(false);
    private static final long MIN_INTERVAL_MS = 2 * 60_000L;

    /**
     * Elke zes uur, zonder dat je de app opent. Alleen op wifi, als de app dicht is en er het
     * komende half uur geen wekker afgaat: een update stopt de app even.
     */
    static void background(Context c) {
        long ago = System.currentTimeMillis() - Store.lastUpdateCheck(c);
        if (ago >= 0 && ago < 6 * 3_600_000L) return;
        if (OpenScreens.count > 0 || AlarmService.ringingId != null) return;
        if (c.getSystemService(ConnectivityManager.class).isActiveNetworkMetered()) return;
        // Telt ook een gesnoozede wekker mee, en wekkers van andere apps; dat kan geen kwaad.
        AlarmManager.AlarmClockInfo next = c.getSystemService(AlarmManager.class).getNextAlarmClock();
        if (next != null && next.getTriggerTime() - System.currentTimeMillis() < 30 * 60_000L) return;
        check(c, true, s -> Log.i("Updater", s));
    }

    /** Blokkerend: roep aan vanaf een achtergrondthread. */
    static void check(Context c, boolean force, Listener l) {
        String current = "Versie " + BuildConfig.VERSION_NAME;
        if (BuildConfig.DEBUG) {
            l.status(current + " · testversie, werkt zichzelf niet bij");
            return;
        }
        if (!force && System.currentTimeMillis() - Store.lastUpdateCheck(c) < MIN_INTERVAL_MS) {
            l.status(current);
            return;
        }
        if (!running.compareAndSet(false, true)) return;
        try {
            l.status(current + " · zoeken naar updates…");
            Release r = latest();
            Store.setLastUpdateCheck(c, System.currentTimeMillis());
            if (r == null || r.code <= BuildConfig.VERSION_CODE) {
                l.status(current + " · je hebt de nieuwste versie");
                return;
            }
            if (AlarmService.ringingId != null) {
                l.status(current + " · update wacht tot de wekker klaar is");
                return;
            }
            if (!c.getPackageManager().canRequestPackageInstalls()) {
                l.status(current + " · update naar " + r.name + " staat klaar: zet eerst \"Updates zelf installeren\" aan");
                return;
            }
            l.status(current + " · " + r.name + " downloaden…");
            File apk = download(c, r.apkUrl);
            l.status(current + " · " + r.name + " installeren…");
            install(c, apk);
        } catch (Exception e) {
            l.status(current + " · update-check mislukt: " + e.getMessage());
        } finally {
            running.set(false);
        }
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15_000);
        h.setReadTimeout(30_000);
        h.setInstanceFollowRedirects(true);
        h.setRequestProperty("User-Agent", "SlimmeWekker-app");
        return h;
    }

    static Release latest() throws IOException {
        HttpURLConnection h = open("https://api.github.com/repos/" + BuildConfig.UPDATE_REPO + "/releases/latest");
        h.setRequestProperty("Accept", "application/vnd.github+json");
        try {
            int code = h.getResponseCode();
            if (code == 404) return null; // nog geen releases
            if (code >= 400) throw new IOException("GitHub gaf " + code);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = h.getInputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            JSONObject o = new JSONObject(out.toString("UTF-8"));
            Release r = new Release();
            String digits = o.optString("tag_name", "").replaceAll("[^0-9]", "");
            if (digits.isEmpty()) return null;
            r.code = Integer.parseInt(digits);
            String name = U.str(o, "name");
            r.name = name == null || name.isEmpty() ? o.optString("tag_name") : name;
            JSONArray assets = o.optJSONArray("assets");
            if (assets != null) for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.getJSONObject(i);
                if (a.optString("name").endsWith(".apk")) {
                    r.apkUrl = a.optString("browser_download_url");
                    break;
                }
            }
            return r.apkUrl == null ? null : r;
        } catch (org.json.JSONException e) {
            throw new IOException("Onverwacht antwoord van GitHub");
        } finally {
            h.disconnect();
        }
    }

    private static File download(Context c, String url) throws IOException {
        File f = new File(c.getCacheDir(), "update.apk");
        HttpURLConnection h = open(url);
        try {
            if (h.getResponseCode() >= 400) throw new IOException("Downloaden mislukt (" + h.getResponseCode() + ")");
            try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(f)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
        } finally {
            h.disconnect();
        }
        if (f.length() < 100_000) throw new IOException("Gedownload bestand is te klein");
        return f;
    }

    /** Android controleert zelf dat de update met dezelfde sleutel is ondertekend. */
    private static void install(Context c, File apk) throws IOException {
        PackageInstaller installer = c.getPackageManager().getPackageInstaller();
        // Eerdere pogingen die nog op een tik wachten opruimen, anders stapelen ze zich op.
        for (PackageInstaller.SessionInfo oud : installer.getMySessions()) {
            try {
                installer.abandonSession(oud.getSessionId());
            } catch (SecurityException ignored) {
                // Al opgeruimd.
            }
        }
        PackageInstaller.SessionParams p =
                new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(c.getPackageName());
        if (Build.VERSION.SDK_INT >= 31) {
            p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        }
        int id = installer.createSession(p);
        try (PackageInstaller.Session s = installer.openSession(id)) {
            try (OutputStream out = s.openWrite("update.apk", 0, apk.length());
                 InputStream in = new FileInputStream(apk)) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                s.fsync(out);
            }
            Intent cb = new Intent(c, UpdateReceiver.class).setAction(UpdateReceiver.ACTION);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT
                    | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent pi = PendingIntent.getBroadcast(c, id, cb, flags);
            s.commit(pi.getIntentSender());
        }
    }
}
