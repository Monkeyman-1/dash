package uk.tinker.dash;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.HashMap;
import java.util.Map;

/** Fault codes in plain words, from assets/faults.txt, so no signal is needed. Plain Java. */
final class Faults {
    static final class Fault {
        String code, title, means, check;
        /** 0 no rush, 1 get it looked at soon, 2 don't leave it. */
        int level;
        /** Seen once, but not yet often enough for the car to be sure. */
        boolean pending;

        String advice() {
            return level == 2 ? "Not far. Go gently, and stop if the warning light flashes or it gets worse."
                    : level == 1 ? "Yes, but get it looked at soon." : "Yes. No rush with this one.";
        }
    }

    private final Map<String, String[]> known = new HashMap<String, String[]>();

    Faults() { }

    Faults(InputStream in) throws IOException {
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        try {
            for (String l; (l = r.readLine()) != null; ) {
                String[] s = l.split("\\|");
                if (s.length == 5) known.put(s[0], s);
            }
        } finally {
            r.close();
        }
    }

    Fault get(String code, boolean pending) {
        Fault f = new Fault();
        f.code = code;
        f.pending = pending;
        String[] s = known.get(code);
        if (s != null) {
            f.title = s[1];
            f.means = s[2];
            f.check = s[3];
            f.level = Integer.parseInt(s[4]);
            return f;
        }
        f.level = 1;
        f.check = "Search for \"" + code + "\" with the car's make and year.";
        char kind = code.charAt(0), owner = code.charAt(1), part = code.charAt(2);
        if (kind != 'P') {
            f.title = kind == 'B' ? "Body electrics fault" : kind == 'C' ? "Brakes or steering fault" : "Car wiring network fault";
            f.means = kind == 'C' ? "Something in the brakes, steering or suspension electronics. Take it seriously." : "Not an engine fault. Dash doesn't know this exact code.";
            if (kind == 'C') f.level = 2;
        } else if (owner == '1' || owner == '3') {
            f.title = "Car maker's own code";
            f.means = "Each maker uses these differently, so Dash won't guess at this one.";
        } else {
            f.title = part <= '2' ? "Fuel or air fault" : part == '3' ? "Spark or misfire fault" : part == '4' ? "Exhaust or fumes fault"
                    : part == '5' ? "Speed or idle fault" : part == '6' ? "Engine computer fault" : "Gearbox fault";
            f.means = "Dash knows which part of the car this is about, but not this exact code.";
        }
        return f;
    }

    int size() { return known.size(); }
}
