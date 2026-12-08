package nl.slimmewekker;

import android.Manifest;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.location.Location;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.BatteryManager;
import android.provider.CalendarContract;

import org.json.JSONObject;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Locale;

/**
 * Controleert de voorwaarden van een wekker.
 * Als iets niet te bepalen is (bv. geen locatie), telt die voorwaarde als "klopt":
 * liever een keer onnodig wakker dan je wekker missen.
 */
final class ConditionChecker {
    private ConditionChecker() {}

    static final class Result {
        boolean pass;
        boolean any;
        String details;
        final java.util.List<Line> lines = new java.util.ArrayList<>();
    }

    /** Eén gecontroleerde voorwaarde, voor op het scherm. */
    static final class Line {
        String type;
        String text;
        String why;
        boolean ok;
        boolean unknown;
    }

    private static final class Check {
        final Boolean value;
        final String why;

        Check(Boolean value, String why) {
            this.value = value;
            this.why = why;
        }
    }

    static final class WifiState {
        boolean connected;
        String ssid;
    }

    /** Feiten worden pas opgehaald als een voorwaarde ze nodig heeft, en maar een keer. */
    private static final class Facts {
        final Context c;
        private Location loc;
        private boolean locTried;
        private WifiState wifi;

        Facts(Context c) {
            this.c = c;
        }

        Location location() {
            if (!locTried) {
                locTried = true;
                loc = Locator.get(c, 20_000);
            }
            return loc;
        }

        WifiState wifi() {
            if (wifi == null) wifi = wifiState(c);
            return wifi;
        }

        private Weather.Now weather;
        private String weatherError;

        /** Weer op je huidige locatie, of anders bij je eerste plek. */
        Weather.Now weather() {
            if (weather != null || weatherError != null) return weather;
            double lat, lng;
            Location l = location();
            if (l != null) {
                lat = l.getLatitude();
                lng = l.getLongitude();
            } else {
                java.util.List<Place> ps = Store.places(c);
                if (ps.isEmpty()) {
                    weatherError = "locatie onbekend";
                    return null;
                }
                lat = ps.get(0).lat;
                lng = ps.get(0).lng;
            }
            try {
                weather = Weather.fetch(lat, lng);
            } catch (Exception e) {
                weatherError = "weer niet op te halen (" + e.getMessage() + ")";
            }
            return weather;
        }
    }

    static Result evaluate(Context c, Alarm a) {
        Result r = new Result();
        if (a.conditions.length() == 0) {
            r.pass = true;
            r.details = "Geen voorwaarden: gaat altijd af";
            return r;
        }
        boolean any = "any".equals(a.match);
        r.any = any;
        boolean result = !any;
        Facts f = new Facts(c);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.conditions.length(); i++) {
            JSONObject cond = a.conditions.optJSONObject(i);
            if (cond == null) continue;
            Check ch;
            try {
                ch = check(f, cond);
            } catch (Exception e) {
                ch = new Check(null, "fout: " + e.getMessage());
            }
            boolean neg = cond.optBoolean("not", false);
            boolean ok = ch.value == null || (ch.value != neg);
            Line line = new Line();
            line.type = cond.optString("type");
            line.text = U.cond(cond);
            line.why = ch.why;
            line.ok = ok;
            line.unknown = ch.value == null;
            r.lines.add(line);
            if (any) result |= ok;
            else result &= ok;
            sb.append(ok ? "✓ " : "✗ ").append(U.cond(cond)).append(": ").append(ch.why);
            if (ch.value == null) sb.append(" (telt voor de zekerheid als goed)");
            sb.append('\n');
        }
        r.pass = result;
        r.details = (any ? "Minstens één moet kloppen:\n" : "Alles moet kloppen:\n") + sb.toString().trim();
        return r;
    }

    private static Check check(Facts f, JSONObject c) {
        String type = c.optString("type");
        switch (type) {
            case "place":
                return place(f, U.str(c, "place"));
            case "wifi": {
                String want = U.str(c, "ssid");
                want = want == null ? "" : want.trim();
                WifiState w = f.wifi();
                if (!w.connected) return new Check(false, "niet met wifi verbonden");
                if (w.ssid == null)
                    return new Check(null, "wel wifi, maar de naam is onbekend (locatietoestemming of locatie uit?)");
                return new Check(w.ssid.equalsIgnoreCase(want), "verbonden met " + w.ssid);
            }
            case "charging": {
                Intent b = f.c.getApplicationContext()
                        .registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                if (b == null) return new Check(null, "batterijstatus onbekend");
                boolean plugged = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
                int lvl = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int scale = Math.max(1, b.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
                String pct = lvl >= 0 ? " (" + (lvl * 100 / scale) + "%)" : "";
                return new Check(plugged, (plugged ? "aan de oplader" : "niet aan de oplader") + pct);
            }
            case "calendar": {
                String k = U.str(c, "keyword");
                return calendar(f.c, k == null ? "" : k.trim());
            }
            case "holiday": {
                String name = Holidays.name(LocalDate.now());
                return new Check(name != null, name != null ? "vandaag is het " + name : "vandaag is geen feestdag");
            }
            case "week": {
                int w = LocalDate.now().get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR);
                boolean even = w % 2 == 0;
                boolean wantEven = !"odd".equals(U.str(c, "parity"));
                return new Check(even == wantEven, "het is week " + w + (even ? " (even)" : " (oneven)"));
            }
            case "period": {
                LocalDate from, to;
                try {
                    from = LocalDate.parse(U.str(c, "from"));
                    to = LocalDate.parse(U.str(c, "to"));
                } catch (Exception e) {
                    return new Check(null, "periode niet goed ingevuld");
                }
                LocalDate t = LocalDate.now();
                boolean in = !t.isBefore(from) && !t.isAfter(to);
                return new Check(in, in ? "vandaag valt in deze periode" : "vandaag valt buiten deze periode");
            }
            case "weather": {
                Weather.Now w = f.weather();
                if (w == null) return new Check(null, f.weatherError);
                String temp = String.format(Locale.ROOT, "%.0f", w.temperature).replace("-0", "0") + " °C";
                if ("frost".equals(U.str(c, "kind")))
                    return new Check(w.frost(), (w.frost() ? "het vriest, " : "geen vorst, ") + temp);
                return new Check(w.rain(), (w.rain() ? "regen" : "droog") + " (kans " + w.maxChanceNext3h + "%, " + temp + ")");
            }
            default:
                return new Check(null, "onbekend type \"" + type + "\"");
        }
    }

    private static Check place(Facts f, String name) {
        Place p = Store.place(f.c, name);
        if (p == null) return new Check(null, "plek \"" + name + "\" bestaat niet in de app");
        if (p.wifi != null) {
            WifiState w = f.wifi();
            if (w.ssid != null && w.ssid.equalsIgnoreCase(p.wifi))
                return new Check(true, "verbonden met wifi " + w.ssid);
        }
        Location l = f.location();
        if (l == null) return new Check(null, "locatie niet te bepalen");
        float[] d = new float[1];
        Location.distanceBetween(l.getLatitude(), l.getLongitude(), p.lat, p.lng, d);
        boolean inside = d[0] <= p.radius;
        return new Check(inside, U.distance(d[0]) + " van " + p.name + " (straal " + p.radius
                + " m, nauwkeurigheid ±" + Math.round(l.getAccuracy()) + " m)");
    }

    private static Check calendar(Context c, String keyword) {
        if (c.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED)
            return new Check(null, "geen toestemming voor de agenda");
        LocalDate today = LocalDate.now();
        ZoneId z = ZoneId.systemDefault();
        long start = today.atStartOfDay(z).toInstant().toEpochMilli();
        long end = today.plusDays(1).atStartOfDay(z).toInstant().toEpochMilli();
        Uri.Builder b = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(b, start - 86_400_000L);
        ContentUris.appendId(b, end + 86_400_000L);
        String[] proj = {
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY
        };
        int count = 0;
        String first = null;
        String kw = keyword.toLowerCase(Locale.ROOT);
        try (Cursor cur = c.getContentResolver().query(b.build(), proj,
                CalendarContract.Instances.VISIBLE + "=1", null, CalendarContract.Instances.BEGIN)) {
            while (cur != null && cur.moveToNext()) {
                String title = cur.getString(0);
                long begin = cur.getLong(1), stop = cur.getLong(2);
                boolean allDay = cur.getInt(3) == 1;
                boolean onToday;
                if (allDay) {
                    LocalDate s = Instant.ofEpochMilli(begin).atZone(ZoneOffset.UTC).toLocalDate();
                    LocalDate e = Instant.ofEpochMilli(stop).atZone(ZoneOffset.UTC).toLocalDate();
                    onToday = !today.isBefore(s) && today.isBefore(e.equals(s) ? s.plusDays(1) : e);
                } else {
                    onToday = begin < end && stop > start;
                }
                if (!onToday) continue;
                if (!kw.isEmpty() && (title == null || !title.toLowerCase(Locale.ROOT).contains(kw))) continue;
                count++;
                if (first == null) first = title;
            }
        } catch (Exception e) {
            return new Check(null, "agenda niet leesbaar");
        }
        if (count == 0)
            return new Check(false, "geen afspraak vandaag" + (keyword.isEmpty() ? "" : " met \"" + keyword + "\""));
        return new Check(true, count + (count == 1 ? " afspraak" : " afspraken") + " vandaag (o.a. \"" + first + "\")");
    }

    @SuppressWarnings("deprecation")
    static WifiState wifiState(Context c) {
        WifiState w = new WifiState();
        try {
            ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
            Network n = cm == null ? null : cm.getActiveNetwork();
            NetworkCapabilities nc = n == null ? null : cm.getNetworkCapabilities(n);
            w.connected = nc != null && nc.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
            WifiManager wm = c.getApplicationContext().getSystemService(WifiManager.class);
            WifiInfo info = wm == null ? null : wm.getConnectionInfo();
            String s = info == null ? null : info.getSSID();
            if (s != null) {
                s = s.replace("\"", "").trim();
                if (s.isEmpty() || s.equalsIgnoreCase("<unknown ssid>") || s.equals("0x")) s = null;
            }
            w.ssid = s;
            if (s != null) w.connected = true;
        } catch (Exception ignored) {
        }
        return w;
    }
}
