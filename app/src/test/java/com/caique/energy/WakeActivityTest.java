package com.caique.energy;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.os.Looper;
import android.os.Vibrator;
import android.widget.Button;
import androidx.test.core.app.ApplicationProvider;
import java.time.Duration;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;

@RunWith(RobolectricTestRunner.class)
public class WakeActivityTest {
    private final Application app = ApplicationProvider.getApplicationContext();

    private boolean vibrating() { return shadowOf(app.getSystemService(Vibrator.class)).isVibrating(); }

    @Test
    public void vibratesUntilTheUserTapsAcordei() {
        ActivityController<WakeActivity> controller = Robolectric.buildActivity(WakeActivity.class).setup();
        assertTrue(vibrating());

        Button stop = controller.get().getWindow().getDecorView().findViewWithTag("stop");
        stop.performClick();
        controller.pause().stop().destroy();

        assertTrue(controller.get().isFinishing());
        assertFalse(vibrating());
    }

    @Test
    public void stopsByItselfAfterFiveMinutes() {
        ActivityController<WakeActivity> controller = Robolectric.buildActivity(WakeActivity.class).setup();

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(5));

        assertTrue(controller.get().isFinishing());
    }

    @Test
    public void napEndShowsItsOwnTitle() {
        android.content.Intent intent = new android.content.Intent(app, WakeActivity.class).putExtra(WakeActivity.EXTRA_TITLE, "Fim da soneca");
        ActivityController<WakeActivity> controller = Robolectric.buildActivity(WakeActivity.class, intent).setup();

        android.widget.TextView title = controller.get().getWindow().getDecorView().findViewWithTag("title");
        assertEquals("Fim da soneca", title.getText().toString());
    }

    @Test
    public void morningAlarmStillSaysBomDia() {
        ActivityController<WakeActivity> controller = Robolectric.buildActivity(WakeActivity.class).setup();

        android.widget.TextView title = controller.get().getWindow().getDecorView().findViewWithTag("title");
        assertEquals("Bom dia", title.getText().toString());
    }
}
