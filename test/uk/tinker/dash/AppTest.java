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
@Config(sdk = 19, manifest = Config.NONE)
public class AppTest {
    @Test public void startsTapsEverythingAndStops() {
        ActivityController<MainActivity> c = Robolectric.buildActivity(MainActivity.class);
        MainActivity a = c.create().start().resume().visible().get();
        a.run();
        View v = ((ViewGroup) ((ViewGroup) a.findViewById(android.R.id.content)).getChildAt(0)).getChildAt(1);
        v.layout(0, 0, 800, 480);
        for (int demo = 0; demo < 2; demo++) {
            for (int page = 0; page < 7; page++) {
                a.tap(page);
                a.run();
                v.draw(new Canvas(Bitmap.createBitmap(800, 480, Bitmap.Config.ARGB_8888)));
            }
            for (int id = 20; id < 50; id++) {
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

    @Test public void previewKeepsItsShape() {
        Preview p = new Preview(RuntimeEnvironment.application);
        int[][] screens = {{800, 480, 640, 480}, {480, 800, 480, 640}, {500, 480, 500, 375}};
        for (int[] s : screens) {
            p.measure(View.MeasureSpec.makeMeasureSpec(s[0], View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(s[1], View.MeasureSpec.EXACTLY));
            assertEquals(s[2], p.getMeasuredWidth());
            assertEquals(s[3], p.getMeasuredHeight());
        }
    }

    @Test public void musicServiceStarts() {
        org.robolectric.android.controller.ServiceController<MusicService> s = Robolectric.buildService(MusicService.class);
        s.create().startCommand(0, 1).destroy();
    }
}
