package com.caique.energy.phone

import android.content.Context
import android.os.SystemClock
import android.view.View
import android.widget.TimePicker
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.isSelected
import androidx.test.espresso.matcher.ViewMatchers.withClassName
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withTagValue
import androidx.test.espresso.matcher.ViewMatchers.withText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.hamcrest.Matcher
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.`is`
import org.hamcrest.Matchers.not
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.LocalTime

@RunWith(AndroidJUnit4::class)
class PhoneScreensTest {
    private class FakeSource : SleepSource {
        override fun available() = true
        override suspend fun grantedPermissions() = setOf(SleepSync.sleepPermission, SleepSync.BACKGROUND)
        override suspend fun readPage(from: Instant, to: Instant, pageToken: String?): Pair<List<SleepSessionRecord>, String?> = emptyList<SleepSessionRecord>() to null
    }

    private class FakeCommander : WatchCommander {
        val sent = mutableListOf<Pair<WatchCommand, Long>>()
        override suspend fun send(command: WatchCommand, sentAt: Long) { sent += command to sentAt }
    }

    private class FakeFeed : WatchStatusFeed {
        var listener: ((WatchStatus) -> Unit)? = null
        override fun start(onStatus: (WatchStatus) -> Unit) { listener = onStatus }
        override fun stop() { listener = null }
    }

    private val commander = FakeCommander()
    private val feed = FakeFeed()

    @Before
    fun setUp() {
        AppDeps.current = object : CompanionDeps {
            override fun source(context: Context) = FakeSource()
            override fun publisher(context: Context) = WatchPublisher { }
            override fun commander(context: Context) = commander
            override fun statusFeed(context: Context) = feed
            override fun backgroundSupported(context: Context) = true
            override fun schedule(context: Context) {}
        }
    }

    @After
    fun tearDown() { AppDeps.current = RealDeps }

    private fun tag(value: String): Matcher<View> = withTagValue(`is`(value as Any))

    private fun tap(value: String) { onView(tag(value)).perform(scrollTo(), click()) }

    private fun setTime(hour: Int, minute: Int) = object : ViewAction {
        override fun getConstraints(): Matcher<View> = isAssignableFrom(TimePicker::class.java)
        override fun getDescription() = "set time to $hour:$minute"
        override fun perform(uiController: UiController, view: View) {
            (view as TimePicker).hour = hour
            view.minute = minute
            uiController.loopMainThreadUntilIdle()
        }
    }

    private fun waitUntilGone(value: String, timeoutMs: Long) {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            try { onView(tag(value)).check(matches(not(isDisplayed()))); return }
            catch (e: AssertionError) { SystemClock.sleep(250) }
        }
        onView(tag(value)).check(matches(not(isDisplayed())))
    }

    @Test
    fun opensOnTodayAndTabsSwitchPages() {
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(tag("page_today")).check(matches(isDisplayed()))
            onView(tag("tab_today")).check(matches(isSelected()))
            onView(tag("watch_ring")).check(matches(isDisplayed()))

            for ((tab, page) in listOf("tab_sleep" to "page_sleep", "tab_nap" to "page_nap", "tab_settings" to "page_settings", "tab_today" to "page_today")) {
                onView(tag(tab)).perform(click())
                onView(tag(page)).check(matches(isDisplayed()))
                onView(tag(tab)).check(matches(isSelected()))
            }
            onView(tag("page_settings")).check(matches(not(isDisplayed())))
        }
    }

    @Test
    fun confirmedFeedbackHidesItselfAfterAFewSeconds() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            tap("checkin_tired")
            onView(tag("command_status")).check(matches(withText("Enviado. Aguardando o relógio…")))
            val sentAt = commander.sent.single().second
            assertEquals(WatchCommand.Checkin(Feeling.TIRED), commander.sent.single().first)

            scenario.onActivity {
                feed.listener!!(WatchStatus(updatedAt = System.currentTimeMillis(), score = 72, commandAt = sentAt, commandResult = "ok"))
            }

            onView(tag("command_status")).check(matches(withText("✓ O relógio confirmou")))
            onView(tag("watch_score")).check(matches(withText("72")))
            onView(tag("command_bar")).check(matches(isDisplayed()))
            waitUntilGone("command_bar", Dashboard.COMMAND_FEEDBACK_MS + 3_000)
        }
    }

    @Test
    fun silentWatchFeedbackHidesAfterTheTimeout() {
        ActivityScenario.launch(MainActivity::class.java).use {
            tap("checkin_normal")
            onView(tag("command_bar")).check(matches(isDisplayed()))

            SystemClock.sleep(Dashboard.COMMAND_TIMEOUT_MS + 500)
            onView(tag("command_status")).check(matches(withText("O relógio ainda não respondeu. O comando é aplicado quando ele reconectar.")))

            waitUntilGone("command_bar", Dashboard.COMMAND_FEEDBACK_MS + 3_000)
        }
    }

    @Test
    fun napTimeTooFarAheadShowsAnErrorThatHides() {
        ActivityScenario.launch(MainActivity::class.java).use {
            onView(tag("tab_nap")).perform(click())
            tap("nap_start")
            val late = LocalTime.now().plusHours(5)
            onView(withClassName(equalTo(TimePicker::class.java.name))).inRoot(isDialog())
                .perform(setTime(late.hour, late.minute))
            onView(withId(android.R.id.button1)).inRoot(isDialog()).perform(click())

            onView(tag("command_status")).check(matches(withText("✕ Escolha um horário nas próximas 3 horas")))
            onView(tag("command_bar")).check(matches(isDisplayed()))
            assertTrue(commander.sent.isEmpty())
            waitUntilGone("command_bar", Dashboard.COMMAND_FEEDBACK_MS + 3_000)
        }
    }

    @Test
    fun withoutAPairedWatchTheFeedbackStillHides() {
        AppDeps.current = RealDeps
        ActivityScenario.launch(MainActivity::class.java).use {
            tap("checkin_tired")
            onView(tag("command_bar")).check(matches(isDisplayed()))

            waitUntilGone("command_bar", Dashboard.COMMAND_TIMEOUT_MS + Dashboard.COMMAND_FEEDBACK_MS + 5_000)
        }
    }
}
