package com.sqube.reachalarm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.UiAutomation;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.location.LocationManager;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.tasks.Tasks;

import org.junit.After;
import org.junit.Before;
import org.junit.FixMethodOrder;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.MethodSorters;

import java.io.FileInputStream;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Real journeys on a real Android system, with pretended positions around Cubbon Park, Bengaluru. */
@RunWith(AndroidJUnit4.class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
public class JourneyTest {
    private static final double LAT = 12.9763, LNG = 77.5929, DEG = 111195;

    /** The test build has its own name, so the real app and its alarms are left alone. */
    private static final String APP = BuildConfig.APPLICATION_ID;

    private Context c;
    private UiDevice device;
    private FusedLocationProviderClient fused;

    @Before public void setUp() throws Exception {
        c = InstrumentationRegistry.getInstrumentation().getTargetContext();
        device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation());
        for (String p : new String[]{"ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "POST_NOTIFICATIONS"}) {
            shell("pm grant " + APP + " android.permission." + p);
        }
        shell("pm grant " + APP + " android.permission.ACCESS_BACKGROUND_LOCATION");
        shell("appops set " + APP + " android:mock_location allow");
        shell("dumpsys deviceidle whitelist +" + APP);
        shell("settings put secure location_mode 3");
        device.wakeUp();
        shell("wm dismiss-keyguard");
        fused = LocationServices.getFusedLocationProviderClient(c);
        Tasks.await(fused.setMockMode(true), 20, TimeUnit.SECONDS);
        main(() -> {
            for (Alarm a : Alarm.all(c)) Reminders.disarm(c, a);
            TripService.stop(c);
            Place.prefs(c).edit().clear().putString("v_lat", "" + LAT).putString("v_lng", "" + LNG)
                    .putFloat("v_zoom", 15).putBoolean("battery_asked", true).putInt("volume", 10).commit();
        });
    }

    @After public void tearDown() throws Exception {
        main(() -> TripService.stop(c));
        if (RingService.ringing != null) main(() -> c.stopService(new Intent(c, RingService.class)));
        Tasks.await(fused.setMockMode(false), 20, TimeUnit.SECONDS);
        device.pressHome();
    }

    // ---- Journeys --------------------------------------------------------------------------------

    @Test public void a_ringsByTimeWithTheScreenOff() throws Exception {
        at(4000);
        main(() -> TripService.start(c, trip(2, 0)));
        device.sleep();
        double left = travel(4000, 22, 170);
        assertNotNull("never rang", RingService.ringing);
        double seconds = left / 22;
        assertTrue("rang " + seconds + " s before", seconds > 100 && seconds < 190);
        assertRinging();
        assertNull("journey should be over", TripService.active);
        assertAlarmPage();
        shot("ringing");
        device.findObject(id("ring_stop")).click();
        waitFor("still ringing", () -> RingService.ringing == null && !alarmSound(), 5000);
    }

    @Test public void b_ringsByDistanceAndSnoozes() throws Exception {
        at(1500);
        main(() -> TripService.start(c, trip(0, 500)));
        double left = travel(1500, 25, 80);
        assertNotNull("never rang", RingService.ringing);
        assertEquals(500, left, 130);
        c.startService(new Intent(c, RingService.class).setAction(RingService.SNOOZE));
        waitFor("still ringing", () -> RingService.ringing == null, 5000);
        assertTrue("snooze isn't set", shell("dumpsys alarm").contains(Receiver.SNOOZED));
    }

    @Test public void c_ringsWhenTheSignalIsLost() throws Exception {
        at(9000);
        main(() -> TripService.start(c, trip(2, 0)));
        travel(9000, 25, 45);
        assertNull("too early", RingService.ringing);
        assertTrue("no safety alarm", shell("dumpsys alarm").contains(Receiver.BACKUP));
        TripService.lastFixAt = SystemClock.elapsedRealtime() - 100_000; // as if 100 s had passed in a tunnel
        c.sendBroadcast(new Intent(c, Receiver.class).setAction(Receiver.BACKUP));
        waitFor("never rang", () -> RingService.ringing != null, 10_000);
        assertRinging();
    }

    @Test public void d_safetyAlarmStaysQuietWhileTheSignalIsFine() throws Exception {
        at(9000);
        main(() -> TripService.start(c, trip(2, 0)));
        travel(9000, 20, 12);
        c.sendBroadcast(new Intent(c, Receiver.class).setAction(Receiver.BACKUP));
        SystemClock.sleep(3000);
        assertNull(RingService.ringing);
        assertNotNull(TripService.active);
    }

    // ---- Reminders -------------------------------------------------------------------------------

    @Test public void e_remindsOnArrival() throws Exception {
        at(1500);
        Alarm a = reminder(Alarm.ARRIVE);
        main(() -> { Alarm.put(c, a); Reminders.arm(c, a, false); });
        for (int i = 0; i < 12; i++) { at(1500); SystemClock.sleep(1000); }
        assertNull("rang while far away", RingService.ringing);
        for (int i = 0; i < 90 && RingService.ringing == null; i++) { at(Math.max(0, 1500 - i * 60)); SystemClock.sleep(1000); }
        assertNotNull("never rang", RingService.ringing);
        assertRinging();
        assertFalse("a one-time reminder must switch itself off", Alarm.get(c, a.id).on);
    }

    @Test public void f_remindsAtATime() throws Exception {
        Alarm a = reminder(Alarm.TIME);
        LocalDateTime t = LocalDateTime.now(a.zone()).plusSeconds(75).withSecond(0).withNano(0);
        a.date = t.toLocalDate();
        a.time = t.toLocalTime();
        long due = a.from();
        main(() -> { Alarm.put(c, a); Reminders.arm(c, a, false); });
        device.sleep();
        waitFor("never rang", () -> RingService.ringing != null, 90_000);
        long late = System.currentTimeMillis() - due;
        assertTrue("rang " + late + " ms after its time", late >= 0 && late < 5000);
        assertRinging();
    }

    @Test public void g_aSavedJourneyCarriesOnAfterARestart() throws Exception {
        at(4000);
        int[] id = new int[1];
        main(() -> { id[0] = trip(5, 0); Place.prefs(c).edit().putInt("trip", id[0]).commit(); });
        main(() -> new Receiver().onReceive(c, new Intent(Intent.ACTION_BOOT_COMPLETED)));
        waitFor("journey was forgotten", () -> TripService.active != null, 10_000);
        assertEquals(id[0], TripService.active.id);
    }

    @Test public void i_alarmPageOpensWithTheScreenOff() throws Exception {
        int[] id = new int[1];
        main(() -> id[0] = trip(5, 0));
        device.sleep();
        SystemClock.sleep(8000);
        main(() -> RingService.ring(c, id[0], "About 5 min left"));
        assertAlarmPage();
    }

    // ---- Screens ---------------------------------------------------------------------------------

    @Test public void h_screens() throws Exception {
        at(6000);
        open();
        shot("home-empty");
        tap("add");
        tap("new_trip");
        for (int i = 0; i < 8; i++) { at(6000); SystemClock.sleep(1000); }
        shot("travel");

        say("Wake me up 10 minutes before Cubbon Park metro station");
        for (int i = 0; i < 8; i++) { at(6000); SystemClock.sleep(1000); }
        closeResults();
        tap("start");
        travel(6000, 12, 20);
        assertTrue("should still be travelling or ringing", TripService.active != null || RingService.ringing != null);
        shot("journey");
        if (RingService.ringing != null) c.startService(new Intent(c, RingService.class).setAction(RingService.STOP));
        else {
            device.pressBack(); // the journey goes on behind the list
            SystemClock.sleep(800);
            assertNotNull(TripService.active);
            shot("home-journey");
            tap("hero");
            tap("stop");
        }
        assertTrue("home is missing", device.wait(Until.hasObject(id("add")), 5000));

        say("Remind me to buy flowers when I reach Cubbon Park");
        SystemClock.sleep(6000);
        closeResults();
        SystemClock.sleep(2000);
        shot("reminder-area");
        tap("start");
        assertTrue("form is missing", device.wait(Until.hasObject(id("what")), 5000));
        assertEquals("Buy flowers", device.findObject(id("what")).getText());
        tap("save");
        SystemClock.sleep(1500);
        assertEquals(1, Alarm.all(c).stream().filter(a -> a.kind == Alarm.ARRIVE && a.on).count());
    }

    /** Several repeating reminders, made and changed by hand, all visible in the list. */
    @Test public void j_repeatingReminders() {
        open();
        say("Remind me to drink water every day at 8 am");
        tap("save");
        SystemClock.sleep(1200);
        say("Remind me to go to the gym every Monday and Friday at 6:30 am");
        tap("save");
        SystemClock.sleep(1200);
        say("Remind me to pay rent every month on the 5th at 10 am");
        tap("save");
        SystemClock.sleep(1200);
        say("Remind me to call the plumber tomorrow at 11 am");
        tap("save");
        SystemClock.sleep(1200);
        assertEquals(4, Alarm.all(c).size());
        assertEquals(3, Alarm.all(c).stream().filter(a -> a.repeats() && a.on).count());
        String alarms = shell("dumpsys alarm");
        assertTrue("nothing is scheduled", alarms.contains(Receiver.CLOCK));

        tap("f_repeat");
        SystemClock.sleep(600);
        assertNull("a one-time reminder is in the repeating list", device.findObject(By.text("Call the plumber")));
        assertNotNull(device.findObject(By.text("Drink water")));
        assertNotNull(device.findObject(By.text("Mon, Fri")));
        shot("repeating");

        device.findObject(By.text("Drink water")).click();
        tap("weekly");
        SystemClock.sleep(500);
        device.findObject(By.desc("Wednesday")).click(); // weekdays are chosen at first; take one out
        SystemClock.sleep(500);
        shot("form-days");
        tap("save");
        SystemClock.sleep(1200);
        Alarm water = Alarm.all(c).stream().filter(a -> a.text.equals("Drink water")).findFirst().get();
        assertEquals(Alarm.WEEKLY, water.every);
        assertEquals(0b0011011, water.days);

        tap("on"); // the first switch
        SystemClock.sleep(800);
        assertEquals(1, Alarm.all(c).stream().filter(a -> !a.on).count());
    }

    /** A daily reminder rings, stays on and is set for tomorrow. */
    @Test public void k_dailyRingsAndCarriesOn() throws Exception {
        Alarm a = reminder(Alarm.TIME);
        LocalDateTime t = LocalDateTime.now(a.zone()).plusSeconds(62).withSecond(0).withNano(0);
        a.every = Alarm.DAILY;
        a.time = t.toLocalTime();
        main(() -> { Alarm.put(c, a); Reminders.arm(c, a, false); });
        waitFor("never rang", () -> RingService.ringing != null, 70_000);
        assertRinging();
        SystemClock.sleep(1000);
        Alarm now = Alarm.get(c, a.id);
        assertTrue("a daily reminder must stay on", now.on);
        assertEquals(t.toLocalDate().plusDays(1), java.time.Instant.ofEpochMilli(now.nextTime(System.currentTimeMillis()))
                .atZone(a.zone()).toLocalDate());
        assertTrue("tomorrow isn't scheduled", shell("dumpsys alarm").contains(Receiver.CLOCK));
    }

    // ---- Helpers ---------------------------------------------------------------------------------

    private void open() {
        c.startActivity(new Intent(c, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
        assertTrue("home is missing", device.wait(Until.hasObject(id("add")), 20_000));
        SystemClock.sleep(1500);
    }

    private void say(String text) {
        c.startActivity(new Intent(c, MainActivity.class).setAction(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, text).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        SystemClock.sleep(1500);
    }

    /** Several places may match; take the first. */
    private void closeResults() {
        UiObject2 row = device.findObject(id("row_title"));
        if (row != null) row.click();
        SystemClock.sleep(1500);
    }

    private static androidx.test.uiautomator.BySelector id(String id) { return By.res(APP + ":id/" + id); }

    private void tap(String id) {
        UiObject2 o = device.wait(Until.findObject(id(id)), 5000);
        assertNotNull(id + " is missing", o);
        o.click();
    }

    private int trip(int minutes, int metres) {
        Alarm a = new Alarm();
        a.place = "Cubbon Park";
        a.lat = LAT;
        a.lng = LNG;
        a.minutes = minutes;
        a.metres = metres;
        Alarm.put(c, a);
        return a.id;
    }

    private Alarm reminder(int kind) {
        Alarm a = new Alarm();
        a.kind = kind;
        a.text = "Buy flowers";
        a.place = "Cubbon Park";
        a.lat = LAT;
        a.lng = LNG;
        a.radius = 200;
        return a;
    }

    /** Moves towards the park until something rings; returns the metres left. */
    private double travel(double from, double speed, int seconds) throws Exception {
        long begin = SystemClock.elapsedRealtime();
        double left = from;
        while (RingService.ringing == null && SystemClock.elapsedRealtime() - begin < seconds * 1000L) {
            left = Math.max(0, from - speed * (SystemClock.elapsedRealtime() - begin) / 1000);
            at(left);
            SystemClock.sleep(1000);
        }
        return left;
    }

    private void at(double metresSouth) throws Exception {
        Location l = new Location(LocationManager.GPS_PROVIDER);
        l.setLatitude(LAT - metresSouth / DEG);
        l.setLongitude(LNG);
        l.setAccuracy(6);
        l.setTime(System.currentTimeMillis());
        l.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
        Tasks.await(fused.setMockLocation(l), 10, TimeUnit.SECONDS);
    }

    private void assertAlarmPage() throws Exception {
        boolean open = false;
        for (int i = 0; i < 10 && !open; i++) {
            // The slow test phone's home screen sometimes hangs, and Android puts its question over our page.
            UiObject2 hung = device.findObject(By.res("android:id/aerr_wait"));
            if (hung != null) hung.click();
            open = device.wait(Until.hasObject(id("ring_stop")), 1000);
        }
        if (!open) {
            shot("no-alarm-page");
            android.util.Log.e("Ring", "Screen on: " + device.isScreenOn() + "\n" + shell("dumpsys activity activities")
                    .lines().filter(l -> l.contains("Resumed") || l.contains("RingActivity")).limit(12)
                    .collect(java.util.stream.Collectors.joining("\n")));
        }
        assertTrue("alarm page is missing", open);
    }

    private void assertRinging() {
        waitFor("no alarm sound is playing", this::alarmSound, 5000);
    }

    private boolean alarmSound() {
        for (AudioPlaybackConfiguration p : c.getSystemService(AudioManager.class).getActivePlaybackConfigurations()) {
            if (p.getAudioAttributes().getUsage() == AudioAttributes.USAGE_ALARM) return true;
        }
        return false;
    }

    private static void waitFor(String problem, BooleanSupplier ok, long ms) {
        long end = SystemClock.elapsedRealtime() + ms;
        while (!ok.getAsBoolean()) {
            assertTrue(problem, SystemClock.elapsedRealtime() < end);
            SystemClock.sleep(100);
        }
    }

    private static void main(Runnable r) { InstrumentationRegistry.getInstrumentation().runOnMainSync(r); }

    private void shot(String name) {
        shell("mkdir -p /data/local/tmp/reach");
        shell("screencap -p /data/local/tmp/reach/" + name + ".png");
    }

    private static String shell(String command) {
        UiAutomation ui = InstrumentationRegistry.getInstrumentation().getUiAutomation();
        try (ParcelFileDescriptor fd = ui.executeShellCommand(command);
             FileInputStream in = new FileInputStream(fd.getFileDescriptor())) {
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            return out.toString("UTF-8");
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
