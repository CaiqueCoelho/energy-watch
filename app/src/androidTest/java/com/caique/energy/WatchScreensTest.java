package com.caique.energy;

import static androidx.test.espresso.Espresso.onView;
import static androidx.test.espresso.Espresso.pressBack;
import static androidx.test.espresso.action.ViewActions.click;
import static androidx.test.espresso.action.ViewActions.scrollTo;
import static androidx.test.espresso.assertion.ViewAssertions.doesNotExist;
import static androidx.test.espresso.assertion.ViewAssertions.matches;
import static androidx.test.espresso.matcher.RootMatchers.isDialog;
import static androidx.test.espresso.matcher.ViewMatchers.isDisplayed;
import static androidx.test.espresso.matcher.ViewMatchers.withTagValue;
import static androidx.test.espresso.matcher.ViewMatchers.withText;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.os.SystemClock;
import android.view.View;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.hamcrest.Matcher;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class WatchScreensTest {
    private Context context;

    @Before
    public void setUp() {
        context = ApplicationProvider.getApplicationContext();
        State.prefs(context).edit().clear().putBoolean("paused", true).commit();
    }

    private static Matcher<View> tag(String value) { return withTagValue(is((Object) value)); }

    private static void tap(String value) { onView(tag(value)).perform(scrollTo(), click()); }

    @Test
    public void homeShowsTheScoreRingAndOpensTheMenu() {
        try (ActivityScenario<MainActivity> ignored = ActivityScenario.launch(MainActivity.class)) {
            onView(tag("ring")).check(matches(isDisplayed()));
            onView(tag("page_menu")).check(matches(not(isDisplayed())));

            tap("menu");

            onView(tag("page_menu")).check(matches(isDisplayed()));
            onView(tag("page_home")).check(matches(not(isDisplayed())));
            for (String section : new String[]{"menu_wellbeing", "menu_nap", "menu_sleep", "menu_settings"})
                onView(tag(section)).check(matches(isDisplayed()));
        }
    }

    @Test
    public void backGoesFromASectionToTheMenuAndThenHome() {
        try (ActivityScenario<MainActivity> ignored = ActivityScenario.launch(MainActivity.class)) {
            tap("menu");
            tap("menu_nap");
            onView(tag("page_nap")).check(matches(isDisplayed()));
            onView(tag("napDial")).check(matches(isDisplayed()));

            pressBack();
            onView(tag("page_menu")).check(matches(isDisplayed()));
            onView(tag("page_nap")).check(matches(not(isDisplayed())));

            pressBack();
            onView(tag("page_home")).check(matches(isDisplayed()));
        }
    }

    @Test
    public void voltarButtonReturnsToTheMenu() {
        try (ActivityScenario<MainActivity> ignored = ActivityScenario.launch(MainActivity.class)) {
            tap("menu");
            tap("menu_settings");
            onView(tag("battery")).perform(scrollTo()).check(matches(isDisplayed()));

            tap("back_settings");

            onView(tag("page_menu")).check(matches(isDisplayed()));
        }
    }

    @Test
    public void checkinFromWellbeingIsSaved() {
        try (ActivityScenario<MainActivity> ignored = ActivityScenario.launch(MainActivity.class)) {
            tap("menu");
            tap("menu_wellbeing");
            tap("checkin");

            onView(withText("Com energia")).inRoot(isDialog()).perform(click());

            assertEquals(8, State.prefs(context).getInt("checkin", 0));
            assertTrue(State.prefs(context).contains("checkTime"));
        }
    }

    @Test
    public void breathingEndsWithFeelingButtonsThatSaveTheCheckin() {
        try (ActivityScenario<MainActivity> ignored = ActivityScenario.launch(MainActivity.class)) {
            tap("menu");
            tap("menu_wellbeing");
            tap("breathe");

            onView(withText("Respire confortavelmente")).inRoot(isDialog()).check(matches(isDisplayed()));
            onView(tag("breatheCheckin2")).inRoot(isDialog()).check(matches(not(isDisplayed())));

            SystemClock.sleep(62_000);

            onView(withText("Concluído. Como você se sente?")).inRoot(isDialog()).check(matches(isDisplayed()));
            onView(withText("Pular")).inRoot(isDialog()).check(matches(isDisplayed()));
            onView(tag("breatheCheckin2")).inRoot(isDialog()).check(matches(allOf(isDisplayed(), withText("Cansado")))).perform(click());

            onView(withText("Respire confortavelmente")).check(doesNotExist());
            assertEquals(-12, State.prefs(context).getInt("checkin", 0));
        }
    }

    @Test
    public void skippingAfterBreathingSavesNoCheckin() {
        try (ActivityScenario<MainActivity> ignored = ActivityScenario.launch(MainActivity.class)) {
            tap("menu");
            tap("menu_wellbeing");
            tap("breathe");
            SystemClock.sleep(62_000);

            onView(withText("Pular")).inRoot(isDialog()).perform(click());

            onView(withText("Respire confortavelmente")).check(doesNotExist());
            assertTrue(!State.prefs(context).contains("checkTime"));
        }
    }
}
