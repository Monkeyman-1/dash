package uk.tinker.dash;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

/** Talks to an ELM327-type plug over any pair of streams. Plain Java. */
final class Elm {
    private static final int[] SLOW = {Obd.COOLANT, Obd.LOAD, Obd.THROTTLE, Obd.FUEL, Obd.INTAKE, Obd.VOLTS};
    private final InputStream in;
    private final OutputStream out;
    private final Car car;
    private final boolean[] has = new boolean[0x61];
    private boolean can;
    private int slow, misses;

    Elm(InputStream in, OutputStream out, Car car) {
        this.in = in;
        this.out = out;
        this.car = car;
    }

    /** Sends one command and waits for the plug's ">" prompt. A timeout ends the link, because a late reply would be mistaken for the next one. */
    String ask(String cmd, long timeoutMs) throws IOException {
        while (in.available() > 0) in.read();
        out.write((cmd + "\r").getBytes("US-ASCII"));
        out.flush();
        StringBuilder b = new StringBuilder();
        long end = System.nanoTime() + timeoutMs * 1000000L;
        while (System.nanoTime() < end) {
            if (in.available() == 0) {
                pause(4);
                continue;
            }
            int c = in.read();
            if (c < 0) throw new IOException("closed");
            if (c == '>') return b.toString();
            if (b.length() > 4096) throw new IOException("reply too long");
            b.append((char) c);
        }
        throw new IOException("no answer to " + cmd);
    }

    static void pause(long ms) throws IOException {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            throw new IOException("stopped");
        }
    }

    void start() throws IOException {
        ask("ATZ", 5000);
        for (String c : new String[]{"ATE0", "ATL0", "ATS0", "ATH0", "ATSP0"}) ask(c, 2000);
    }

    /** True once the car's computer answers. It won't with the ignition off. */
    boolean findCar() throws IOException {
        java.util.Arrays.fill(has, false);
        car.put(Obd.VOLTS, Obd.plugVolts(ask("ATRV", 2000)));
        String r = ask("0100", 15000);
        if (Obd.data(r, 0, 4) == null) return false;
        Obd.supported(r, 0, has);
        if (has[0x20]) Obd.supported(ask("0120", 5000), 0x20, has);
        if (has[0x40]) Obd.supported(ask("0140", 5000), 0x40, has);
        // "A6" means automatic, protocol 6. Protocols 6 and up are CAN, which lays fault codes out differently.
        String p = "";
        for (String s : Obd.lines(ask("ATDPN", 2000))) p = s;
        can = p.length() > 0 && Character.digit(p.charAt(p.length() - 1), 16) >= 6;
        misses = 0;
        return true;
    }

    /** One round: revs, speed and one slower reading. False when the car has stopped answering. */
    boolean poll() throws IOException {
        boolean ok = read(Obd.RPM);
        ok |= read(Obd.SPEED);
        int pid = SLOW[slow];
        slow = (slow + 1) % SLOW.length;
        if (pid == Obd.VOLTS && !has[pid]) car.put(pid, Obd.plugVolts(ask("ATRV", 2000)));
        else if (has[pid]) read(pid);
        misses = ok ? 0 : misses + 1;
        return misses < 5;
    }

    private boolean read(int pid) throws IOException {
        if (!has[pid]) return false;
        float v = Obd.value(ask(String.format("01%02X", pid), 5000), pid);
        car.put(pid, v);
        return !Float.isNaN(v);
    }

    void readCodes() throws IOException {
        List<String> stored = Obd.codes(ask("03", 15000), 3, can);
        List<String> pending = Obd.codes(ask("07", 15000), 7, can);
        car.setCodes(stored, pending);
    }

    /** For looking over a used car: its faults, and whether they were wiped not long ago. */
    void check() throws IOException {
        readCodes();
        Check c = Check.read(ask("0101", 5000));
        if (c != null && has[Obd.WARM_UPS]) c.warmUps = Obd.value(ask("0130", 5000), Obd.WARM_UPS);
        if (c != null && has[Obd.WIPED_KM]) c.km = Obd.value(ask("0131", 5000), Obd.WIPED_KM);
        car.setCheck(c, c == null ? "The car gave no clear answer" : "");
    }

    boolean clearCodes() throws IOException {
        for (String s : Obd.lines(ask("04", 15000))) if (s.startsWith("44")) return true;
        return false;
    }
}
