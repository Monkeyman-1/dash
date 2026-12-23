package uk.tinker.dash;

/** What a car's own computer gives away when you're thinking of buying it. Plain Java. */
final class Check {
    /** The dashboard's engine light is on. */
    boolean light;
    int faults, tests, unfinished;
    /** Since the codes were last wiped, or NaN when the car doesn't say. */
    float km = Float.NaN, warmUps = Float.NaN;

    /** Reads the answer to mode 01 PID 01. Several computers may answer. Null if none did. */
    static Check read(String reply) {
        Check c = null;
        for (String s : Obd.lines(reply)) {
            if (!s.startsWith("4101") || !Obd.isHex(s) || s.length() < 12) continue;
            if (c == null) c = new Check();
            int a = at(s, 4), b = at(s, 6), has = at(s, 8), not = at(s, 10);
            c.light |= (a & 0x80) != 0;
            c.faults += a & 0x7F;
            // Three checks that always run, then up to eight that differ from car to car. A set second bit means not finished.
            c.tests += Integer.bitCount(b & 7) + Integer.bitCount(has);
            c.unfinished += Integer.bitCount((b & 7) & (b >> 4 & 7)) + Integer.bitCount(has & not);
        }
        return c;
    }

    private static int at(String s, int i) { return Integer.parseInt(s.substring(i, i + 2), 16); }

    boolean faulty() { return light || faults > 0; }

    /** One unfinished check is common on a healthy car, so it takes more than that, or the car saying so outright. */
    boolean wiped() { return unfinished >= 2 || km < 80 || warmUps < 10; }

    int level() { return faulty() ? 2 : wiped() || tests == 0 ? 1 : 0; }

    String verdict() {
        return faulty() ? "This car has faults" : wiped() ? "Codes may have been wiped" : tests == 0 ? "This car won't say much" : "No sign of wiped codes";
    }

    String why(boolean mph) {
        StringBuilder b = new StringBuilder();
        if (faulty()) {
            b.append(light ? "Its engine light is on. " : "");
            b.append(faults == 0 ? "" : faults == 1 ? "It has 1 stored fault. " : "It has " + faults + " stored faults. ");
        }
        if (tests > 0) b.append(unfinished == 0 ? "All " + tests + " self-checks have finished. " : unfinished + " of " + tests + " self-checks haven't finished. ");
        if (!Float.isNaN(km)) b.append("Codes were last wiped " + Math.round(mph ? km * 0.621371f : km) + (mph ? " miles" : " km") + " ago. ");
        else if (!Float.isNaN(warmUps)) b.append("It has warmed up " + Math.round(warmUps) + (warmUps >= 255 ? " or more" : "") + " times since codes were wiped. ");
        return b.toString().trim();
    }

    String advice() {
        return faulty() ? "Look at the faults, and use them to get the price down or walk away."
                : wiped() ? "Ask the seller why. A flat battery does this too. Drive it for a while, then check again."
                : tests == 0 ? "Old cars often don't report their self-checks. Rely on a good look and a test drive."
                : "Good sign, but this only covers the engine's electronics, not rust, brakes or clutch.";
    }
}
