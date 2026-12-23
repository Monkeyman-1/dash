package uk.tinker.dash;

import static org.junit.Assert.*;
import java.io.*;
import java.nio.file.Files;
import java.util.List;
import org.junit.*;

public class DriveTest {
    private static final long WALL = 1766511000000L;
    private File dir;
    private Recorder r;
    private long now;
    private double lat;

    @Before public void setUp() throws IOException {
        dir = Files.createTempDirectory("drives").toFile();
        r = new Recorder(dir);
        now = 0;
        lat = 52;
    }

    @After public void tidy() {
        for (File f : dir.listFiles()) f.delete();
        dir.delete();
    }

    private void go(int sec, double mps, boolean powered) throws IOException {
        for (int i = 0; i < sec; i++) {
            now += 1000;
            lat += Math.toDegrees(mps / 6371000);
            r.fix(WALL + now, now, lat, -1, (float) mps, 5, 2500);
            File f = r.current;
            if (now % 5000 == 0) r.tick(now, powered);
            // The test runs faster than real time, so the file's date is set to the pretend clock.
            if (f != null) f.setLastModified(WALL + now);
        }
    }

    @Test public void savesFromFirstMoveToPowerOff() throws IOException {
        go(60, 0.3, true);
        assertNull(r.current);
        go(100, 20, true);
        assertNotNull(r.current);
        go(200, 0, true);  // a long red light
        go(100, 10, true);
        go(60, 0, false);
        assertNull(r.current);
        List<File> all = Drive.all(dir);
        assertEquals(1, all.size());
        Drive d = Drive.read(all.get(0));
        assertEquals(3, d.km, 0.1);
        assertEquals(400, d.seconds, 5);
        assertEquals(72, d.maxKmh, 0.1);
        assertEquals(2500, d.maxRpm, 0);
        assertEquals(lat, d.lat, 0.00001);
        assertTrue(Math.abs(d.start - WALL - 63000) < 1);
    }

    @Test public void shortStopsJoinAndLongOnesSplit() throws IOException {
        go(100, 20, true);
        go(120, 0, false);
        assertNull(r.current);
        go(100, 20, true);
        go(60, 0, false);
        assertEquals(1, Drive.all(dir).size());
        go(600, 0, true);
        go(100, 20, true);
        assertEquals(2, Drive.all(dir).size());
        // Without power, five minutes at rest ends it.
        go(310, 0, true);
        assertNotNull(r.current);
    }

    @Test public void onBatteryATrafficLightDoesNotEndIt() throws IOException {
        go(10, 0, false);
        go(100, 20, false);
        go(120, 0, false);
        assertNotNull(r.current);
        go(200, 0, false);
        assertNull(r.current);
    }

    @Test public void countsHardBrakingOnly() throws IOException {
        go(60, 20, true);
        for (int v = 18; v >= 0; v -= 2) go(1, v, true);   // 0.2 g
        go(60, 20, true);
        for (int v = 15; v >= 0; v -= 5) go(1, v, true);   // 0.5 g
        go(60, 0, false);
        assertEquals(1, Drive.read(Drive.all(dir).get(0)).brakes);
    }

    @Test public void dropsShuntsAndSurvivesACutLine() throws IOException {
        go(10, 4, true);
        go(60, 0, false);
        assertEquals(0, Drive.all(dir).size());
        go(100, 20, true);
        File f = r.current;
        try (FileOutputStream o = new FileOutputStream(f, true)) { o.write("p,101.0,52.0".getBytes()); }
        f.setLastModified(WALL + now);
        // The phone restarts and carries on in the same file.
        r = new Recorder(dir);
        go(100, 20, true);
        assertEquals(f, r.current);
        assertEquals(4, Drive.read(f).km, 0.15);
    }

    @Test public void ignoresPoorPositions() throws IOException {
        for (int i = 0; i < 20; i++) r.fix(WALL, i * 1000, 52 + i, -1, 20, 200, Float.NaN);
        assertNull(r.current);
    }
}
