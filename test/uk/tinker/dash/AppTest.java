package uk.tinker.dash;

import static org.junit.Assert.*;
import android.content.Intent;
import android.location.*;
import android.graphics.*;
import android.view.View;
import android.view.ViewGroup;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

/** Runs the app against the real Android 4.4 framework code. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 19, manifest = Config.NONE, shadows = AppTest.Audio.class)
public class AppTest {
    /** The test library has no media buttons. */
    @org.robolectric.annotation.Implements(android.media.AudioManager.class)
    public static class Audio extends org.robolectric.shadows.ShadowAudioManager {
        @org.robolectric.annotation.Implementation
        public void registerMediaButtonEventReceiver(android.content.ComponentName c) { }
    }

    @Test public void startsTapsEverythingAndStops() {
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        MainActivity a = c.create().start().resume().visible().get();
        a.run();
        View v = ((ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        v.layout(0, 0, 800, 480);
        for (int demo = 0; demo < 2; demo++) {
            for (int page = 0; page < DashView.PAGES; page++) {
                a.tap(page);
                a.run();
                v.draw(new Canvas(Bitmap.createBitmap(800, 480, Bitmap.Config.ARGB_8888)));
            }
            for (int id = 20; id <= DashView.FM; id++) {
                if (id == DashView.DEMO) continue;
                a.tap(id);
                a.run();
            }
            a.tap(DashView.TRIP_RESET);
            a.tap(DashView.TRIP_RESET);
            a.tap(DashView.DEMO);
        }
        Location l = new Location("gps");
        l.setSpeed(13.41f);
        a.tap(DashView.DEMO);
        a.onLocationChanged(l);
        a.run();
        c.newIntent(new Intent());
        a.onBackPressed();
        c.pause().stop();
        c.start().resume();
        a.run();
        c.pause().stop().destroy();
    }

    @Test public void musicServiceStarts() {
        org.robolectric.android.controller.ServiceController<MusicService> s = Robolectric.buildService(MusicService.class);
        s.create().startCommand(0, 1).destroy();
    }
}
