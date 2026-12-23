package uk.tinker.dash;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

/** OBD2 reply decoding. Plain Java with no Android in it, so it can move to another system. */
final class Obd {
    static final int LOAD = 0x04, COOLANT = 0x05, RPM = 0x0C, SPEED = 0x0D, INTAKE = 0x0F,
            THROTTLE = 0x11, FUEL = 0x2F, VOLTS = 0x42;

    private Obd() {}

    static List<String> lines(String reply) {
        List<String> out = new ArrayList<String>();
        for (String s : reply.split("[\r\n>]+")) {
            s = s.replace(" ", "").replace("\0", "").trim().toUpperCase();
            // Older cars put the first answer on the same line as the bus start-up message.
            int ok = s.indexOf("INIT:");
            if (ok >= 0) s = s.substring(ok + 5).replace(".", "").replaceFirst("^OK", "");
            if (s.startsWith("SEARCHING")) s = s.substring(9).replace(".", "");
            if (s.length() > 0) out.add(s);
        }
        return out;
    }

    static boolean isHex(String s) {
        for (int i = 0; i < s.length(); i++) if (Character.digit(s.charAt(i), 16) < 0) return false;
        return s.length() > 0;
    }

    /** Data bytes of the first valid mode 01 answer for this PID, or null. */
    static int[] data(String reply, int pid, int count) {
        String want = String.format("41%02X", pid);
        for (String s : lines(reply)) {
            if (s.startsWith(want) && isHex(s) && s.length() >= 4 + count * 2) {
                int[] d = new int[count];
                for (int i = 0; i < count; i++) d[i] = hex(s, 4 + i * 2, 2);
                return d;
            }
        }
        return null;
    }

    private static int hex(String s, int at, int len) {
        return Integer.parseInt(s.substring(at, at + len), 16);
    }

    static int size(int pid) { return pid == RPM || pid == VOLTS ? 2 : 1; }

    static float value(String reply, int pid) {
        int[] d = data(reply, pid, size(pid));
        if (d == null) return Float.NaN;
        switch (pid) {
            case RPM: return (d[0] * 256 + d[1]) / 4f;
            case SPEED: return d[0];
            case COOLANT: case INTAKE: return d[0] - 40;
            case VOLTS: return (d[0] * 256 + d[1]) / 1000f;
            default: return d[0] * 100f / 255f;
        }
    }

    /** Marks the PIDs a car says it supports. Several computers may answer, so their lists are joined. */
    static void supported(String reply, int base, boolean[] into) {
        String want = String.format("41%02X", base);
        for (String s : lines(reply)) {
            if (!s.startsWith(want) || !isHex(s) || s.length() < 12) continue;
            long bits = Long.parseLong(s.substring(4, 12), 16);
            for (int i = 0; i < 32; i++)
                if ((bits >> (31 - i) & 1) != 0 && base + 1 + i < into.length) into[base + 1 + i] = true;
        }
    }

    /** "12.6V" from the plug itself. */
    static float plugVolts(String reply) {
        for (String s : lines(reply)) {
            try {
                float v = Float.parseFloat(s.replace("V", ""));
                if (v > 5 && v < 33) return v;
            } catch (NumberFormatException e) { /* not the voltage line */ }
        }
        return Float.NaN;
    }

    /**
     * Fault codes from a mode 03 (stored) or 07 (pending) reply.
     * Returns null when the reply can't be read safely, so a garbled reply never looks like "no faults".
     */
    static List<String> codes(String reply, int mode, boolean can) {
        String want = String.format("%02X", 0x40 + mode);
        List<String> out = new ArrayList<String>();
        TreeMap<Integer, String> parts = new TreeMap<Integer, String>();
        int longLen = -1;
        boolean any = false;
        for (String s : lines(reply)) {
            int colon = s.indexOf(':');
            if (can && colon == 1 && isHex(s.substring(0, 1)) && isHex(s.substring(2))) {
                // Part of a long answer. A repeated number means two computers talked over each other.
                if (parts.put(Character.digit(s.charAt(0), 16), s.substring(2)) != null) return null;
            } else if (can && s.length() == 3 && isHex(s)) {
                if (longLen >= 0) return null;
                longLen = Integer.parseInt(s, 16);
            } else if (s.startsWith(want) && isHex(s)) {
                String body;
                if (can) {
                    if (s.length() < 4) return null;
                    int n = hex(s, 2, 2);
                    if (s.length() < 4 + n * 4) return null;
                    body = s.substring(4, 4 + n * 4);
                } else {
                    body = s.substring(2);
                    if (body.length() % 4 != 0) return null;
                }
                add(body, out);
                any = true;
            }
        }
        if (!parts.isEmpty() || longLen >= 0) {
            StringBuilder b = new StringBuilder();
            int next = 0;
            for (Integer i : parts.keySet()) {
                if (i != next++) return null;
                b.append(parts.get(i));
            }
            String s = b.toString();
            if (longLen < 2 || s.length() < longLen * 2 || !s.startsWith(want)) return null;
            int n = hex(s, 2, 2);
            if (2 + n * 2 > longLen) return null;
            add(s.substring(4, 4 + n * 4), out);
            any = true;
        }
        return any ? out : null;
    }

    private static void add(String body, List<String> out) {
        for (int i = 0; i + 4 <= body.length(); i += 4) {
            int v = hex(body, i, 4);
            if (v == 0) continue;
            String c = "PCBU".charAt(v >> 14) + String.format("%04X", v & 0x3FFF);
            if (!out.contains(c)) out.add(c);
        }
    }

    static String describe(String code) {
        for (int i = 0; i < NAMES.length; i += 2) if (NAMES[i].equals(code)) return NAMES[i + 1];
        if (code.startsWith("P030")) return "Misfire, cylinder " + code.charAt(4);
        return code.charAt(1) == '1' ? "Maker's own code, look up for this car" : "Look this code up";
    }

    private static final String[] NAMES = {
        "P0100", "Air flow sensor circuit",
        "P0101", "Air flow sensor reading out of range",
        "P0102", "Air flow sensor signal low",
        "P0106", "Manifold pressure sensor out of range",
        "P0113", "Intake air temp sensor signal high",
        "P0115", "Coolant temp sensor circuit",
        "P0117", "Coolant temp sensor signal low",
        "P0118", "Coolant temp sensor signal high",
        "P0128", "Coolant not reaching temperature",
        "P0130", "Oxygen sensor circuit, bank 1 sensor 1",
        "P0133", "Oxygen sensor slow, bank 1 sensor 1",
        "P0135", "Oxygen sensor heater, bank 1 sensor 1",
        "P0141", "Oxygen sensor heater, bank 1 sensor 2",
        "P0171", "Fuel mix too lean, bank 1",
        "P0172", "Fuel mix too rich, bank 1",
        "P0299", "Turbo boost too low",
        "P0300", "Misfires on several cylinders",
        "P0325", "Knock sensor circuit, bank 1",
        "P0335", "Crankshaft sensor circuit",
        "P0340", "Camshaft sensor circuit",
        "P0380", "Glow plug circuit",
        "P0401", "Exhaust gas recirculation flow too low",
        "P0403", "Exhaust gas recirculation circuit",
        "P0420", "Catalyst efficiency low, bank 1",
        "P0430", "Catalyst efficiency low, bank 2",
        "P0440", "Fuel vapour system fault",
        "P0442", "Fuel vapour system, small leak",
        "P0455", "Fuel vapour system, large leak",
        "P0500", "Vehicle speed sensor",
        "P0505", "Idle control system",
        "P0562", "System voltage low",
        "P0563", "System voltage high",
        "P0700", "Gearbox control system fault",
        "P2002", "Diesel particulate filter efficiency low",
    };
}
