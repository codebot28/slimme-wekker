package nl.slimmewekker;

import org.json.JSONObject;

/** Een plek uit Supabase (tabel places). */
final class Place {
    String id;
    String name;
    double lat, lng;
    int radius = 150;
    String wifi;

    static Place fromJson(JSONObject o) {
        Place p = new Place();
        p.id = U.str(o, "id");
        p.name = U.str(o, "name");
        p.lat = o.optDouble("lat");
        p.lng = o.optDouble("lng");
        p.radius = o.optInt("radius_m", 150);
        String w = U.str(o, "wifi_ssid");
        p.wifi = w == null || w.trim().isEmpty() ? null : w.trim();
        return p;
    }
}
