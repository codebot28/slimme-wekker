package nl.slimmewekker;

import android.app.Application;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;

import com.google.android.material.color.DynamicColors;

import java.util.Arrays;

public class App extends Application {
    static final String CH_ALARM = "alarm";
    static final String CH_INFO = "info";
    static final String CH_CHECK = "check";

    @Override
    public void onCreate() {
        super.onCreate();
        DynamicColors.applyToActivitiesIfAvailable(this);
        registerActivityLifecycleCallbacks(new OpenScreens());
        Supa.appKey = Store.appKey(this);
        NotificationManager nm = getSystemService(NotificationManager.class);

        NotificationChannel alarm = new NotificationChannel(CH_ALARM, "Wekker gaat af",
                NotificationManager.IMPORTANCE_HIGH);
        alarm.setSound(null, null); // geluid speelt de app zelf af
        alarm.enableVibration(false);
        alarm.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);

        NotificationChannel info = new NotificationChannel(CH_INFO, "Overgeslagen wekkers",
                NotificationManager.IMPORTANCE_LOW);
        info.setDescription("Melding als een wekker niet afging omdat een voorwaarde niet klopte");

        NotificationChannel check = new NotificationChannel(CH_CHECK, "Voorwaarden controleren",
                NotificationManager.IMPORTANCE_LOW);

        nm.createNotificationChannels(Arrays.asList(alarm, info, check));
        SyncJob.schedule(this);
    }
}
