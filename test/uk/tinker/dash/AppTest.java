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
    /** The test library has no media buttons or volume. */
    @org.robolectric.annotation.Implements(android.media.AudioManager.class)
    public static class Audio extends org.robolectric.shadows.ShadowAudioManager {
        @org.robolectric.annotation.Implementation
        public void registerMediaButtonEventReceiver(android.content.ComponentName c) { }
        @org.robolectric.annotation.Implementation
        public void adjustStreamVolume(int stream, int by, int flags) { volume += by; }
        static int volume;
    }

    @Test public void startsTapsEverythingAndStops() {
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        MainActivity a = c.create().start().resume().visible().get();
        a.run();
        View v = ((ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        v.layout(0, 0, 800, 480);
        for (int demo = 0; demo < 2; demo++) {
            for (int page = 0; page < Model.ENGINE + 1; page++) {
                a.tap(page == Model.ENGINE ? DashView.ENGINE : page);
                a.run();
                v.draw(new Canvas(Bitmap.createBitmap(800, 480, Bitmap.Config.ARGB_8888)));
            }
            a.tap(DashView.FAULT);
            a.run();
            v.draw(new Canvas(Bitmap.createBitmap(800, 480, Bitmap.Config.ARGB_8888)));
            a.onBackPressed();
            a.tap(DashView.CHECK);
            a.run();
            v.draw(new Canvas(Bitmap.createBitmap(800, 480, Bitmap.Config.ARGB_8888)));
            a.tap(DashView.STYLE);
            for (int i = 0; i < Style.ALL.length; i++) {
                a.tap(DashView.LOOK + i);
                a.run();
                v.draw(new Canvas(Bitmap.createBitmap(800, 480, Bitmap.Config.ARGB_8888)));
            }
            for (int id = 20; id <= DashView.CHECK; id++) {
                if (id == DashView.DEMO) continue;
                a.tap(id);
                a.run();
            }
            a.tap(DashView.DEMO);
        }
        for (int k : new int[]{android.view.KeyEvent.KEYCODE_MENU, android.view.KeyEvent.KEYCODE_VOLUME_UP}) {
            a.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, k));
            a.dispatchKeyEvent(new android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, k));
        }
        assertEquals("a short press is still the volume", 1, Audio.volume);
        a.sendBroadcast(new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS).putExtra("reason", "recentapps"));
        a.run();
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

    @Test public void savesADriveAndShowsIt() throws Exception {
        org.robolectric.android.controller.ServiceController<BlackBox> s = Robolectric.buildService(BlackBox.class);
        BlackBox b = s.create().startCommand(0, 1).get();
        assertNull(BlackBox.current());
        for (int i = 0; i < 60; i++) {
            Location l = new Location("gps");
            l.setLatitude(52 + i * 0.0002);
            l.setLongitude(-1);
            l.setSpeed(20);
            l.setAccuracy(5);
            l.setElapsedRealtimeNanos((100 + i) * 1000000000L);
            b.onLocationChanged(l);
        }
        java.io.File f = BlackBox.current();
        assertNotNull(f);
        MainActivity a = Robolectric.buildActivity(MainActivity.class).create().start().resume().visible().get();
        View v = ((ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0);
        v.layout(0, 0, 800, 480);
        a.tap(Model.DRIVES);
        for (int i = 0; i < 100; i++) {
            Thread.sleep(10);
            org.robolectric.shadows.ShadowLooper.runUiThreadTasks();
            org.robolectric.Robolectric.flushBackgroundThreadScheduler();
        }
        a.run();
        v.draw(new Canvas(Bitmap.createBitmap(800, 480, Bitmap.Config.ARGB_8888)));
        a.tap(DashView.DELETE);
        a.tap(DashView.DELETE);
        assertTrue("a drive being saved can't be deleted", f.exists());
        s.destroy();
        assertNull(BlackBox.current());
        assertEquals(1.29, Drive.read(f).km, 0.05);
    }

    @Test public void musicServiceStarts() {
        org.robolectric.android.controller.ServiceController<MusicService> s = Robolectric.buildService(MusicService.class);
        s.create().startCommand(0, 1).destroy();
    }
}
