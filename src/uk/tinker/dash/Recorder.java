package uk.tinker.dash;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;

/**
 * Decides when a drive starts and ends, and writes it down as it happens, so losing power loses seconds at most.
 * Plain Java. Each line is: kind, seconds since the start, latitude, longitude, km/h, rpm or "-".
 * Kinds are p (a point), b (hard braking, with g in place of km/h) and e (where the car stopped).
 */
final class Recorder {
    private static final int LOST_MS = 20000, REST_MS = 5 * 60000, POWERED_REST_MS = 15 * 60000, JOIN_MS = 5 * 60000;
    private static final float HARD_G = 0.32f;
    private static final long ROOM = 50 << 20;
    private final File dir;
    private final ArrayDeque<double[]> recent = new ArrayDeque<double[]>();  // time, metres a second
    /** The drive being saved, or null. */
    volatile File current;
    private FileOutputStream out;
    private int moving;
    private long movedAt, brakedAt = -10000, syncedAt, startNow, unpoweredAt;
    private boolean hadPower;
    private double lat, lon;

    Recorder(File dir) { this.dir = dir; }

    /** One GPS position. wall is the date and time, now a clock that never jumps, both in milliseconds. */
    void fix(long wall, long now, double la, double lo, float mps, float accuracy, float rpm) throws IOException {
        if (accuracy > 50) return;
        // A parked phone's position wanders, so it takes a few moving ones in a row to start.
        moving = mps > 3 ? moving + 1 : 0;
        if (out == null) {
            if (moving < 3) return;
            begin(wall, now);
        }
        lat = la;
        lon = lo;
        if (mps > 0.7f) {
            movedAt = now;
            write('p', now, mps * 3.6f, rpm);
        }
        brake(now, mps, rpm);
        if (now - syncedAt > 30000) {
            syncedAt = now;
            out.getFD().sync();
        }
    }

    private void brake(long now, float mps, float rpm) throws IOException {
        while (!recent.isEmpty() && now - recent.peek()[0] > 3200) recent.poll();
        double[] then = recent.peek();
        recent.add(new double[]{now, mps});
        // Compared over about two seconds, because GPS speed jitters from one reading to the next.
        if (then == null || now - then[0] < 1500 || then[1] < 5.5 || now - brakedAt < 6000) return;
        double g = (then[1] - mps) / ((now - then[0]) / 1000) / 9.81;
        if (g < HARD_G) return;
        brakedAt = now;
        write('b', now, (float) g, rpm);
    }

    /** Call every few seconds. */
    void tick(long now, boolean powered) throws IOException {
        if (powered) {
            hadPower = true;
            unpoweredAt = 0;
        } else if (unpoweredAt == 0) unpoweredAt = now;
        if (out == null) return;
        long rest = now - movedAt;
        boolean off = !powered && hadPower && now - unpoweredAt >= LOST_MS && rest >= LOST_MS;
        if (off || rest >= (powered ? POWERED_REST_MS : REST_MS)) finish(now);
    }

    void finish(long now) throws IOException {
        if (out == null) return;
        FileOutputStream o = out;
        File f = current;
        try {
            write('e', movedAt, 0, Float.NaN);
            o.getFD().sync();
        } finally {
            out = null;
            current = null;
            moving = 0;
            o.close();
        }
        // Too short to be a drive.
        if (Drive.read(f).km < 0.2) f.delete();
        long size = 0;
        for (File old : Drive.all(dir)) if ((size += old.length()) > ROOM) old.delete();
    }

    private void begin(long wall, long now) throws IOException {
        dir.mkdirs();
        List<File> all = Drive.all(dir);
        File f = all.isEmpty() ? null : all.get(0);
        // A short stop, or the app restarting, carries on the same drive.
        if (f == null || Math.abs(wall - f.lastModified()) > JOIN_MS) f = new File(dir, wall + Drive.END);
        out = new FileOutputStream(f, true);
        // Ends a line that lost power halfway through.
        if (f.length() > 0) out.write('\n');
        startNow = now - Math.max(0, wall - Drive.started(f));
        hadPower = unpoweredAt == 0;
        recent.clear();
        syncedAt = now;
        current = f;
    }

    private void write(char kind, long now, float value, float rpm) throws IOException {
        out.write(String.format(Locale.US, "%c,%.1f,%.6f,%.6f,%.2f,%s\n", kind, (now - startNow) / 1000.0, lat, lon, value,
                Float.isNaN(rpm) ? "-" : Integer.toString(Math.round(rpm))).getBytes("US-ASCII"));
    }
}
