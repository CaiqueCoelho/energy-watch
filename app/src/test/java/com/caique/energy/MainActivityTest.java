package com.caique.energy;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.Manifest;
import android.app.Application;
import android.content.Intent;
import android.os.Looper;
import android.provider.Settings;
import android.view.View;
import android.widget.TextView;
import androidx.test.core.app.ApplicationProvider;
import android.os.BatteryManager;
import java.time.LocalTime;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowActivity;

@RunWith(RobolectricTestRunner.class)
public class MainActivityTest {
    private static final String[] ALL = {Manifest.permission.BODY_SENSORS, Manifest.permission.POST_NOTIFICATIONS,
        Manifest.permission.ACTIVITY_RECOGNITION, Manifest.permission.BODY_SENSORS_BACKGROUND};
    private Application app;
    private FakeRegistrar registrar;

    @Before
    public void setUp() {
        app = ApplicationProvider.getApplicationContext();
        State.prefs(app).edit().clear().commit();
        registrar = FakeRegistrar.install();
    }

    @After
    public void tearDown() { FakeRegistrar.uninstall(); }

    private static String clock(int minute) { return String.format(java.util.Locale.ROOT, "%02d:%02d", minute / 60, minute % 60); }

    private ActivityController<MainActivity> launch() {
        ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup();
        shadowOf(Looper.getMainLooper()).idle();
        return controller;
    }

    private static String text(MainActivity activity, String tag) {
        return ((TextView) activity.getWindow().getDecorView().findViewWithTag(tag)).getText().toString();
    }

    private static View view(MainActivity activity, String tag) {
        return activity.getWindow().getDecorView().findViewWithTag(tag);
    }

    @Test
    public void missingPermissionsAreShownWithAnAllowButton() {
        MainActivity activity = launch().get();

        assertEquals("⚠ Falta permitir sensores cardíacos, atividade física e notificações: sem leitura cardíaca, sem detecção de sono no relógio e sem alertas",
            text(activity, "permissions"));
        assertEquals(View.VISIBLE, view(activity, "allow").getVisibility());
    }

    @Test
    public void allowButtonRequestsOnlyTheMissingPermissions() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS, Manifest.permission.ACTIVITY_RECOGNITION);
        MainActivity activity = launch().get();

        view(activity, "allow").performClick();

        ShadowActivity.PermissionsRequest request = shadowOf(activity).getLastRequestedPermission();
        assertArrayEquals(new String[]{Manifest.permission.POST_NOTIFICATIONS}, request.requestedPermissions);
    }

    @Test
    public void backgroundSensorsAreRequestedOnTheirOwnAfterTheOthers() {
        shadowOf(app).grantPermissions(Manifest.permission.BODY_SENSORS, Manifest.permission.POST_NOTIFICATIONS,
            Manifest.permission.ACTIVITY_RECOGNITION);
        MainActivity activity = launch().get();

        assertEquals("⚠ Falta permitir sensores em segundo plano: sem leitura com o app fechado", text(activity, "permissions"));
        view(activity, "allow").performClick();

        ShadowActivity.PermissionsRequest request = shadowOf(activity).getLastRequestedPermission();
        assertArrayEquals(new String[]{Manifest.permission.BODY_SENSORS_BACKGROUND}, request.requestedPermissions);
    }

    @Test
    public void allPermissionsShowOkAndHideTheButton() {
        shadowOf(app).grantPermissions(ALL);
        MainActivity activity = launch().get();

        assertEquals("✓ Sensores e notificações permitidos", text(activity, "permissions"));
        assertEquals(View.GONE, view(activity, "allow").getVisibility());
    }

    @Test
    public void grantingFromSettingsIsPickedUpOnReturn() {
        ActivityController<MainActivity> controller = launch();
        shadowOf(app).grantPermissions(ALL);

        controller.pause().resume();
        shadowOf(Looper.getMainLooper()).idle();

        assertEquals(View.GONE, view(controller.get(), "allow").getVisibility());
    }

    @Test
    public void permanentlyDeniedPermissionsOpenAppSettings() {
        MainActivity activity = launch().get();
        activity.onRequestPermissionsResult(MainActivity.PERMISSIONS_REQUEST,
            new String[]{Manifest.permission.BODY_SENSORS}, new int[]{-1});

        view(activity, "allow").performClick();

        Intent opened = shadowOf(activity).getNextStartedActivity();
        assertNotNull(opened);
        assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, opened.getAction());
        assertEquals("package:" + app.getPackageName(), opened.getDataString());
    }

    @Test
    public void choosingAWindowTurnsTheSmartAlarmOn() {
        MainActivity activity = launch().get();

        view(activity, "alarm").performClick();
        org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getListView().performItemClick(null, 2, 2);
        shadowOf(Looper.getMainLooper()).idle();

        assertTrue(State.prefs(app).getBoolean("alarmOn", false));
        assertEquals(30, State.prefs(app).getInt("alarmWindow", 0));
        assertTrue(State.prefs(app).getLong("alarmNext", 0) > System.currentTimeMillis());
        assertEquals("Sem queda forte prevista até deitar\nDespertador: 06:30–07:00", text(activity, "plan"));
    }

    @Test
    public void choosingOffTurnsTheSmartAlarmOff() {
        State.prefs(app).edit().putBoolean("alarmOn", true).putLong("alarmNext", 5L).commit();
        MainActivity activity = launch().get();

        view(activity, "alarm").performClick();
        org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getListView().performItemClick(null, 0, 0);

        assertFalse(State.prefs(app).getBoolean("alarmOn", true));
        assertFalse(State.prefs(app).contains("alarmNext"));
        assertEquals("Sem queda forte prevista até deitar\nDespertador desligado", text(activity, "plan"));
    }

    @Test
    public void openingTheAppStartsMonitoringWithoutATap() {
        shadowOf(app).grantPermissions(ALL);

        MainActivity activity = launch().get();

        assertEquals(1, registrar.registers);
        assertTrue(State.prefs(app).getBoolean("running", false));
        assertEquals("Pausar monitoramento", text(activity, "monitor"));
    }

    @Test
    public void monitoringCanBePausedAndResumedOnTheWatch() {
        shadowOf(app).grantPermissions(ALL);
        MainActivity activity = launch().get();

        view(activity, "monitor").performClick();
        assertTrue(State.prefs(app).getBoolean("paused", false));
        assertFalse(State.prefs(app).getBoolean("running", true));
        assertEquals("Retomar monitoramento", text(activity, "monitor"));

        view(activity, "monitor").performClick();
        assertFalse(State.prefs(app).getBoolean("paused", false));
        assertTrue(State.prefs(app).getBoolean("running", false));
        assertEquals("Pausar monitoramento", text(activity, "monitor"));
    }

    @Test
    public void pausedMonitoringStaysPausedWhenTheAppOpens() {
        shadowOf(app).grantPermissions(ALL);
        State.prefs(app).edit().putBoolean("paused", true).commit();

        MainActivity activity = launch().get();

        assertEquals(0, registrar.registers);
        assertEquals("Retomar monitoramento", text(activity, "monitor"));
    }

    @Test
    public void batteryLineShowsTheWatchDrainAndWhatTheAppDid() {
        long startAt = System.currentTimeMillis() - 2 * 3_600_000L;
        State.prefs(app).edit().putString("day", java.time.LocalDate.now().toString())
            .putInt("batteryStart", 90).putLong("batteryStartAt", startAt).putInt("batches", 3).commit();
        app.sendStickyBroadcast(new Intent(Intent.ACTION_BATTERY_CHANGED)
            .putExtra(BatteryManager.EXTRA_LEVEL, 87).putExtra(BatteryManager.EXTRA_SCALE, 100));
        java.time.ZonedDateTime since = java.time.Instant.ofEpochMilli(startAt).atZone(java.time.ZoneId.systemDefault());

        String battery = text(launch().get(), "battery");

        assertTrue(battery, battery.startsWith("Bateria do relógio: -1,5%/h desde " + clock(since.getHour() * 60 + since.getMinute()) + " (relógio inteiro)\nHoje: 3 lotes de FC, "));
    }

    @Test
    public void nextPauseIsShownOnTheWatch() {
        long now = System.currentTimeMillis();
        LocalTime time = LocalTime.now();
        int minute = time.getHour() * 60 + time.getMinute();
        State.prefs(app).edit().putString("day", java.time.LocalDate.now().toString())
            .putFloat("sleep", 8f).putLong("wake", now - 405 * 60_000L).putFloat("load", 25f)
            .putInt("wakeMinute", Math.floorMod(minute - 405, 1440)).putInt("targetMinutes", 480).commit();

        assertEquals("Próxima pausa sugerida: " + clock(minute), text(launch().get(), "pause"));
    }

    @Test
    public void noPauseLineWithoutSleep() {
        assertEquals("Sem pausa sugerida até deitar", text(launch().get(), "pause"));
    }

    private static int minuteNow() {
        LocalTime time = LocalTime.now();
        return time.getHour() * 60 + time.getMinute();
    }

    @Test
    public void watchSaysWhyThePhoneHasNotSentSleep() {
        State.prefs(app).edit().putString("sleepStatus", "permission_required").commit();

        MainActivity activity = launch().get();

        assertTrue(text(activity, "status").startsWith("Sono pendente: permita a leitura no celular\n"));
    }

    @Test
    public void napSuggestionIsShownOnTheWatch() {
        int wake = Math.floorMod(minuteNow() - 60, 1440);
        State.prefs(app).edit().putInt("wakeMinute", wake).putInt("targetMinutes", 480).commit();

        MainActivity activity = launch().get();

        assertEquals("Soneca sugerida: " + clock(Math.floorMod(wake + 450, 1440)) + "\nAté 20 min de sono (35 min deitado)", text(activity, "nap"));
        assertEquals("Iniciar soneca", text(activity, "napStart"));
        assertNotNull(view(activity, "napDial"));
    }

    @Test
    public void napEarlyWakeAndReminderCanBeSwitchedOnTheWatch() {
        MainActivity activity = launch().get();
        assertEquals("Acordar antes no sono leve: ligado", text(activity, "napEarly"));
        assertEquals("Lembrar da soneca: desligado", text(activity, "napReminder"));

        view(activity, "napEarly").performClick();
        view(activity, "napReminder").performClick();

        assertFalse(State.prefs(app).getBoolean("napEarly", true));
        assertTrue(State.prefs(app).getBoolean("napReminder", false));
        assertEquals("Acordar antes no sono leve: desligado", text(activity, "napEarly"));
        assertEquals("Lembrar da soneca: ligado", text(activity, "napReminder"));
    }

    @Test
    public void napInProgressCanBeCancelledOnTheWatch() {
        long deadline = System.currentTimeMillis() + 30 * 60_000L;
        State.prefs(app).edit().putLong("napDeadline", deadline).commit();
        MainActivity activity = launch().get();
        java.time.ZonedDateTime end = java.time.Instant.ofEpochMilli(deadline).atZone(java.time.ZoneId.systemDefault());
        assertEquals("Soneca: adormecendo…\nAcorda até " + clock(end.getHour() * 60 + end.getMinute()), text(activity, "nap"));
        assertEquals("Cancelar soneca", text(activity, "napStart"));

        view(activity, "napStart").performClick();

        assertFalse(State.prefs(app).contains("napDeadline"));
        assertEquals("Iniciar soneca", text(activity, "napStart"));
    }

    @Test
    public void alarmCanRingAtTheExactTimeWithoutWakingEarlier() {
        State.prefs(app).edit().putBoolean("alarmOn", true).putInt("alarmWindow", 0).putInt("wakeMinute", 420).commit();

        MainActivity activity = launch().get();

        assertTrue(text(activity, "plan").endsWith("\nDespertador: 07:00, sem antecipar"));
    }

    @Test
    public void scoreExplainsWhyItIsWhatItIs() {
        long now = System.currentTimeMillis();
        State.prefs(app).edit().putString("day", java.time.LocalDate.now().toString())
            .putFloat("sleep", 8f).putLong("wake", now - 3_600_000L).putFloat("load", 4f).commit();

        MainActivity activity = launch().get();

        String why = text(activity, "scoreWhy");
        assertTrue(why, why.startsWith("Por que " + State.score(app) + "?\n55 base\n+40 sono (8h00)\n"));
        assertTrue(why, why.contains("-4 esforço (frequência cardíaca)"));
        assertTrue(why, why.contains("-3 tempo acordado (1h00)"));
        assertEquals(View.VISIBLE, view(activity, "scoreWhy").getVisibility());
    }

    @Test
    public void scoreExplanationIsHiddenWithoutSleep() {
        MainActivity activity = launch().get();

        assertEquals(View.GONE, view(activity, "scoreWhy").getVisibility());
    }

    @Test
    public void breathingEndsWithFeelingButtonsThatSaveTheCheckin() {
        MainActivity activity = launch().get();

        view(activity, "breathe").performClick();
        android.app.AlertDialog dialog = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
        View tired = dialog.getWindow().getDecorView().findViewWithTag("breatheCheckin2");
        assertEquals(View.GONE, tired.getVisibility());

        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(61));

        assertEquals(View.VISIBLE, tired.getVisibility());
        assertEquals("Cansado", ((TextView) tired).getText().toString());
        tired.performClick();
        shadowOf(Looper.getMainLooper()).idle();

        assertEquals(-12, State.prefs(app).getInt("checkin", 0));
        assertFalse(dialog.isShowing());
    }

    @Test
    public void menuOpensASectionAndBackReturnsHome() {
        MainActivity activity = launch().get();
        assertEquals(View.VISIBLE, view(activity, "page_home").getVisibility());

        view(activity, "menu").performClick();
        assertEquals(View.VISIBLE, view(activity, "page_menu").getVisibility());
        assertEquals(View.GONE, view(activity, "page_home").getVisibility());

        view(activity, "menu_nap").performClick();
        assertEquals(View.VISIBLE, view(activity, "page_nap").getVisibility());
        assertEquals(View.GONE, view(activity, "page_menu").getVisibility());

        activity.onBackPressed();
        assertEquals(View.VISIBLE, view(activity, "page_menu").getVisibility());
        assertEquals(View.GONE, view(activity, "page_nap").getVisibility());

        activity.onBackPressed();
        assertEquals(View.VISIBLE, view(activity, "page_home").getVisibility());
        assertFalse(activity.isFinishing());
    }
}
