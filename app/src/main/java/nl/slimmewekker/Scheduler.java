package nl.slimmewekker;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.ZonedDateTime;
import java.util.Iterator;

/** Zet wekkers klaar in Android's AlarmManager. */
final class Scheduler {
    static final String ACTION_FIRE = "nl.slimmewekker.FIRE";

    private Scheduler() {}

    static PendingIntent fireIntent(Context c, String id, boolean snooze, long when) {
        Intent i = new Intent(c, AlarmReceiver.class)
                .setAction(ACTION_FIRE)
                .setData(Uri.parse("slimmewekker://" + (snooze ? "snooze/" : "alarm/") + id))
                .putExtra("id", id)
                .putExtra("snooze", snooze)
                .putExtra("when", when);
        return PendingIntent.getBroadcast(c, 0, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static synchronized void rescheduleAll(Context c) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        JSONObject old = Store.scheduled(c);
        for (Iterator<String> it = old.keys(); it.hasNext(); ) {
            am.cancel(fireIntent(c, it.next(), false, 0));
        }
        JSONObject now = new JSONObject();
        ZonedDateTime n = ZonedDateTime.now();
        for (Alarm a : Store.alarms(c)) {
            if (a.isOneOff() && Store.wasFired(c, a)) continue;
            ZonedDateTime t = a.next(n);
            if (t == null) continue;
            long ms = t.toInstant().toEpochMilli();
            set(c, am, a.id, false, ms);
            try {
                now.put(a.id, ms);
            } catch (JSONException ignored) {
            }
        }
        Store.setScheduled(c, now);
    }

    static void snooze(Context c, String id, int minutes) {
        AlarmManager am = c.getSystemService(AlarmManager.class);
        set(c, am, id, true, System.currentTimeMillis() + minutes * 60_000L);
    }

    private static void set(Context c, AlarmManager am, String id, boolean snooze, long ms) {
        PendingIntent fire = fireIntent(c, id, snooze, ms);
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ms, fire);
            return;
        }
        PendingIntent show = PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        am.setAlarmClock(new AlarmManager.AlarmClockInfo(ms, show), fire);
    }
}
