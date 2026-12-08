package nl.slimmewekker;

import android.content.Context;

import org.json.JSONArray;

/** Haalt wekkers en plekken op uit Supabase en plant ze opnieuw in. */
final class Sync {
    private Sync() {}

    /** Alleen voor tests: geen netwerk gebruiken. */
    static volatile boolean offline = false;

    /** Blokkerend. Werkt ook zonder internet: dan blijven de lokale wekkers gewoon staan. */
    static synchronized void run(Context c) {
        if (offline || !Supa.isLinked()) {
            Scheduler.rescheduleAll(c);
            return;
        }
        try {
            JSONArray places = Supa.places();
            JSONArray alarms = Supa.alarms();
            Store.savePlaces(c, places);
            Store.saveAlarms(c, alarms);
            Store.setSync(c, System.currentTimeMillis(), null);
        } catch (Exception e) {
            Store.setSync(c, Store.lastSync(c), "Sync mislukt: " + e.getMessage());
        }
        Scheduler.rescheduleAll(c);
    }
}
