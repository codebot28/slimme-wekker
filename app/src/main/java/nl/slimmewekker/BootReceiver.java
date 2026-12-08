package nl.slimmewekker;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Na herstarten of een tijdwijziging: alle wekkers opnieuw inplannen. */
public class BootReceiver extends BroadcastReceiver {
    private static final java.util.Set<String> ACTIONS = new java.util.HashSet<>(java.util.Arrays.asList(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"));

    @Override
    public void onReceive(Context c, Intent i) {
        if (i == null || !ACTIONS.contains(i.getAction())) return;
        final PendingResult pr = goAsync();
        final Context app = c.getApplicationContext();
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction()) && !BuildConfig.DEBUG) {
            UpdateReceiver.notify(app, "Slimme Wekker is bijgewerkt",
                    "Nu op versie " + BuildConfig.VERSION_NAME + ". Je wekkers staan weer klaar.");
        }
        new Thread(() -> {
            try {
                Scheduler.rescheduleAll(app);
                SyncJob.schedule(app);
            } finally {
                pr.finish();
            }
        }).start();
    }
}
