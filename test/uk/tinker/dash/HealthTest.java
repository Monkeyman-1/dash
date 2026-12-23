package uk.tinker.dash;

import static org.junit.Assert.*;
import java.io.FileInputStream;
import org.junit.Test;

public class HealthTest {
    private long now;

    private void run(Health h, int sec, float rpm, float from, float to, float volts) {
        for (int i = 0; i < sec; i++) h.update(now += 1000, rpm, from + (to - from) * i / sec, volts);
    }

    @Test public void batteryInWords() {
        Health h = new Health();
        run(h, 60, 0, 20, 20, 12.6f);
        assertEquals("Good", h.battery);
        run(h, 5, 200, 20, 20, 9.8f);  // the starter motor
        assertEquals(0, h.batteryLevel);
        run(h, 60, 900, 20, 25, 14.1f);
        assertEquals("Charging", h.battery);
        run(h, 20, 900, 25, 27, 12.6f);
        assertEquals("a short dip is not a fault", 0, h.batteryLevel);
        run(h, 20, 900, 27, 28, 12.6f);
        assertEquals("Not charging", h.battery);
        assertEquals(1, h.batteryLevel);
        run(h, 40, 900, 28, 30, 11.5f);
        assertEquals(2, h.batteryLevel);
        run(h, 1, 900, 28, 30, 14.1f);
        assertEquals("", h.batteryAdvice);
        run(h, 40, 0, 30, 30, 11.6f);
        assertEquals("Nearly flat", h.battery);
        run(h, 1, 0, 30, 30, Float.NaN);
        assertEquals(0, h.batteryLevel);
    }

    @Test public void warnsWhileStillClimbing() {
        Health h = new Health();
        run(h, 600, 900, 15, 92, 14);
        assertEquals("Normal", h.temp);
        for (int i = 0; i < 10; i++) {  // the fan coming and going in traffic
            run(h, 60, 900, 95, 105, 14);
            run(h, 60, 900, 105, 95, 14);
            assertEquals(0, h.tempLevel);
        }
        run(h, 60, 900, 95, 104, 14);
        run(h, 30, 900, 104, 109, 14);
        assertEquals("Climbing", h.temp);
        assertEquals(1, h.tempLevel);
        run(h, 60, 900, 109, 118, 14);
        assertEquals(2, h.tempLevel);
        run(h, 60, 900, 118, 100, 14);
        assertEquals(0, h.tempLevel);
    }

    @Test public void spotsAWipedCar() {
        assertNull(Check.read("NO DATA\r"));
        Check c = Check.read("410100076500\r");
        assertEquals("No sign of wiped codes", c.verdict());
        assertEquals("All 7 self-checks have finished.", c.why(true));
        c = Check.read("410100776565\r");
        assertEquals(7, c.unfinished);
        assertEquals("Codes may have been wiped", c.verdict());
        c = Check.read("410100076500\r");
        c.km = 32;
        assertTrue(c.wiped());
        assertTrue(c.why(true).endsWith("wiped 20 miles ago."));
        c = Check.read("410183076500\r410100040000\r");
        assertTrue(c.light);
        assertEquals(3, c.faults);
        assertEquals("This car has faults", c.verdict());
        assertEquals("This car won't say much", Check.read("410100000000\r").verdict());
    }

    @Test public void explainsCodes() throws Exception {
        Faults f = new Faults(new FileInputStream(System.getProperty("faults")));
        assertTrue(f.size() > 70);
        assertEquals("Cylinder 1 is misfiring", f.get("P0301", false).title);
        assertEquals("Car maker's own code", f.get("P1234", false).title);
        assertEquals("Spark or misfire fault", f.get("P0399", false).title);
        assertEquals(2, f.get("C0035", false).level);
        for (String c : new String[]{"U0100", "B1000", "P0A0F", "P2799"}) assertNotNull(f.get(c, true).title);
    }
}
