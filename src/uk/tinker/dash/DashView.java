package uk.tinker.dash;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/** Draws every screen, styled on the glowing displays of 1980s digital dashboards. */
final class DashView extends View {
    interface Actions { void tap(int id); }

    static final int NAV = 0, PAGES = 7, TRIP_RESET = 20, G_ZERO = 21, CODES_READ = 22, CODES_CLEAR = 23, PREV = 30, PLAY = 31, NEXT = 32, SHUFFLE = 33, SONGS = 34,
            PLUG = 40, DEMO = 41, UNITS = 42, REDLINE = 43, ALERT = 44, NIGHT = 45, MOUNT = 46, APPS = 47, UPDATE = 48, WIFI = 49, PHONE = 50, HOME = 51, PRESET = 60, RADIO_PLAY = 70, FIND = 71, FM = 72;

    private static final int BG = 0xFF050908, PANEL = 0xFF0C1615, GHOST = 0xFF0D1F1D, GLOW = 0xFF86F5DC,
            TEXT = 0xFFE6F4F0, DIM = 0xFF83A8A1, AMBER = 0xFFFFB21A, RED = 0xFFFF5145;
    private static final String[] TABS = {"RADIO", "MUSIC", "DRIVE", "G", "TRIP", "CODES", "MENU"};
    // Which of the seven bars are lit for each digit, from the top bar clockwise, middle last.
    private static final int[] DIGITS = {0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F};

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Typeface bold = Typeface.create("sans-serif-condensed", Typeface.BOLD);
    private final Typeface plain = Typeface.create("sans-serif-condensed", Typeface.NORMAL);
    private final Path[] bars = new Path[7];
    private float barsW, barsH;
    private final RectF[] hitBox = new RectF[24];
    private final int[] hitId = new int[24];
    private int hits;
    private final Actions actions;
    private Model m = new Model();
    private float unit = 1, W, H;
    private int pressed = -1;

    DashView(Context c, Actions a) {
        super(c);
        actions = a;
        for (int i = 0; i < hitBox.length; i++) hitBox[i] = new RectF();
        for (int i = 0; i < 7; i++) bars[i] = new Path();
    }

    void show(Model model) {
        m = model;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        boolean wide = getWidth() > getHeight();
        unit = Math.min(getWidth() / (wide ? 800f : 480f), getHeight() / (wide ? 480f : 800f));
        W = getWidth() / unit;
        H = getHeight() / unit;
        hits = 0;
        c.save();
        c.scale(unit, unit);
        c.drawColor(BG);
        switch (m.page) {
            case Model.RADIO: radio(c, wide); break;
            case Model.DRIVE: drive(c, wide); break;
            case Model.MUSIC: music(c, wide); break;
            case Model.GFORCE: gforce(c, wide); break;
            case Model.TRIP: trip(c, wide); break;
            case Model.CODES: codes(c, wide); break;
            default: menu(c, wide);
        }
        status(c);
        nav(c);
        c.restore();
    }

    // Shared parts

    private void text(Canvas c, String s, float x, float y, float size, int color, Paint.Align align, Typeface f) {
        p.setTypeface(f);
        p.setTextSize(size);
        p.setTextAlign(align);
        p.setColor(color);
        c.drawText(s, x, y, p);
    }

    /** Text that shrinks, then gets cut short, so it never runs past its space. */
    private void fit(Canvas c, String s, float x, float y, float size, float min, float max, int color,
                     Paint.Align align, Typeface f) {
        p.setTypeface(f);
        p.setTextSize(size);
        float w = p.measureText(s);
        if (w > max) {
            size = Math.max(min, size * max / w);
            p.setTextSize(size);
            if (p.measureText(s) > max) {
                int n = p.breakText(s, true, max - p.measureText("…"), null);
                s = s.substring(0, n).trim() + "…";
            }
        }
        text(c, s, x, y, size, color, align, f);
    }

    private void box(Canvas c, float x, float y, float w, float h, int color) {
        p.setColor(color);
        r.set(x, y, x + w, y + h);
        c.drawRoundRect(r, 5, 5, p);
    }

    private void hit(int id, float x, float y, float w, float h) {
        hitId[hits] = id;
        hitBox[hits++].set(x, y, x + w, y + h);
    }

    private static int levelColor(int level) { return level == 2 ? RED : level == 1 ? AMBER : TEXT; }

    private void tile(Canvas c, String label, String value, String suffix, int level, float x, float y, float w, float h) {
        box(c, x, y, w, h, level == 2 ? 0xFF3A0F0C : PANEL);
        text(c, label, x + 12, y + 24, 17, level > 0 ? levelColor(level) : DIM, Paint.Align.LEFT, plain);
        float size = Math.min(44, h * 0.48f);
        p.setTypeface(plain);
        p.setTextSize(18);
        float sw = suffix.length() == 0 ? 0 : p.measureText(suffix) + 5;
        p.setTypeface(bold);
        p.setTextSize(size);
        float vw = p.measureText(value);
        if (vw > w - 24 - sw) {
            size *= (w - 24 - sw) / vw;
            vw = w - 24 - sw;
        }
        text(c, value, x + 12, y + h - 14, size, levelColor(level), Paint.Align.LEFT, bold);
        if (sw > 0) text(c, suffix, x + 12 + vw + 5, y + h - 14, 18, DIM, Paint.Align.LEFT, plain);
    }

    private void button(Canvas c, int id, String label, float x, float y, float w, float h, boolean strong) {
        boolean down = pressed == id;
        box(c, x, y, w, h, strong ? (down ? 0xFFBFFFF0 : GLOW) : down ? 0xFF24413D : 0xFF152927);
        fit(c, label, x + w / 2, y + h / 2 + 8, 23, 14, w - 16, strong ? BG : TEXT, Paint.Align.CENTER, bold);
        hit(id, x, y, w, h);
    }

    private void status(Canvas c) {
        text(c, m.clock, 16, 28, 23, TEXT, Paint.Align.LEFT, bold);
        if (m.page == Model.RADIO || m.page == Model.MUSIC) return;
        String s = m.demo ? "DEMO, NOT REAL READINGS" : "PLUG: " + m.link;
        text(c, s, W - 16, 27, 18, m.demo ? AMBER : m.link.equals("OBD2") ? GLOW : DIM, Paint.Align.RIGHT, plain);
    }

    private void nav(Canvas c) {
        float w = W / TABS.length, y = H - 60;
        p.setColor(0xFF091211);
        c.drawRect(0, y, W, H, p);
        for (int i = 0; i < TABS.length; i++) {
            boolean on = i == m.page;
            if (on) {
                p.setColor(GLOW);
                c.drawRect(i * w + 6, y, (i + 1) * w - 6, y + 4, p);
            }
            fit(c, TABS[i], (i + 0.5f) * w, y + 39, 21, 13, w - 8, on ? GLOW : DIM, Paint.Align.CENTER, bold);
            if (i == Model.MENU && m.updateReady) {
                p.setColor(AMBER);
                c.drawCircle((i + 1) * w - 12, y + 14, 6, p);
            }
            hit(NAV + i, i * w, y - 4, w, 64);
        }
    }

    private void makeBars(float w, float h) {
        if (w == barsW && h == barsH) return;
        barsW = w;
        barsH = h;
        float t = w * 0.17f, g = t * 0.12f, e = t / 2, mid = h / 2;
        across(bars[0], e, w - e, e, e, g);
        down(bars[1], w - e, e, mid, e, g);
        down(bars[2], w - e, mid, h - e, e, g);
        across(bars[3], e, w - e, h - e, e, g);
        down(bars[4], e, mid, h - e, e, g);
        down(bars[5], e, e, mid, e, g);
        across(bars[6], e, w - e, mid, e, g);
    }

    private static void across(Path q, float a, float b, float y, float e, float g) {
        q.reset();
        q.moveTo(a + g, y);
        q.lineTo(a + e + g, y - e);
        q.lineTo(b - e - g, y - e);
        q.lineTo(b - g, y);
        q.lineTo(b - e - g, y + e);
        q.lineTo(a + e + g, y + e);
        q.close();
    }

    private static void down(Path q, float x, float a, float b, float e, float g) {
        q.reset();
        q.moveTo(x, a + g);
        q.lineTo(x + e, a + e + g);
        q.lineTo(x + e, b - e - g);
        q.lineTo(x, b - g);
        q.lineTo(x - e, b - e - g);
        q.lineTo(x - e, a + e + g);
        q.close();
    }

    /** Three big digits. Unlit bars stay faintly visible, as on a real display. */
    private void digits(Canvas c, int value, float x, float y, float w, float h, int color) {
        float gap = w * 0.09f, dw = (w - gap * 2) / 3;
        makeBars(dw, h);
        for (int i = 0; i < 3; i++) {
            int place = i == 0 ? 100 : i == 1 ? 10 : 1;
            int lit = value < 0 ? 0x40 : value < place && i < 2 ? 0 : DIGITS[value / place % 10];
            c.save();
            c.translate(x + i * (dw + gap), y);
            for (int b = 0; b < 7; b++) {
                p.setColor((lit >> b & 1) != 0 ? color : GHOST);
                c.drawPath(bars[b], p);
            }
            c.restore();
        }
    }

    private static String whole(float v) { return Float.isNaN(v) ? "--" : Integer.toString(Math.round(v)); }

    private static String tenth(double v) {
        if (Double.isNaN(v)) return "--";
        long t = Math.round(v * 10);
        return (t < 0 ? "-" : "") + Math.abs(t) / 10 + "." + Math.abs(t) % 10;
    }

    static String compass(float d) {
        String[] n = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        return Float.isNaN(d) ? "--" : n[Math.round(((d % 360) + 360) % 360 / 45) % 8];
    }

    private static String clock(long sec) {
        String t = (sec / 60 % 60 < 10 && sec >= 3600 ? "0" : "") + sec / 60 % 60 + ":" + (sec % 60 < 10 ? "0" : "") + sec % 60;
        return sec >= 3600 ? sec / 3600 + ":" + t : t;
    }

    // Screens

    private void drive(Canvas c, boolean wide) {
        revs(c, 16, 46, W - 32, wide ? 50 : 62);
        float top = wide ? 142 : 172;
        float dx = 24, dw = wide ? W * 0.5f - 36 : W - 48, dh = wide ? H - 60 - top - 52 : 210;
        int v = Float.isNaN(m.kmh) ? -1 : Math.min(999, Math.round(m.speed(m.kmh)));
        digits(c, v, dx, top, dw, dh, m.speeding() ? AMBER : GLOW);
        float ly = top + dh + 34;
        text(c, m.mph ? "mph" : "km/h", dx, ly, 27, TEXT, Paint.Align.LEFT, bold);
        String src = Float.isNaN(m.kmh) ? "Waiting for GPS or plug" : m.speeding() ? "Over " + m.alertAt
                : m.source.equals("GPS") ? "from GPS" : m.source.equals("OBD") ? "from car" : "";
        text(c, src, dx + dw, ly, 20, m.speeding() ? AMBER : DIM, Paint.Align.RIGHT, plain);
        float gx = wide ? W * 0.5f + 12 : 16, gy = wide ? 142 : ly + 22;
        float gw = W - gx - 16, gh = H - 72 - gy;
        float tw = (gw - 10) / 2, th = (gh - 20) / 3;
        tile(c, "REVS", whole(m.rpm), "rpm", m.rpm >= m.redline ? 2 : 0, gx, gy, tw, th);
        tile(c, "COOLANT", whole(m.coolant), "°C", m.coolantLevel(), gx + tw + 10, gy, tw, th);
        tile(c, "BATTERY", tenth(m.volts), "V", m.voltsLevel(), gx, gy + th + 10, tw, th);
        tile(c, "ENGINE LOAD", whole(m.load), "%", 0, gx + tw + 10, gy + th + 10, tw, th);
        // Cars of this age often don't report fuel level.
        if (Float.isNaN(m.fuel) && !Float.isNaN(m.intake))
            tile(c, "AIR INTAKE", whole(m.intake), "°C", 0, gx, gy + 2 * th + 20, tw, th);
        else tile(c, "FUEL", whole(m.fuel), "%", m.fuel < 10 ? 1 : 0, gx, gy + 2 * th + 20, tw, th);
        tile(c, "HEADING", compass(m.heading), "", 0, gx + tw + 10, gy + 2 * th + 20, tw, th);
    }

    private void revs(Canvas c, float x, float y, float w, float h) {
        int max = m.redline + 1000, n = 48;
        float step = w / n;
        for (int i = 0; i < n; i++) {
            float at = (i + 0.5f) * max / n;
            boolean red = at >= m.redline, lit = m.rpm >= at;
            p.setColor(lit ? (red ? RED : at >= m.redline * 0.85f ? AMBER : GLOW) : red ? 0xFF35110E : GHOST);
            float k = 0.55f + 0.45f * i / n;  // the bar grows taller towards the red line
            c.drawRect(x + i * step, y + h * (1 - k), x + (i + 1) * step - 3, y + h, p);
        }
        for (int k = 0; k * 1000 <= max; k++) {
            float tx = x + w * k * 1000 / max;
            text(c, Integer.toString(k), tx, y + h + 23, 18, k * 1000 >= m.redline ? RED : DIM,
                    k == 0 ? Paint.Align.LEFT : k * 1000 == max ? Paint.Align.RIGHT : Paint.Align.CENTER, plain);
        }
    }

    private void radio(Canvas c, boolean wide) {
        fit(c, m.station, 16, 88, 42, 26, W - 32, TEXT, Paint.Align.LEFT, bold);
        fit(c, m.radioOn || m.radioState.length() > 0 ? m.radioState : "Pick a station", 16, 120, 23, 16, W - 32,
                m.radioState.equals("Playing") ? GLOW : m.radioOn ? AMBER : DIM, Paint.Align.LEFT, plain);
        int cols = wide ? 4 : 2, rows = 8 / cols;
        float bottom = H - 60 - 12 - (wide ? 74 : 90), top = 138;
        float w = (W - 32 - 10 * (cols - 1)) / cols, h = (bottom - 12 - top - 10 * (rows - 1)) / rows;
        for (int i = 0; i < m.stations.length; i++) {
            float x = 16 + i % cols * (w + 10), y = top + i / cols * (h + 10);
            button(c, PRESET + i, m.stations[i], x, y, w, h, false);
            if (i != m.preset) continue;
            p.setColor(m.radioOn ? GLOW : DIM);
            c.drawRect(x + 8, y + h - 9, x + w - 8, y + h - 4, p);
        }
        int n = m.fm ? 3 : 2;
        float bw = (W - 32 - 10 * (n - 1)) / n, bh = H - 72 - bottom;
        button(c, RADIO_PLAY, m.radioOn ? "STOP" : "PLAY", 16, bottom, bw, bh, true);
        button(c, FIND, "FIND A STATION", 26 + bw, bottom, bw, bh, false);
        if (m.fm) button(c, FM, "FM RADIO", 36 + 2 * bw, bottom, bw, bh, false);
    }

    private void music(Canvas c, boolean wide) {
        float y = wide ? 104 : 190;
        if (m.songCount == 0) {
            text(c, "No songs on the phone yet", 24, y, 34, TEXT, Paint.Align.LEFT, bold);
            text(c, "Copy MP3s to a folder called Music", 24, y + 42, 23, DIM, Paint.Align.LEFT, plain);
            text(c, "on the phone or its memory card.", 24, y + 72, 23, DIM, Paint.Align.LEFT, plain);
        } else {
            fit(c, m.song, 24, y, 44, 30, W - 48, TEXT, Paint.Align.LEFT, bold);
            fit(c, m.artist, 24, y + 38, 25, 18, W - 48, DIM, Paint.Align.LEFT, plain);
            float by = y + 72;
            p.setColor(GHOST);
            c.drawRect(24, by, W - 24, by + 10, p);
            p.setColor(GLOW);
            if (m.songLen > 0) c.drawRect(24, by, 24 + (W - 48) * Math.min(1f, m.songPos / (float) m.songLen), by + 10, p);
            text(c, clock(m.songPos / 1000), 24, by + 36, 20, DIM, Paint.Align.LEFT, plain);
            text(c, clock(m.songLen / 1000), W - 24, by + 36, 20, DIM, Paint.Align.RIGHT, plain);
        }
        float py = wide ? 232 : 390, ph = wide ? 100 : 120, w = (W - 56) / 3;
        button(c, PREV, "BACK", 16, py, w, ph, false);
        button(c, PLAY, m.playing ? "PAUSE" : "PLAY", 28 + w, py, w, ph, true);
        button(c, NEXT, "NEXT", 40 + 2 * w, py, w, ph, false);
        float sy = py + ph + 12, sh = wide ? 60 : 80, sw = (W - 44) / 2;
        button(c, SHUFFLE, m.shuffle ? "SHUFFLE ON" : "SHUFFLE OFF", 16, sy, sw, sh, false);
        button(c, SONGS, "ALL SONGS (" + m.songCount + ")", 28 + sw, sy, sw, sh, false);
    }

    private void gforce(Canvas c, boolean wide) {
        float cx = wide ? 220 : W / 2, cy = wide ? 230 : 260, rad = wide ? 158 : 190;
        p.setStyle(Paint.Style.STROKE);
        for (int i = 1; i <= 3; i++) {
            p.setStrokeWidth(i == 3 ? 3 : 1.5f);
            p.setColor(i == 3 ? 0xFF2F5C55 : 0xFF1C3835);
            c.drawCircle(cx, cy, rad * i / 3, p);
        }
        c.drawLine(cx - rad, cy, cx + rad, cy, p);
        c.drawLine(cx, cy - rad, cx, cy + rad, p);
        p.setStyle(Paint.Style.FILL);
        text(c, "BRAKING", cx + 8, cy - rad + 40, 16, DIM, Paint.Align.LEFT, plain);
        text(c, "SPEEDING UP", cx + 8, cy + rad - 30, 16, DIM, Paint.Align.LEFT, plain);
        float g = (float) Math.sqrt(m.gForward * m.gForward + m.gRight * m.gRight);
        if (m.gReady) {
            // The dot goes where your body is pushed. The outer ring is 0.9 g.
            float k = rad / 0.9f * (g > 0.9f ? 0.9f / g : 1);
            p.setColor(GLOW);
            c.drawCircle(cx - m.gRight * k, cy + m.gForward * k, 15, p);
        }
        float x = wide ? 430 : 16, y = wide ? 54 : 476, w = wide ? W - 446 : (W - 42) / 2, h = wide ? 92 : 100;
        tile(c, "NOW", m.gReady ? hundredth(g) : "--", "g", 0, x, y, w, h);
        tile(c, "HIGHEST", m.gReady ? hundredth(m.gPeak) : "--", "g", 0, wide ? x : x + w + 10, wide ? y + 102 : y, w, h);
        float ty = wide ? y + 226 : y + 128, bw = wide ? w : W - 32;
        fit(c, m.gReady ? "Mount the phone, park on level" : "Keep the car still for a moment", x, ty, 19, 14, bw, DIM, Paint.Align.LEFT, plain);
        fit(c, m.gReady ? "ground, then press Set zero." : "while it finds level.", x, ty + 24, 19, 14, bw, DIM, Paint.Align.LEFT, plain);
        button(c, G_ZERO, "SET ZERO", x, ty + 38, bw, 62, false);
    }

    private static String hundredth(float v) {
        int t = Math.round(Math.abs(v) * 100);
        return t / 100 + "." + (t % 100 < 10 ? "0" : "") + t % 100;
    }

    private void trip(Canvas c, boolean wide) {
        int cols = wide ? 3 : 2, rows = 6 / cols;
        float top = 50, w = (W - 32 - 10 * (cols - 1)) / cols, h = (H - 60 - top - 86) / rows - 10;
        String u = m.mph ? "mph" : "km/h";
        for (int i = 0; i < 6; i++) {
            float x = 16 + i % cols * (w + 10), y = top + i / cols * (h + 10);
            switch (i) {
                case 0: tile(c, "DISTANCE", tenth(m.speed((float) m.trip.km)), m.mph ? "miles" : "km", 0, x, y, w, h); break;
                case 1: tile(c, "TIME MOVING", clock((long) m.trip.movingSec), "", 0, x, y, w, h); break;
                case 2: tile(c, "AVERAGE MOVING", whole(m.speed(m.trip.average())), u, 0, x, y, w, h); break;
                case 3: tile(c, "TOP SPEED", whole(m.speed(m.trip.maxKmh)), u, 0, x, y, w, h); break;
                case 4: tile(c, "HEIGHT", whole(m.altitude), "m", 0, x, y, w, h); break;
                default: tile(c, "GPS WITHIN", whole(m.gpsAccuracy), "m", 0, x, y, w, h);
            }
        }
        button(c, TRIP_RESET, m.resetArmed ? "TAP AGAIN TO RESET" : "RESET TRIP", 16, H - 60 - 78, W - 32, 66, m.resetArmed);
    }

    private void codes(Canvas c, boolean wide) {
        fit(c, m.codeState, 16, 84, 32, 20, W - 32, TEXT, Paint.Align.LEFT, bold);
        int n = m.stored.size() + m.pending.size(), max = wide ? 5 : 11;
        for (int i = 0; i < Math.min(n, max); i++) {
            boolean s = i < m.stored.size();
            String code = s ? m.stored.get(i) : m.pending.get(i - m.stored.size());
            float y = 126 + i * 42;
            if (i == max - 1 && n > max) {
                text(c, "and " + (n - i) + " more", 16, y, 23, DIM, Paint.Align.LEFT, plain);
                break;
            }
            text(c, code, 16, y, 27, s ? RED : AMBER, Paint.Align.LEFT, bold);
            fit(c, (s ? "" : "Pending: ") + Obd.describe(code), 110, y, 22, 15, W - 126, TEXT, Paint.Align.LEFT, plain);
        }
        if (n == 0) {
            fit(c, "Read asks the car for engine fault codes.", 16, 128, 22, 15, W - 32, DIM, Paint.Align.LEFT, plain);
            fit(c, "Clear wipes them and resets the car's emissions self-checks.", 16, 160, 22, 15, W - 32, DIM, Paint.Align.LEFT, plain);
        }
        float w = (W - 44) / 2, y = H - 60 - 78;
        button(c, CODES_READ, "READ CODES", 16, y, w, 66, true);
        button(c, CODES_CLEAR, m.clearArmed ? "TAP AGAIN TO CLEAR" : "CLEAR CODES", 28 + w, y, w, 66, false);
    }

    private void menu(Canvas c, boolean wide) {
        int cols = wide ? 4 : 2, rows = wide ? 3 : 6;
        float top = 50, w = (W - 32 - 10 * (cols - 1)) / cols, h = (H - 72 - top - 10 * (rows - 1)) / rows;
        for (int i = 0; i < 12; i++) {
            float x = 16 + i % cols * (w + 10), y = top + i / cols * (h + 10);
            String a, b;
            switch (i) {
                case 0: a = "OBD2 PLUG"; b = m.plug; break;
                case 1: a = "DEMO"; b = m.demo ? "On" : "Off"; break;
                case 2: a = "SPEED IN"; b = m.mph ? "mph" : "km/h"; break;
                case 3: a = "RED LINE"; b = m.redline + " rpm"; break;
                case 4: a = "SPEED ALERT"; b = m.alertAt == 0 ? "Off" : m.alertAt + (m.mph ? " mph" : " km/h"); break;
                case 5: a = "SCREEN"; b = m.night ? "Night" : "Day"; break;
                case 6: a = "PHONE MOUNT"; b = m.mount; break;
                case 7: a = "OTHER APPS"; b = "Open"; break;
                case 8: a = "UPDATE, NOW " + m.version; b = m.update; break;
                case 9: a = "WI-FI"; b = m.wifi; break;
                case 10: a = "BLUETOOTH DATA"; b = m.phone; break;
                default: a = "START-UP SCREEN"; b = m.home ? "Dash" : "Set to Dash";
            }
            box(c, x, y, w, h, pressed == PLUG + i ? 0xFF24413D : 0xFF152927);
            fit(c, a, x + 14, y + 30, 17, 13, w - 24, DIM, Paint.Align.LEFT, plain);
            fit(c, b, x + 14, y + h - 20, 32, 16, w - 24, (i == 8 && m.updateReady) || (i == 11 && !m.home) ? AMBER : TEXT, Paint.Align.LEFT, bold);
            hit(PLUG + i, x, y, w, h);
        }
    }

    private int find(float x, float y) {
        for (int i = hits - 1; i >= 0; i--) if (hitBox[i].contains(x / unit, y / unit)) return hitId[i];
        return -1;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int id = find(e.getX(), e.getY());
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressed = id;
                break;
            case MotionEvent.ACTION_UP:
                if (id >= 0 && id == pressed) {
                    performClick();
                    actions.tap(id);
                }
                pressed = -1;
                break;
            case MotionEvent.ACTION_CANCEL:
                pressed = -1;
                break;
            default:
                return true;
        }
        invalidate();
        return true;
    }
}
