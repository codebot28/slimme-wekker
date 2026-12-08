package nl.slimmewekker;

import android.Manifest;
import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Looper;
import android.view.View;

import androidx.test.core.app.ApplicationProvider;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowDialog;

import java.io.File;
import java.io.FileOutputStream;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.robolectric.Shadows.shadowOf;

/** Maakt schermafdrukken van de schermen, om het ontwerp te controleren. Geen netwerk. */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w400dp-h860dp-xxhdpi")
public class ScreenshotTest {
    private static final File OUT = new File("build/screens");

    @Before
    public void setUp() throws Exception {
        OUT.mkdirs();
        Sync.offline = true;
        Supa.appKey = null;
        Application app = ApplicationProvider.getApplicationContext();
        app.getSharedPreferences("wekker", 0).edit().clear().commit();
    }

    private void seed(boolean perms) throws Exception {
        Application app = ApplicationProvider.getApplicationContext();
        Supa.appKey = "test";
        if (perms) {
            shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_BACKGROUND_LOCATION,
                    Manifest.permission.READ_CALENDAR, Manifest.permission.POST_NOTIFICATIONS);
        }
        JSONArray places = new JSONArray()
                .put(new JSONObject().put("id", "p1").put("name", "Thuis").put("lat", 52.09).put("lng", 5.12)
                        .put("radius_m", 150).put("wifi_ssid", "Ziggo-4821"))
                .put(new JSONObject().put("id", "p2").put("name", "Werk").put("lat", 52.37).put("lng", 4.89)
                        .put("radius_m", 300));
        Store.savePlaces(app, places);
        JSONArray alarms = new JSONArray()
                .put(new JSONObject().put("id", "a1").put("label", "Werk").put("alarm_time", "06:45")
                        .put("days", new JSONArray().put(1).put(2).put(3).put(4).put(5)).put("enabled", true)
                        .put("match", "all").put("snooze_minutes", 9).put("created_by", "app")
                        .put("conditions", new JSONArray()
                                .put(new JSONObject().put("type", "place").put("place", "Thuis"))
                                .put(new JSONObject().put("type", "calendar").put("keyword", "kantoor"))
                                .put(new JSONObject().put("type", "holiday").put("not", true))
                                .put(new JSONObject().put("type", "period").put("from", "2026-12-19")
                                        .put("to", "2027-01-03").put("not", true))))
                .put(new JSONObject().put("id", "a2").put("label", "Sporten").put("alarm_time", "08:30")
                        .put("days", new JSONArray().put(6)).put("enabled", true).put("match", "all")
                        .put("created_by", "claude")
                        .put("skip_date", LocalDate.now().plusDays(4).toString())
                        .put("conditions", new JSONArray()
                                .put(new JSONObject().put("type", "weather").put("kind", "rain").put("not", true))
                                .put(new JSONObject().put("type", "week").put("parity", "odd"))))
                .put(new JSONObject().put("id", "a3").put("label", "Vliegtuig").put("alarm_time", "04:10")
                        .put("days", new JSONArray()).put("alarm_date", "2026-12-19").put("enabled", false)
                        .put("match", "all").put("created_by", "claude").put("conditions", new JSONArray()));
        Store.saveAlarms(app, alarms);
        ZonedDateTime now = ZonedDateTime.now(ZoneId.systemDefault());
        JSONObject sched = new JSONObject()
                .put("a1", now.plusDays(1).with(LocalTime.of(6, 45)).toInstant().toEpochMilli())
                .put("a2", now.plusDays(11).with(LocalTime.of(8, 30)).toInstant().toEpochMilli());
        Store.setScheduled(app, sched);
        Store.setSync(app, System.currentTimeMillis() - 120_000, null);
    }

    private static void shoot(String name, View v) throws Exception {
        shadowOf(Looper.getMainLooper()).idle();
        int w = v.getWidth(), h = v.getHeight();
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        try (FileOutputStream out = new FileOutputStream(new File(OUT, name + ".png"))) {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
    }

    private static <T extends Activity> T start(Class<T> cls, Intent i) {
        T a = Robolectric.buildActivity(cls, i).setup().get();
        shadowOf(Looper.getMainLooper()).idle();
        return a;
    }

    private void all(String suffix) throws Exception {
        Application app = ApplicationProvider.getApplicationContext();

        MainActivity unlinked = start(MainActivity.class, new Intent(app, MainActivity.class));
        shoot("1_koppelen" + suffix, unlinked.getWindow().getDecorView());

        seed(true);
        MainActivity main = start(MainActivity.class, new Intent(app, MainActivity.class));
        shoot("2_hoofdscherm" + suffix, main.getWindow().getDecorView());
        main.findViewById(R.id.topBox).setVisibility(View.GONE);
        shoot("2b_lijst" + suffix, main.getWindow().getDecorView());

        SettingsActivity settings = start(SettingsActivity.class, new Intent(app, SettingsActivity.class));
        shoot("8_instellingen" + suffix, settings.getWindow().getDecorView());

        EditAlarmActivity edit = start(EditAlarmActivity.class,
                new Intent(app, EditAlarmActivity.class).putExtra("id", "a1"));
        shoot("3_bewerken" + suffix, edit.getWindow().getDecorView());
        edit.findViewById(R.id.addCond).performClick();
        shadowOf(Looper.getMainLooper()).idle();
        Dialog sheet = ShadowDialog.getLatestDialog();
        shoot("4_voorwaarde" + suffix, sheet.getWindow().getDecorView());

        PlacesActivity places = start(PlacesActivity.class, new Intent(app, PlacesActivity.class));
        shoot("5_plekken" + suffix, places.getWindow().getDecorView());

        LogActivity.testData = new JSONArray()
                .put(new JSONObject().put("label", "Werk").put("outcome", "rang")
                        .put("scheduled_for", ZonedDateTime.now().with(LocalTime.of(6, 45)).toOffsetDateTime().toString())
                        .put("details", "Alles moet kloppen:\n✓ Bij Thuis: verbonden met wifi Ziggo-4821"))
                .put(new JSONObject().put("label", "Werk").put("outcome", "skipped")
                        .put("scheduled_for", ZonedDateTime.now().minusDays(1).with(LocalTime.of(6, 45)).toOffsetDateTime().toString())
                        .put("details", "✗ Bij Thuis: 41,2 km van Thuis (straal 150 m)"))
                .put(new JSONObject().put("label", "Sporten").put("outcome", "snoozed")
                        .put("scheduled_for", ZonedDateTime.now().minusDays(3).with(LocalTime.of(8, 30)).toOffsetDateTime().toString()));
        LogActivity log = start(LogActivity.class, new Intent(app, LogActivity.class));
        shoot("6_logboek" + suffix, log.getWindow().getDecorView());
        LogActivity.testData = null;

        RingActivity.keepOpen = true;
        AlarmService.ringingLabel = "Werk";
        AlarmService.ringingDetails = "Alles moet kloppen:\n✓ Bij Thuis: verbonden met wifi Ziggo-4821\n✓ Afspraak vandaag met “kantoor”";
        AlarmService.ringingSnooze = 9;
        RingActivity ring = start(RingActivity.class, new Intent(app, RingActivity.class));
        shoot("7_wekker" + suffix, ring.getWindow().getDecorView());
    }

    @Test
    public void light() throws Exception {
        all("");
    }

    @Test
    @Config(qualifiers = "+night")
    public void dark() throws Exception {
        all("_donker");
    }
}
