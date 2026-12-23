package uk.tinker.dash;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** One saved drive, read back from its file. Plain Java. Recorder describes the file. */
final class Drive {
    static final String END = ".csv";
    File file;
    long start;
    float seconds, maxKmh, maxRpm;
    double km, lat, lon;
    /** The route in metres east and north of where it began. */
    float[] x = new float[256], y = new float[256];
    int points;
    float[] brakeX = new float[8], brakeY = new float[8];
    int brakes;
    private double lat0, lon0;

    /** Newest first. */
    static List<File> all(File dir) {
        File[] f = dir.listFiles();
        if (f == null) return Collections.emptyList();
        // Names are start times of equal length, so they sort by date.
        Arrays.sort(f, Collections.reverseOrder());
        return Arrays.asList(f);
    }

    static long started(File f) { return Long.parseLong(f.getName().replace(END, "")); }

    static Drive read(File f) throws IOException {
        Drive d = new Drive();
        d.file = f;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(f), "US-ASCII"))) {
            d.start = started(f);
            for (String line; (line = in.readLine()) != null; ) {
                try {
                    d.add(line.split(","));
                } catch (RuntimeException e) {
                    // A line cut short when the power went. The rest is still good.
                }
            }
        }
        return d;
    }

    private void add(String[] s) {
        if (s.length != 6) return;
        float t = Float.parseFloat(s[1]), v = Float.parseFloat(s[4]);
        double la = Double.parseDouble(s[2]), lo = Double.parseDouble(s[3]);
        if (points == 0) {
            lat0 = la;
            lon0 = lo;
        }
        float px = (float) (Math.toRadians(lo - lon0) * Math.cos(Math.toRadians(lat0)) * 6371000);
        float py = (float) (Math.toRadians(la - lat0) * 6371000);
        if (s[0].equals("b")) {
            if (brakes == brakeX.length) {
                brakeX = Arrays.copyOf(brakeX, brakes * 2);
                brakeY = Arrays.copyOf(brakeY, brakes * 2);
            }
            brakeX[brakes] = px;
            brakeY[brakes++] = py;
            return;
        }
        float rpm = s[5].equals("-") ? 0 : Float.parseFloat(s[5]);
        if (points == x.length) {
            x = Arrays.copyOf(x, points * 2);
            y = Arrays.copyOf(y, points * 2);
        }
        if (points > 0) km += Math.hypot(px - x[points - 1], py - y[points - 1]) / 1000;
        x[points] = px;
        y[points++] = py;
        lat = la;
        lon = lo;
        seconds = Math.max(seconds, t);
        maxKmh = Math.max(maxKmh, v);
        maxRpm = Math.max(maxRpm, rpm);
    }
}
