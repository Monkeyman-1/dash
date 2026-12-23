package uk.tinker.dash;

import java.util.Arrays;
import java.util.Collections;

/** A pretend 80 second drive, so every screen can be tried on the sofa. Plain Java. */
final class Demo {
    private static final float[] KMH_PER_1000 = {8, 14, 22, 31, 40};
    private static final float[][] DRIVE = {{0, 0}, {5, 0}, {18, 50}, {28, 48}, {42, 98}, {56, 112}, {66, 45}, {74, 0}, {80, 0}};
    private boolean cleared, read;

    static float speedAt(double t) {
        t %= 80;
        for (int i = 1; i < DRIVE.length; i++) {
            if (t <= DRIVE[i][0]) {
                double p = (t - DRIVE[i - 1][0]) / (DRIVE[i][0] - DRIVE[i - 1][0]);
                p = p * p * (3 - 2 * p);
                return (float) (DRIVE[i - 1][1] + p * (DRIVE[i][1] - DRIVE[i - 1][1]));
            }
        }
        return 0;
    }

    void read() { read = true; }

    void clear() { cleared = true; }

    void fill(Model m, double t) {
        float v = speedAt(t);
        float accel = (speedAt(t + 0.2) - v) / 0.2f / 3.6f / 9.81f;
        if (t % 80 > 79.8) accel = 0;
        int gear = 0;
        while (gear < 4 && v / KMH_PER_1000[gear] > (accel > 0.02f ? 3.6f : 2.6f)) gear++;
        m.kmh = v;
        m.rpm = Math.max(820 + (float) Math.sin(t * 5) * 15, v / KMH_PER_1000[gear] * 1000);
        m.load = v < 1 ? 18 : Math.max(6, Math.min(96, 32 + accel * 300));
        m.coolant = 89 + (float) Math.sin(t / 9) * 2;
        m.volts = 14.1f + (float) Math.sin(t / 3) * 0.08f;
        m.fuel = 62;
        m.intake = 21;
        m.heading = (float) (t * 3 % 360);
        m.altitude = 74;
        m.gpsAccuracy = 5;
        m.gForward = accel;
        m.gRight = v < 5 ? 0 : (float) Math.sin(t / 2.3) * 0.28f;
        m.gPeak = 0.34f;
        m.gReady = true;
        m.source = "DEMO";
        m.link = "DEMO";
        m.stored = read && !cleared ? Arrays.asList("P0420", "P0301") : Collections.<String>emptyList();
        m.pending = read && !cleared ? Arrays.asList("P0171") : Collections.<String>emptyList();
        m.codeState = !read ? "Not read yet" : cleared ? "No faults found" : "2 stored, 1 pending";
    }
}
