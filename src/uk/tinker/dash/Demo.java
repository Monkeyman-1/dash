package uk.tinker.dash;

import java.util.Arrays;
import java.util.Collections;

/** A pretend 80 second drive, so every screen can be tried on the sofa. Plain Java. */
final class Demo {
    private static final float[] KMH_PER_1000 = {8, 14, 22, 31, 40};
    private static final float[][] DRIVE = {{0, 0}, {5, 0}, {18, 50}, {28, 48}, {42, 98}, {56, 112}, {66, 45}, {74, 0}, {80, 0}};
    private boolean cleared;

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

    /** A used car whose seller has just wiped it. */
    static Check check() {
        Check c = Check.read("410100076500");
        c.unfinished = 3;
        c.km = 19;
        return c;
    }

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
        m.link = "DEMO";
        m.stored = cleared ? Collections.<String>emptyList() : Arrays.asList("P0301", "P0420");
        m.pending = cleared ? Collections.<String>emptyList() : Arrays.asList("P0171");
        // What Dash Link would send, coming and going so that both looks are seen.
        double s = t % 40;
        m.nav = s > 14;
        m.navFar = s < 27 ? "300 yd" : "50 yd";
        m.navRoad = "Turn left onto Station Road";
        m.navEta = "11:55";
        m.navIcon = "";
        boolean say = s > 20 && s < 28;
        m.noteWho = say ? "Sam" : "";
        m.noteText = say ? "Running ten minutes late, see you there" : "";
        m.noteCall = false;
        m.codeState = cleared ? "No faults found" : "2 faults, 1 maybe";
    }
}
