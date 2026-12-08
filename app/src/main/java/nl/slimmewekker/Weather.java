package nl.slimmewekker;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/**
 * Weer via Open-Meteo (gratis, geen account). Er gaat alleen een afgeronde locatie
 * (op ongeveer 1 km) naar de weerdienst.
 */
final class Weather {
    private Weather() {}

    static final class Now {
        double temperature;
        /** Neerslag nu, in mm. */
        double precipitation;
        /** Meeste neerslag in de komende 3 uur, in mm per uur. */
        double maxPrecipNext3h;
        /** Hoogste regenkans in de komende 3 uur, in procent. */
        int maxChanceNext3h;

        boolean rain() {
            return precipitation >= 0.1 || maxPrecipNext3h >= 0.3 || maxChanceNext3h >= 60;
        }

        boolean frost() {
            return temperature <= 0.5;
        }
    }

    static Now fetch(double lat, double lng) throws IOException {
        String url = String.format(Locale.ROOT,
                "https://api.open-meteo.com/v1/forecast?latitude=%.2f&longitude=%.2f"
                        + "&current=temperature_2m,precipitation"
                        + "&hourly=precipitation,precipitation_probability&forecast_hours=3&timezone=auto",
                lat, lng);
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(8_000);
        h.setReadTimeout(10_000);
        h.setRequestProperty("User-Agent", "SlimmeWekker-app");
        try {
            if (h.getResponseCode() >= 400) throw new IOException("weerdienst gaf " + h.getResponseCode());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = h.getInputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            JSONObject o = new JSONObject(out.toString("UTF-8"));
            JSONObject cur = o.getJSONObject("current");
            Now w = new Now();
            w.temperature = cur.getDouble("temperature_2m");
            w.precipitation = cur.optDouble("precipitation", 0);
            JSONObject hourly = o.optJSONObject("hourly");
            if (hourly != null) {
                JSONArray p = hourly.optJSONArray("precipitation");
                JSONArray c = hourly.optJSONArray("precipitation_probability");
                for (int i = 0; p != null && i < p.length(); i++) w.maxPrecipNext3h = Math.max(w.maxPrecipNext3h, p.optDouble(i, 0));
                for (int i = 0; c != null && i < c.length(); i++) w.maxChanceNext3h = Math.max(w.maxChanceNext3h, c.optInt(i, 0));
            }
            return w;
        } catch (org.json.JSONException e) {
            throw new IOException("onverwacht antwoord van de weerdienst");
        } finally {
            h.disconnect();
        }
    }
}
