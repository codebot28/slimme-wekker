package nl.slimmewekker;

import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;

/** Ontvangt de uitkomst van een installatie die Updater heeft gestart. */
public class UpdateReceiver extends BroadcastReceiver {
    static final String ACTION = "nl.slimmewekker.INSTALL_RESULT";

    @Override
    public void onReceive(Context c, Intent i) {
        if (i == null || !ACTION.equals(i.getAction())) return;
        int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            // Eerste update (of Android < 12): Android vraagt om een bevestiging.
            Intent confirm = Build.VERSION.SDK_INT >= 33
                    ? i.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class)
                    : legacyExtra(i);
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                // Vanaf de achtergrond houdt Android een scherm zonder foutmelding tegen; dan een melding.
                boolean opened = false;
                if (inForeground()) {
                    try {
                        c.startActivity(confirm);
                        opened = true;
                    } catch (Exception ignored) {
                        // Dan via de melding hieronder.
                    }
                }
                if (!opened) notify(c, "Update klaar", "Open de app om de update te installeren.");
            }
        } else if (status != PackageInstaller.STATUS_SUCCESS
                // Geannuleerd of opgeruimd omdat er geen tik kwam: geen fout, de volgende controle probeert opnieuw.
                && status != PackageInstaller.STATUS_FAILURE_ABORTED) {
            String msg = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            notify(c, "Update mislukt", msg == null ? "Onbekende fout (" + status + ")" : msg);
        }
    }

    private static boolean inForeground() {
        ActivityManager.RunningAppProcessInfo state = new ActivityManager.RunningAppProcessInfo();
        ActivityManager.getMyMemoryState(state);
        return state.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND;
    }

    @SuppressWarnings("deprecation")
    private static Intent legacyExtra(Intent i) {
        return i.getParcelableExtra(Intent.EXTRA_INTENT);
    }

    static void notify(Context c, String title, String text) {
        Notification n = new Notification.Builder(c, App.CH_INFO)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .build();
        c.getSystemService(NotificationManager.class).notify(7001, n);
    }
}
