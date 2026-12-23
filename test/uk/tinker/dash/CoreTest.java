package uk.tinker.dash;

import static org.junit.Assert.*;
import java.io.*;
import java.net.*;
import java.util.*;
import org.junit.Test;

public class CoreTest {
    @Test public void decodesReadings() {
        assertEquals(1726f, Obd.value("410C1AF8\r\r", Obd.RPM), 0.01);
        assertEquals(1726f, Obd.value("SEARCHING...\r41 0C 1A F8 \r41 0C 00 00\r", Obd.RPM), 0.01);
        assertEquals(100f, Obd.value("BUS INIT: ...OK\r410D64\r", Obd.SPEED), 0);
        assertEquals(100f, Obd.value("BUSINIT:OK410D64", Obd.SPEED), 0);
        assertEquals(-40f, Obd.value("410500", Obd.COOLANT), 0);
        assertEquals(14.1f, Obd.value("41423714", Obd.VOLTS), 0.01);
        for (String bad : new String[]{"NO DATA", "?", "UNABLE TO CONNECT", "CAN ERROR", "410C1A", "410D64", ""})
            assertTrue(bad, Float.isNaN(Obd.value(bad, Obd.RPM)));
        assertEquals(12.6f, Obd.plugVolts("12.6V\r\r"), 0.001);
        assertTrue(Float.isNaN(Obd.plugVolts("?")));
    }

    @Test public void decodesFaultCodes() {
        assertEquals(Arrays.asList("P0133", "P0420"), Obd.codes("430201330420", 3, true));
        assertEquals(Collections.emptyList(), Obd.codes("4300\r4300\r", 3, true));
        assertEquals(Arrays.asList("P0301", "C0035"), Obd.codes("43010301\r43014035", 3, true));
        assertEquals(Arrays.asList("P0101", "P0102", "P0103", "P0104", "P0105"),
                Obd.codes("00C\r0:430501010102\r1:01030104010500\r", 3, true));
        assertEquals(Arrays.asList("P0133", "U0100"), Obd.codes("430133C1000000", 3, false));
        assertEquals(Collections.emptyList(), Obd.codes("43000000000000", 3, false));
        for (String bad : new String[]{"NO DATA", "", "?", "43030133", "00C\r0:430501010102\r0:430501010102\r1:01",
                "00C\r0:430501010102\r"}) assertNull(bad, Obd.codes(bad, 3, true));
        assertEquals("Misfire, cylinder 3", Obd.describe("P0303"));
    }

    @Test public void levelsAndAxes() {
        for (float tilt : new float[]{0, 0.3f, -0.4f}) {
            // Upright phone, tipped back or forward: up is mostly y. A real push forward is felt level with the road.
            float uy = (float) Math.cos(tilt), uz = (float) Math.sin(tilt);
            GForce g = new GForce();
            for (int i = 0; i < 25; i++) g.sample(0, 9.81f * uy, 9.81f * uz);
            assertTrue(g.zeroed);
            float a = 9.80665f * 0.3f;
            for (int i = 0; i < 100; i++) g.sample(0, 9.81f * uy + a * uz, 9.81f * uz - a * uy);
            assertEquals(0.3f, g.forward, 0.01);
            assertEquals(0f, g.right, 0.01);
            for (int i = 0; i < 100; i++) g.sample(a, 9.81f * uy, 9.81f * uz);
            assertEquals(0.3f, g.right, 0.01);
        }
        // On its side: device x points up, the screen still faces the driver, so the driver's right is device -y.
        GForce g = new GForce();
        for (int i = 0; i < 25; i++) g.sample(9.81f, 0, 0);
        for (int i = 0; i < 100; i++) g.sample(9.81f, -9.80665f * 0.3f, 0);
        assertEquals(0.3f, g.right, 0.01);
    }

    @Test public void tripAddsUp() {
        Trip t = new Trip();
        for (int i = 0; i < 36000; i++) t.tick(60, 0.1);
        t.tick(60, 500);
        t.tick(Float.NaN, 0.1);
        assertEquals(60, t.km, 0.01);
        assertEquals(60, t.average(), 0.01);
    }

    @Test public void oldReadingsVanish() throws Exception {
        Car c = new Car();
        c.put(Obd.RPM, 900);
        assertEquals(900, c.get(Obd.RPM), 0);
        Thread.sleep(2600);
        assertTrue(Float.isNaN(c.get(Obd.RPM)));
    }

    /** A pretend plug: replies in small pieces, as Bluetooth does. */
    static class Plug extends Thread {
        final ServerSocket ss = new ServerSocket(0);
        volatile boolean ignition, dead, cleared;
        final List<String> log = Collections.synchronizedList(new ArrayList<String>());
        Plug() throws IOException { setDaemon(true); start(); }

        String answer(String c) {
            log.add(c);
            if (c.equals("ATZ")) return "ATZ\r\r\rELM327 v1.5\r\r";
            if (c.equals("ATRV")) return "12.4V\r\r";
            if (c.equals("ATDPN")) return "A6\r\r";
            if (c.startsWith("AT")) return "OK\r\r";
            if (!ignition) return "SEARCHING...\rUNABLE TO CONNECT\r\r";
            if (c.equals("0100")) return "SEARCHING...\r4100983B0011\r410080000001\r\r";
            if (c.equals("0120")) return "412000020001\r\r";
            if (c.equals("0140")) return "414000000000\r\r";
            if (c.equals("010C")) return "410C0FA0\r\r";
            if (c.equals("010D")) return "410D00\r\r";
            if (c.equals("0105")) return "410582\r\r";
            if (c.equals("012F")) return "412F80\r\r";
            if (c.equals("03")) return cleared ? "4300\r\r" : "43010420\r\r";
            if (c.equals("07")) return "4700\r\r";
            if (c.equals("04")) { cleared = true; return "44\r\r"; }
            return "NO DATA\r\r";
        }

        @Override public void run() {
            try {
                Socket s = ss.accept();
                StringBuilder b = new StringBuilder();
                int ch;
                while ((ch = s.getInputStream().read()) >= 0) {
                    if (ch != '\r') { b.append((char) ch); continue; }
                    String a = answer(b.toString()) + ">";
                    b.setLength(0);
                    if (dead) continue;
                    for (int i = 0; i < a.length(); i += 5) {
                        s.getOutputStream().write(a.substring(i, Math.min(a.length(), i + 5)).getBytes());
                        s.getOutputStream().flush();
                        Thread.sleep(1);
                    }
                }
            } catch (Exception e) { /* test over */ }
        }
    }

    /** A car like the 2001 Fiesta: J1850 PWM, no fuel level or voltage reading, codes in threes. */
    @Test(timeout = 30000) public void talksToAnOldFord() throws Exception {
        Plug p = new Plug() {
            @Override String answer(String c) {
                log.add(c);
                if (c.equals("ATDPN")) return "A1\r\r";
                if (c.equals("ATRV")) return "14.0V\r\r";
                if (c.startsWith("AT")) return "OK\r\r";
                if (c.equals("0100")) return "SEARCHING...\r4100183A8010\r\r";
                if (c.equals("010C")) return "410C0DAC\r\r";
                if (c.equals("010D")) return "410D30\r\r";
                if (c.equals("0105")) return "410587\r\r";
                if (c.equals("010F")) return "410F3C\r\r";
                if (c.equals("03")) return "43013304200301\r43044200000000\r\r";
                return "NO DATA\r\r";
            }
        };
        Socket s = new Socket("127.0.0.1", p.ss.getLocalPort());
        Car car = new Car();
        Elm e = new Elm(s.getInputStream(), s.getOutputStream(), car);
        e.start();
        assertTrue(e.findCar());
        for (int i = 0; i < 12; i++) assertTrue(e.poll());
        assertEquals(875, car.get(Obd.RPM), 0);
        assertEquals(48, car.get(Obd.SPEED), 0);
        assertEquals(95, car.get(Obd.COOLANT), 0);
        assertEquals(20, car.get(Obd.INTAKE), 0);
        assertEquals(14.0f, car.get(Obd.VOLTS), 0.01);
        assertTrue(Float.isNaN(car.get(Obd.FUEL)));
        assertFalse(p.log.contains("0120"));
        e.readCodes();
        assertEquals(Arrays.asList("P0133", "P0420", "P0301", "P0442"), car.stored());
    }

    @Test(timeout = 30000) public void talksToAPlug() throws Exception {
        Plug p = new Plug();
        Socket s = new Socket("127.0.0.1", p.ss.getLocalPort());
        Car car = new Car();
        Elm e = new Elm(s.getInputStream(), s.getOutputStream(), car);
        e.start();
        assertFalse(e.findCar());
        assertEquals(12.4f, car.get(Obd.VOLTS), 0.01);
        p.ignition = true;
        assertTrue(e.findCar());
        for (int i = 0; i < 12; i++) assertTrue(e.poll());
        assertEquals(1000, car.get(Obd.RPM), 0);
        assertEquals(0, car.get(Obd.SPEED), 0);
        assertEquals(90, car.get(Obd.COOLANT), 0);
        assertEquals(50.2, car.get(Obd.FUEL), 0.1);
        assertFalse("asked for something the car said it lacks", p.log.contains("0142"));
        e.readCodes();
        assertEquals(Arrays.asList("P0420"), car.stored());
        assertTrue(e.clearCodes());
        e.readCodes();
        assertEquals("No faults found", car.codeState());
        p.ignition = false;
        int n = 0;
        while (e.poll()) n++;
        assertEquals(4, n);
        p.dead = true;
        try {
            e.ask("010C", 300);
            fail("a dead plug must end the link");
        } catch (IOException expected) { /* right */ }
    }
}
