package nl.slimmewekker;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.Settings;

import org.json.JSONObject;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Controleert de voorwaarden op het moment van de wekker en laat hem daarna afgaan
 * (of slaat hem over, met een melding waarom).
 */
public class AlarmService extends Service {
    static final String ACTION_EVALUATE = "nl.slimmewekker.EVALUATE";
    static final String ACTION_STOP = "nl.slimmewekker.STOP";
    static final String ACTION_SNOOZE = "nl.slimmewekker.SNOOZE";
    static final int NOTIF_ID = 42;

    private static PowerManager.WakeLock wakeLock;

    static volatile String ringingId;
    static volatile String ringingLabel;
    static volatile String ringingDetails;
    static volatile int ringingSnooze = 5;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService work = Executors.newSingleThreadExecutor();
    private final ExecutorService net = Executors.newSingleThreadExecutor();
    private MediaPlayer player;
    private Vibrator vibrator;
    private int pending = 0;
    private long ringingScheduledFor;
    private final Runnable autoStop = () -> stopRinging("dismissed",
            "Automatisch gestopt na " + Store.autoStopMin(this) + " minuten");
    /** Laat het geluid in 30 seconden langzaam harder worden. */
    private float fadeVolume = 1f;
    private final Runnable fade = new Runnable() {
        @Override
        public void run() {
            if (player == null) return;
            fadeVolume = Math.min(1f, fadeVolume + 0.05f);
            try {
                player.setVolume(fadeVolume, fadeVolume);
            } catch (Exception ignored) {
            }
            if (fadeVolume < 1f) main.postDelayed(this, 1500);
        }
    };

    static synchronized void acquireWake(Context c) {
        if (wakeLock == null) {
            PowerManager pm = c.getApplicationContext().getSystemService(PowerManager.class);
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "slimmewekker:alarm");
            wakeLock.setReferenceCounted(false);
        }
        wakeLock.acquire(15 * 60 * 1000L);
    }

    static synchronized void releaseWake() {
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
    }

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if (ACTION_EVALUATE.equals(action)) {
            goForeground(ringingId != null ? ringingNotification() : checkingNotification());
            evaluate(intent.getStringExtra("id"), intent.getBooleanExtra("snooze", false),
                    intent.getLongExtra("when", System.currentTimeMillis()));
        } else if (ACTION_STOP.equals(action)) {
            stopRinging("dismissed", null);
        } else if (ACTION_SNOOZE.equals(action)) {
            snooze();
        } else {
            maybeStop();
        }
        return START_NOT_STICKY;
    }

    private void evaluate(String id, boolean snooze, long when) {
        pending++;
        work.execute(() -> {
            Alarm a = id == null ? null : Store.alarm(this, id);
            boolean ring = false;
            String details = null;
            if (a != null) {
                if (snooze) {
                    ring = true;
                    details = "Snooze voorbij";
                } else {
                    ConditionChecker.Result r = ConditionChecker.evaluate(this, a);
                    ring = r.pass;
                    details = r.details;
                    if (a.isOneOff()) {
                        // Eenmalig: daarna uitzetten, hier en in Supabase.
                        Store.markFired(this, a);
                        Store.setEnabledLocal(this, a.id, false);
                        final String aid = a.id;
                        net.execute(() -> {
                            try {
                                Supa.updateAlarm(aid, U.json("enabled", false));
                            } catch (Exception ignored) {
                            }
                        });
                    }
                }
            }
            Scheduler.rescheduleAll(this);
            final Alarm fa = a;
            final boolean fRing = ring;
            final String fDetails = details;
            main.post(() -> {
                pending--;
                if (fa != null) {
                    if (fRing) {
                        startRinging(fa, fDetails, when);
                    } else {
                        notifySkipped(fa, fDetails, when);
                        log(fa.id, fa.label, when, "skipped", fDetails);
                    }
                }
                maybeStop();
            });
        });
    }

    private void startRinging(Alarm a, String details, long when) {
        if (ringingId != null) stopSound();
        ringingId = a.id;
        ringingLabel = a.label;
        ringingDetails = details;
        ringingSnooze = a.snoozeMinutes;
        ringingScheduledFor = when;
        goForeground(ringingNotification());
        startSound();
        main.removeCallbacks(autoStop);
        main.postDelayed(autoStop, Store.autoStopMin(this) * 60_000L);
        log(a.id, a.label, when, "rang", details);
        try {
            startActivity(new Intent(this, RingActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Exception ignored) {
            // Mag niet altijd vanaf de achtergrond; dan zorgt de melding op volledig scherm ervoor.
        }
    }

    private void startSound() {
        AudioAttributes attrs = new AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build();
        // Staat het wekkervolume op 0, dan zetten we het op 60%: een stille wekker heeft geen zin.
        AudioManager audio = getSystemService(AudioManager.class);
        if (audio != null && audio.getStreamVolume(AudioManager.STREAM_ALARM) == 0) {
            int max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM);
            audio.setStreamVolume(AudioManager.STREAM_ALARM, Math.max(1, max * 6 / 10), 0);
        }
        String chosen = Store.sound(this);
        Uri[] candidates = {
                chosen == null ? null : Uri.parse(chosen),
                RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM),
                Settings.System.DEFAULT_ALARM_ALERT_URI,
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        };
        for (Uri uri : candidates) {
            if (uri == null) continue;
            MediaPlayer mp = new MediaPlayer();
            try {
                mp.setAudioAttributes(attrs);
                mp.setDataSource(this, uri);
                mp.setLooping(true);
                mp.prepare();
                if (Store.fadeIn(this)) {
                    fadeVolume = 0.05f;
                    mp.setVolume(fadeVolume, fadeVolume);
                    main.postDelayed(fade, 1500);
                }
                mp.start();
                player = mp;
                break;
            } catch (Exception e) {
                mp.release();
            }
        }
        // Lukt geluid niet, dan in elk geval trillen.
        vibrator = Store.vibrate(this) || player == null ? getSystemService(Vibrator.class) : null;
        if (vibrator != null && vibrator.hasVibrator()) {
            vibrator.vibrate(VibrationEffect.createWaveform(new long[]{0, 800, 600}, 0), attrs);
        }
    }

    private void stopSound() {
        main.removeCallbacks(fade);
        if (player != null) {
            try {
                player.stop();
            } catch (Exception ignored) {
            }
            player.release();
            player = null;
        }
        if (vibrator != null) vibrator.cancel();
    }

    private void stopRinging(String outcome, String details) {
        if (ringingId != null) log(ringingId, ringingLabel, ringingScheduledFor, outcome, details);
        stopSound();
        main.removeCallbacks(autoStop);
        ringingId = null; // RingActivity ziet dit en sluit zichzelf
        maybeStop();
    }

    private void snooze() {
        if (ringingId == null) {
            maybeStop();
            return;
        }
        int m = ringingSnooze;
        Scheduler.snooze(this, ringingId, m);
        stopRinging("snoozed", "Snooze " + m + " minuten");
    }

    private void maybeStop() {
        if (ringingId == null && pending == 0) {
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            // Pas loslaten als de logregels verstuurd zijn.
            net.execute(AlarmService::releaseWake);
        }
    }

    private void log(String id, String label, long when, String outcome, String details) {
        net.execute(() -> Supa.addLog(id, label, when, outcome, details));
    }

    private void goForeground(Notification n) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    private Notification checkingNotification() {
        return new Notification.Builder(this, App.CH_CHECK)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Wekker: voorwaarden controleren…")
                .setOngoing(true)
                .build();
    }

    private Notification ringingNotification() {
        PendingIntent full = PendingIntent.getActivity(this, 1,
                new Intent(this, RingActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 2,
                new Intent(this, AlarmService.class).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent snooze = PendingIntent.getService(this, 3,
                new Intent(this, AlarmService.class).setAction(ACTION_SNOOZE), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder nb = new Notification.Builder(this, App.CH_ALARM);
        // Met de rekensom aan kan stoppen alleen via het wekkerscherm.
        if (!Store.mathStop(this)) nb.addAction(new Notification.Action.Builder((Icon) null, "Stop", stop).build());
        return nb
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle(ringingLabel == null ? "Wekker" : ringingLabel)
                .setContentText(Store.mathStop(this) ? "Tik om te stoppen of te snoozen" : "Tik om de wekker te openen")
                .setCategory(Notification.CATEGORY_ALARM)
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setFullScreenIntent(full, true)
                .setContentIntent(full)
                .addAction(new Notification.Action.Builder((Icon) null, "Snooze " + ringingSnooze + " min", snooze).build())
                .build();
    }

    private void notifySkipped(Alarm a, String details, long when) {
        PendingIntent open = PendingIntent.getActivity(this, 4, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        String first = details == null ? "" : details;
        Notification n = new Notification.Builder(this, App.CH_INFO)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Overgeslagen: " + a.label + " (" + U.time(when) + ")")
                .setContentText(first)
                .setStyle(new Notification.BigTextStyle().bigText(first))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build();
        getSystemService(NotificationManager.class).notify(a.id.hashCode(), n);
    }

    @Override
    public void onDestroy() {
        stopSound();
        main.removeCallbacks(autoStop);
        work.shutdown();
        net.shutdown();
        super.onDestroy();
    }
}
