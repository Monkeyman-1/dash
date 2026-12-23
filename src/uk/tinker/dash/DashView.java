package uk.tinker.dash;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Draws every screen. This phone's screen washes out subtle shades when seen from the side, so things to read or
 * press are dark on cream cards, and the cards sit on plain black.
 */
final class DashView extends View {
    interface Actions { void tap(int id); }

    static final int NAV = 0, TABS = 5;
    static final int CODES_READ = 22, CODES_CLEAR = 23, OLDER = 25, NEWER = 26, MAP = 27, DELETE = 28, RESCAN = 29,
            PREV = 30, PLAY = 31, NEXT = 32, SHUFFLE = 33, SONGS = 34,
            PLUG = 40, DEMO = 41, UNITS = 42, REDLINE = 43, ALERT = 44, NIGHT = 45, MOUNT = 46, APPS = 47, UPDATE = 48, WIFI = 49,
            PHONE = 50, HOME = 51, SHIFT = 52, ENGINE = 53, STYLE = 54, CHECK = 55, PRESET = 60, RADIO_PLAY = 70, FIND = 71, FM = 72, LOOK = 80, FAULT = 90;
    private static final String[] NAMES = {"Drive", "Radio", "Music", "Drives", "Menu"};
    private static final int AMBER = 0xFFFFA800, ON_AMBER = 0xFF140D06, RED = 0xFFFF4030, DEEP_RED = 0xFFC41E10;

    // These come from the style, and change between day and night.
    private Style style = Style.ALL[0];
    private int back, text, soft, card, ink, inkSoft, edge, unlit, accent, onAccent;
    private Typeface bold, plain;

    private final SimpleDateFormat day = new SimpleDateFormat("EEEE d MMMM", Locale.UK), hour = new SimpleDateFormat("HH:mm", Locale.UK);
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path path = new Path();
    private final Icons icons = new Icons();
    private final Typeface[] faces = new Typeface[Style.ALL.length * 2];
    private final RectF[] hitBox = new RectF[24];
    private final int[] hitId = new int[24];
    private int hits;
    private final Actions actions;
    private Model m = new Model();
    private boolean wide;
    /** The part of the screen beside or above the tabs. */
    private float unit = 1, W, H, x0, y0, x1, y1;
    private int pressed = -1;

    DashView(Context c, Actions a) {
        super(c);
        actions = a;
        for (int i = 0; i < Style.ALL.length; i++) {
            faces[i * 2] = face(c, Style.ALL[i].font + "-bold.ttf", Typeface.BOLD);
            faces[i * 2 + 1] = face(c, Style.ALL[i].font + "-plain.ttf", Typeface.NORMAL);
        }
        for (int i = 0; i < hitBox.length; i++) hitBox[i] = new RectF();
    }

    private static Typeface face(Context c, String file, int style) {
        try {
            return Typeface.createFromAsset(Running.assets(c), file);
        } catch (RuntimeException e) {
            return Typeface.create("sans-serif", style);
        } catch (IOException e) {
            return Typeface.create("sans-serif", style);
        }
    }

    void show(Model model) {
        m = model;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        wide = getWidth() > getHeight();
        unit = Math.min(getWidth() / (wide ? 800f : 480f), getHeight() / (wide ? 480f : 800f));
        W = getWidth() / unit;
        H = getHeight() / unit;
        x0 = wide ? 112 : 14;
        y0 = wide ? 14 : 52;
        x1 = W - 14;
        y1 = wide ? H - 14 : H - 102;
        wear(m.style);
        hits = 0;
        c.save();
        c.scale(unit, unit);
        c.drawColor(back);
        if (m.flash && m.page == Model.DRIVE) shiftUp(c);
        else {
            switch (m.page) {
                case Model.RADIO: radio(c); break;
                case Model.MUSIC: music(c); break;
                case Model.DRIVES: drives(c); break;
                case Model.MENU: menu(c); break;
                case Model.ENGINE: engine(c); break;
                case Model.STYLE: styles(c); break;
                case Model.FAULT: fault(c); break;
                case Model.CHECK: check(c); break;
                default: drive(c);
            }
            tabs(c);
        }
        c.restore();
    }

    /** Puts on the colours and lettering of a style. */
    private void wear(int i) {
        style = Style.ALL[i];
        bold = faces[i * 2];
        plain = faces[i * 2 + 1];
        accent = style.accent;
        onAccent = style.onAccent;
        back = m.night ? 0xFF000000 : style.back;
        text = m.night ? style.dim : style.card;
        soft = Style.mix(text, back, m.night ? 0.25f : 0.14f);
        card = m.night ? Style.mix(0xFF000000, style.dim, 0.14f) : style.card;
        ink = m.night ? style.dim : style.ink;
        inkSoft = Style.mix(ink, card, m.night ? 0.25f : 0.32f);
        edge = m.night ? Style.mix(0xFF000000, style.dim, 0.5f) : card;
        unlit = Style.mix(back, text, m.night ? 0.2f : 0.27f);
    }

    // Shared parts

    private void text(Canvas c, String s, float x, float y, float size, int color, Paint.Align align, Typeface f) {
        p.setTypeface(f);
        p.setTextSize(size);
        p.setTextAlign(align);
        p.setColor(color);
        c.drawText(s, x, y, p);
    }

    /** Text that shrinks, then gets cut short, so it never runs past its space. Returns its width. */
    private float fit(Canvas c, String s, float x, float y, float size, float min, float max, int color, Paint.Align align, Typeface f) {
        p.setTypeface(f);
        p.setTextSize(size);
        float w = p.measureText(s);
        if (w > max) {
            size = Math.max(min, size * max / w * 0.98f);
            p.setTextSize(size);
            if (p.measureText(s) > max) {
                int n = p.breakText(s, true, max - p.measureText("…"), null);
                s = s.substring(0, n).trim() + "…";
            }
            w = Math.min(max, p.measureText(s));
        }
        text(c, s, x, y, size, color, align, f);
        return w;
    }

    private void left(Canvas c, String s, float x, float y, float size, float max, int color, Typeface f) {
        fit(c, s, x, y, size, size * 0.65f, max, color, Paint.Align.LEFT, f);
    }

    private void block(Canvas c, float x, float y, float w, float h, int fill, int line) {
        float round = Math.min(style.corner, h / 2);
        r.set(x, y, x + w, y + h);
        p.setColor(line);
        c.drawRoundRect(r, round, round, p);
        if (line == fill) return;
        r.set(x + 2, y + 2, x + w - 2, y + h - 2);
        p.setColor(fill);
        round = Math.max(1, round - 2);
        c.drawRoundRect(r, round, round, p);
    }

    private void card(Canvas c, float x, float y, float w, float h) { block(c, x, y, w, h, card, edge); }

    private void hit(int id, float x, float y, float w, float h) {
        hitId[hits] = id;
        hitBox[hits++].set(x, y, x + w, y + h);
    }

    /** A card with a name and a reading. Level 1 is worth a look, 2 needs acting on. */
    private void reading(Canvas c, String name, String value, String suffix, int level, float x, float y, float w, float h) {
        int fill = level == 2 ? DEEP_RED : level == 1 ? AMBER : card;
        int main = level == 2 ? 0xFFFFFFFF : level == 1 ? ON_AMBER : ink;
        block(c, x, y, w, h, fill, level == 0 ? edge : fill);
        float size = Math.min(48, h * 0.42f), base = y + h - Math.max(14, h * 0.16f);
        left(c, name, x + 16, y + 14 + Math.min(22, h * 0.2f), 20, w - 28, level == 0 ? inkSoft : main, plain);
        p.setTypeface(plain);
        p.setTextSize(20);
        float room = w - 32 - (suffix.length() == 0 ? 0 : p.measureText(suffix) + 6);
        float vw = fit(c, value, x + 16, base, size, 16, room, main, Paint.Align.LEFT, bold);
        text(c, suffix, x + 16 + vw + 6, base, 20, level == 0 ? inkSoft : main, Paint.Align.LEFT, plain);
    }

    private void button(Canvas c, int id, int icon, String label, float x, float y, float w, float h, boolean strong) {
        boolean lit = strong || pressed == id;
        block(c, x, y, w, h, lit ? accent : card, lit ? accent : edge);
        int color = lit ? onAccent : ink;
        if (icon < 0) fit(c, label, x + w / 2, y + h / 2 + 8, 23, 15, w - 20, color, Paint.Align.CENTER, bold);
        else if (label.length() == 0) icons.draw(c, icon, x + w / 2, y + h / 2, Math.min(w, h) * 0.5f, color);
        else {
            icons.draw(c, icon, x + 30, y + h / 2, 28, color);
            left(c, label, x + 54, y + h / 2 + 8, 23, w - 66, color, bold);
        }
        hit(id, x, y, w, h);
    }

    private void tabs(Canvas c) {
        if (wide) text(c, m.clock, 50, 40, 27, text, Paint.Align.CENTER, bold);
        else text(c, m.clock, 16, 38, 27, text, Paint.Align.LEFT, bold);
        if (!wide && m.demo) text(c, "Demo", W - 16, 38, 22, accent, Paint.Align.RIGHT, bold);
        float w = wide ? 92 : W / TABS, h = wide ? (H - 58) / TABS : 92;
        for (int i = 0; i < TABS; i++) {
            float x = wide ? 4 : i * w, y = wide ? 54 + i * h : H - 94;
            boolean on = i == m.page || i == Model.MENU && m.page >= Model.ENGINE;
            if (on || pressed == NAV + i) {
                p.setColor(on ? accent : unlit);
                r.set(x + 4, y + 3, x + w - 4, y + h - 3);
                c.drawRoundRect(r, style.corner, style.corner, p);
            }
            int color = on ? onAccent : text;
            int icon = new int[]{Icons.DIAL, Icons.RADIO, Icons.NOTE, Icons.ROUTE, Icons.MENU}[i];
            icons.draw(c, icon, x + w / 2, y + h / 2 - 11, 32, color);
            text(c, NAMES[i], x + w / 2, y + h / 2 + 27, 18, color, Paint.Align.CENTER, bold);
            if (i == Model.MENU && m.updateReady) {
                spot(c, x + w - 20, y + 18, 10, on ? onAccent : back);
                spot(c, x + w - 20, y + 18, 8, on ? text : RED);
            }
            hit(NAV + i, x, y, w, h);
        }
    }

    private static String whole(float v) { return Float.isNaN(v) ? "--" : Integer.toString(Math.round(v)); }

    private static String tenth(double v) {
        if (Double.isNaN(v)) return "--";
        long t = Math.round(v * 10);
        return (t < 0 ? "-" : "") + Math.abs(t) / 10 + "." + Math.abs(t) % 10;
    }

    private static String clock(long sec) {
        String t = (sec / 60 % 60 < 10 && sec >= 3600 ? "0" : "") + sec / 60 % 60 + ":" + (sec % 60 < 10 ? "0" : "") + sec % 60;
        return sec >= 3600 ? sec / 3600 + ":" + t : t;
    }

    private void time(Canvas c, String name, double sec, float x, float y, float w, float h) {
        long min = (long) (sec / 60);
        if (min < 60) reading(c, name, Long.toString(min), "min", 0, x, y, w, h);
        else reading(c, name, min / 60 + ":" + (min % 60 < 10 ? "0" : "") + min % 60, "hours", 0, x, y, w, h);
    }

    // Drive

    /** The whole screen lights up, to be seen without looking at it. */
    private void shiftUp(Canvas c) {
        c.drawColor(accent);
        text(c, "Change up", W / 2, H / 2 + 30, wide ? 150 : 88, onAccent, Paint.Align.CENTER, bold);
    }

    private void drive(Canvas c) {
        boolean revs = m.hasRevs();
        dial(c, wide ? 336 : W / 2, wide ? 240 : 272, wide ? 200 : style.kind == Style.NEEDLE ? 190 : 198, revs);
        String u = m.mph ? "miles" : "km";
        if (wide) {
            float x = 578, w = x1 - x, h = (y1 - y0 - 24) / 3;
            if (revs) {
                engineReading(c, true, x, y0, w, h);
                engineReading(c, false, x, y0 + h + 12, w, h);
            } else {
                reading(c, "This drive", tenth(m.speed((float) m.trip.km)), u, 0, x, y0, w, h);
                time(c, "Time moving", m.trip.movingSec, x, y0 + h + 12, w, h);
            }
            playing(c, x, y0 + 2 * h + 24, w, h);
            return;
        }
        float w = (x1 - x0 - 12) / 2, h = 104, y = 484;
        if (revs) {
            engineReading(c, true, x0, y, w, h);
            engineReading(c, false, x0 + w + 12, y, w, h);
        } else {
            reading(c, "This drive", tenth(m.speed((float) m.trip.km)), u, 0, x0, y, w, h);
            time(c, "Time moving", m.trip.movingSec, x0 + w + 12, y, w, h);
        }
        playing(c, x0, y + h + 12, x1 - x0, y1 - y - h - 12);
    }

    /** A round dial like the ones in the car, with the speed in the middle. It shows revs when the car sends them, or speed. */
    private void dial(Canvas c, float cx, float cy, float rad, boolean revs) {
        float top = revs ? m.redline + 1000 : m.mph ? 100 : 160;
        float at = revs ? m.rpm : m.speed(m.kmh);
        boolean hot = revs ? m.rpm >= m.redline : m.speeding(), known = !Float.isNaN(m.kmh);
        boolean needle = style.kind == Style.NEEDLE;
        scale(c, cx, cy, rad, at / top, top, revs ? 1000 : 20, revs ? m.redline : Float.MAX_VALUE, hot);
        // A dial with a needle has the number on a solid middle, so the needle never crosses it.
        int over = needle ? hubInk() : text, main = !known ? needle ? over : soft : m.speeding() ? needle && dark(over) ? DEEP_RED : RED : over;
        fit(c, known ? whole(m.speed(m.kmh)) : "--", cx, cy + (needle ? 32 : 40), needle ? 112 : 138, 50, needle ? 164 : 218, main,
                Paint.Align.CENTER, bold);
        text(c, m.mph ? "mph" : "km/h", cx, cy + (needle ? 62 : 74), needle ? 23 : 26, needle ? over : soft, Paint.Align.CENTER, plain);
        float y = cy + rad * (needle ? 0.68f : 0.72f);
        int on = needle ? marks() : text, warm = needle && dark(on) ? DEEP_RED : RED;
        String note = m.demo && wide ? "Demo" : m.speeding() ? "Over " + m.alertAt : !known ? "Finding GPS" : m.recording ? "Saving drive" : "";
        if (revs) {
            text(c, Math.round(m.rpm / 10) * 10 + " rpm", cx, y, needle ? 28 : 32, hot ? warm : on, Paint.Align.CENTER, bold);
            y += needle ? 28 : 34;
        }
        text(c, note, cx, y, needle ? 21 : 24, m.speeding() ? warm : on, Paint.Align.CENTER, bold);
    }

    private static boolean dark(int color) { return (color >> 8 & 255) < 110; }

    private int face() { return m.night ? card : style.face; }

    private int marks() { return m.night ? text : style.marks; }

    private int hubInk() { return m.night ? text : style.hubInk; }

    /** The dial without its writing. part is how far round to go, and red is where the marks turn red. */
    private void scale(Canvas c, float cx, float cy, float rad, float part, float top, float step, float red, boolean hot) {
        part = part > 0 ? Math.min(1, part) : 0;
        boolean needle = style.kind == Style.NEEDLE;
        int mark = needle ? marks() : text, redMark = needle && dark(mark) ? DEEP_RED : RED;
        float outer = rad - 22;
        switch (style.kind) {
            case Style.NEEDLE:
                spot(c, cx, cy, rad + 15, m.night ? edge : style.rim);
                spot(c, cx, cy, rad + 6, face());
                if (red < top) ring(c, cx, cy, rad - 5, red / top, 1, 14, redMark);
                outer = rad - 2;
                break;
            case Style.BLOCKS:
                for (int i = 0; i < 30; i++) {
                    float a = i / 30f;
                    boolean hotPart = a * top >= red, lit = part > a;
                    // The blocks grow towards the top end.
                    float thick = 20 + 18 * a;
                    ring(c, cx, cy, rad + 15 - thick / 2, a, a + 0.026f, thick, lit ? hot || hotPart ? RED : accent : hotPart ? DEEP_RED : unlit);
                }
                break;
            case Style.DOTS:
                for (int i = 0; i <= 36; i++) {
                    float a = i / 36f;
                    double t = Math.toRadians(140 + 260 * a);
                    boolean hotPart = a * top >= red, lit = part > 0 && part >= a;
                    // Pink warms to yellow on the way round.
                    int color = lit ? hot || hotPart ? RED : Style.mix(accent, 0xFFFFE14D, a) : hotPart ? DEEP_RED : unlit;
                    spot(c, cx + (float) Math.cos(t) * rad, cy + (float) Math.sin(t) * rad, lit ? 13 : 8, color);
                }
                break;
            default:
                ring(c, cx, cy, rad, 0, 1, 30, unlit);
                if (red < top) ring(c, cx, cy, rad, red / top, 1, 30, DEEP_RED);
                if (part > 0) ring(c, cx, cy, rad, 0, part, 30, hot ? RED : accent);
        }
        p.setStrokeCap(Paint.Cap.BUTT);
        for (float v = 0; v <= top; v += step / 2) {
            double a = Math.toRadians(140 + 260 * v / top);
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
            boolean main = v % step == 0;
            float inner = outer - (main ? 16 : 9);
            p.setColor(v >= red ? redMark : mark);
            p.setStrokeWidth(main ? 5 : 3);
            c.drawLine(cx + cos * outer, cy + sin * outer, cx + cos * inner, cy + sin * inner, p);
            if (main) text(c, Integer.toString(Math.round(step == 1000 ? v / 1000 : v)), cx + cos * (outer - 38), cy + sin * (outer - 38) + 9, 27,
                    v >= red ? redMark : mark, Paint.Align.CENTER, bold);
        }
        if (!needle) return;
        double a = Math.toRadians(140 + 260 * part);
        float cos = (float) Math.cos(a), sin = (float) Math.sin(a), wide = 9, tip = rad - 8;
        path.reset();
        path.moveTo(cx - sin * wide, cy + cos * wide);
        path.lineTo(cx + cos * tip - sin * 2, cy + sin * tip + cos * 2);
        path.lineTo(cx + cos * tip + sin * 2, cy + sin * tip - cos * 2);
        path.lineTo(cx + sin * wide, cy - cos * wide);
        path.close();
        p.setColor(0xFFF0281A);
        c.drawPath(path, p);
        spot(c, cx, cy, 101, m.night ? edge : style.rim);
        spot(c, cx, cy, 96, m.night ? 0xFF000000 : style.hub);
    }

    private void ring(Canvas c, float cx, float cy, float rad, float from, float to, float thick, int color) {
        r.set(cx - rad, cy - rad, cx + rad, cy + rad);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeCap(Paint.Cap.BUTT);
        p.setStrokeWidth(thick);
        p.setColor(color);
        c.drawArc(r, 140 + 260 * from, 260 * (to - from), false, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** Says what the reading means, with the number after it for anyone who wants it. */
    private void engineReading(Canvas c, boolean temp, float x, float y, float w, float h) {
        Health a = m.health;
        String value = temp ? a.temp : a.battery;
        String number = value.equals("--") ? "" : temp ? whole(m.coolant) + "°C" : tenth(m.volts) + "V";
        int level = temp ? a.tempLevel : a.batteryLevel;
        int fill = level == 2 ? DEEP_RED : level == 1 ? AMBER : card, main = level == 2 ? 0xFFFFFFFF : level == 1 ? ON_AMBER : ink;
        block(c, x, y, w, h, fill, level == 0 ? edge : fill);
        int second = level == 0 ? inkSoft : main;
        float line = y + 14 + Math.min(22, h * 0.2f);
        left(c, temp ? "Engine" : "Battery", x + 16, line, 20, w * 0.5f, second, plain);
        text(c, number, x + w - 16, line, 20, second, Paint.Align.RIGHT, plain);
        fit(c, value, x + 16, y + h - Math.max(16, h * 0.2f), 38, 18, w - 32, main, Paint.Align.LEFT, bold);
    }

    /** One thing worth acting on, in words. It takes the place of what is playing. */
    private void advice(Canvas c, float x, float y, float w, float h) {
        int fill = m.adviceLevel == 2 ? DEEP_RED : AMBER, main = m.adviceLevel == 2 ? 0xFFFFFFFF : ON_AMBER;
        block(c, x, y, w, h, fill, fill);
        icons.draw(c, Icons.WARN, x + 30, y + 30, 32, main);
        if (wide) wrap(c, m.advice, x + 16, y + 68, 21, 23, w - 28, main, bold);
        else wrap(c, m.advice, x + 60, y + 38, 24, 29, w - 76, main, bold);
        hit(ENGINE, x, y, w, h);
    }

    /** Runs text over as many lines as it needs. Returns where the next line would go. */
    private float wrap(Canvas c, String s, float x, float y, float size, float step, float max, int color, Typeface f) {
        p.setTypeface(f);
        p.setTextSize(size);
        String line = "";
        for (String word : s.split(" ")) {
            String more = line.length() == 0 ? word : line + " " + word;
            if (p.measureText(more) > max && line.length() > 0) {
                text(c, line, x, y, size, color, Paint.Align.LEFT, f);
                y += step;
                more = word;
            }
            line = more;
        }
        text(c, line, x, y, size, color, Paint.Align.LEFT, f);
        return y + step;
    }

    /** What is on, with one button to start or stop it. */
    private void playing(Canvas c, float x, float y, float w, float h) {
        if (m.advice.length() > 0) {
            advice(c, x, y, w, h);
            return;
        }
        boolean music = m.playing;
        int id = music ? PLAY : RADIO_PLAY;
        boolean on = music || m.radioOn;
        card(c, x, y, w, h);
        float size = Math.min(64, h - 28), bx = x + w - size / 2 - 14, by = wide ? y + h - size / 2 - 12 : y + h / 2;
        float room = wide ? w - 32 : w - size - 46;
        left(c, music ? "Music" : "Radio", x + 16, y + 34, 20, room, inkSoft, plain);
        left(c, music ? m.song : m.station, x + 16, y + 62, 24, room, ink, bold);
        if (on || m.radioState.length() > 0)
            left(c, music ? m.artist : m.radioState, x + 16, wide ? y + h - 20 : y + 88, 18, w - size - 46, inkSoft, plain);
        p.setColor(accent);
        c.drawCircle(bx, by, size / 2, p);
        icons.draw(c, !on ? Icons.PLAY : music ? Icons.PAUSE : Icons.STOP, bx, by, size * 0.5f, onAccent);
        hit(id, x, y, w, h);
    }

    // Radio and music

    private void radio(Canvas c) {
        float w = x1 - x0, h = wide ? 104 : 120;
        block(c, x0, y0, w, h, accent, accent);
        float rad = h / 2 - 16, bx = x1 - rad - 16, by = y0 + h / 2;
        left(c, m.station, x0 + 20, by, 42, w - 2 * rad - 60, onAccent, bold);
        left(c, m.radioState.length() > 0 ? m.radioState : "Tap a station", x0 + 20, by + 32, 22, w - 2 * rad - 60, onAccent, plain);
        if (style.kind == Style.BLOCKS) {
            p.setColor(onAccent);
            for (int i = 0; i * 12 < w - 12; i++) c.drawRect(x0 + i * 12, y0 + (i % 2) * 8, x0 + i * 12 + 12, y0 + (i % 2) * 8 + 8, p);
        }
        p.setColor(onAccent);
        c.drawCircle(bx, by, rad, p);
        icons.draw(c, m.radioOn ? Icons.STOP : Icons.PLAY, bx, by, rad, accent);
        hit(RADIO_PLAY, x0, y0, w, h);

        int cols = wide ? 4 : 2, rows = 8 / cols;
        float foot = wide ? 72 : 78, top = y0 + h + 12, bottom = y1 - foot;
        float bw = (w - 12 * (cols - 1)) / cols, bh = (bottom - 12 - top - 12 * (rows - 1)) / rows;
        for (int i = 0; i < m.stations.length; i++)
            button(c, PRESET + i, -1, m.stations[i], x0 + i % cols * (bw + 12), top + i / cols * (bh + 12), bw, bh, m.radioOn && i == m.preset);
        float fw = m.fm ? (w - 12) / 2 : w;
        button(c, FIND, Icons.SEARCH, "Find a station", x0, bottom, fw, foot, false);
        if (m.fm) button(c, FM, Icons.RADIO, "FM radio", x0 + fw + 12, bottom, fw, foot, false);
    }

    private void music(Canvas c) {
        float w = x1 - x0;
        if (m.songCount == 0) {
            float y = y0 + (wide ? 10 : 60);
            p.setColor(accent);
            c.drawCircle(x0 + 44, y + 44, 44, p);
            icons.draw(c, Icons.NOTE, x0 + 44, y + 44, 48, onAccent);
            left(c, "No songs on here yet", x0 + 108, y + 40, 36, w - 108, text, bold);
            left(c, "Add some from your PC:", x0 + 108, y + 72, 23, w - 108, soft, plain);
            String[] steps = {"Plug this phone into the PC", "Drag songs into its Music folder", "Come back, tap Look again"};
            for (int i = 0; i < 3; i++) {
                float sy = y + 112 + i * 76;
                card(c, x0, sy, w, 64);
                text(c, Integer.toString(i + 1), x0 + 32, sy + 43, 32, inkSoft, Paint.Align.CENTER, bold);
                left(c, steps[i], x0 + 62, sy + 41, 25, w - 78, ink, bold);
            }
            button(c, RESCAN, Icons.SEARCH, "Look again", x0, y1 - 72, w, 72, true);
            return;
        }
        float y = wide ? y0 : y0 + 30, h = wide ? 166 : 190;
        card(c, x0, y, w, h);
        left(c, m.song, x0 + 22, y + 58, 40, w - 44, ink, bold);
        left(c, m.artist, x0 + 22, y + 92, 25, w - 44, inkSoft, plain);
        float by = y + h - 54, bw = w - 44;
        r.set(x0 + 22, by, x0 + 22 + bw, by + 12);
        p.setColor(m.night ? unlit : Style.mix(card, ink, 0.2f));
        c.drawRoundRect(r, 6, 6, p);
        if (m.songLen > 0) {
            r.set(x0 + 22, by, x0 + 22 + Math.max(12, bw * Math.min(1f, m.songPos / (float) m.songLen)), by + 12);
            p.setColor(accent);
            c.drawRoundRect(r, 6, 6, p);
        }
        text(c, clock(m.songPos / 1000), x0 + 22, by + 36, 20, inkSoft, Paint.Align.LEFT, plain);
        text(c, clock(m.songLen / 1000), x0 + 22 + bw, by + 36, 20, inkSoft, Paint.Align.RIGHT, plain);
        float foot = wide ? 72 : 84, top = y + h + 12, bh = y1 - foot - 12 - top, third = (w - 24) / 3;
        if (!wide) bh = Math.min(bh, 160);
        button(c, PREV, Icons.BACK, "", x0, top, third, bh, false);
        button(c, PLAY, m.playing ? Icons.PAUSE : Icons.PLAY, "", x0 + third + 12, top, third, bh, true);
        button(c, NEXT, Icons.NEXT, "", x0 + 2 * third + 24, top, third, bh, false);
        float half = (w - 12) / 2;
        button(c, SHUFFLE, Icons.MIX, m.shuffle ? "Shuffle on" : "Shuffle off", x0, y1 - foot, half, foot, m.shuffle);
        button(c, SONGS, Icons.LIST, m.songCount == 1 ? "1 song" : m.songCount + " songs", x0 + half + 12, y1 - foot, half, foot, false);
    }

    // Saved drives

    private void drives(Canvas c) {
        Drive d = m.drive;
        if (d == null) {
            float y = y0 + (wide ? 90 : 160), cx = (x0 + x1) / 2;
            p.setColor(accent);
            c.drawCircle(cx, y + 30, 54, p);
            icons.draw(c, Icons.ROUTE, cx, y + 30, 58, onAccent);
            text(c, "No drives yet", cx, y + 136, 38, text, Paint.Align.CENTER, bold);
            text(c, "Each one saves itself when you", cx, y + 174, 24, soft, Paint.Align.CENTER, plain);
            text(c, "drive, and stays on this phone.", cx, y + 206, 24, soft, Paint.Align.CENTER, plain);
            return;
        }
        float x = wide ? x0 + 312 : x0, w = x1 - x, half = (w - 12) / 2, y = wide ? y0 : y0 - 4;
        left(c, day.format(new Date(d.start)), x, y + 28, 30, w, text, bold);
        String s = hour.format(new Date(d.start)) + " to " + hour.format(new Date(d.start + (long) (d.seconds * 1000)));
        if (d.maxRpm > 0) s += ", up to " + Math.round(d.maxRpm / 10) * 10 + " rpm";
        left(c, s, x, y + 58, 23, w, soft, plain);
        y += 72;
        if (wide) route(c, d, x0, y0, 298, y1 - y0);
        else {
            route(c, d, x0, y, w, 246);
            y += 258;
        }
        float b = 66, h = (y1 - y - 2 * b - 36) / 2;
        reading(c, "Distance", tenth(m.speed((float) d.km)), m.mph ? "miles" : "km", 0, x, y, half, h);
        time(c, "Time", d.seconds, x + half + 12, y, half, h);
        y += h + 12;
        reading(c, "Top speed", whole(m.speed(d.maxKmh)), m.mph ? "mph" : "km/h", 0, x, y, half, h);
        reading(c, "Hard braking", Integer.toString(d.brakes), d.brakes == 1 ? "time" : "times", 0, x + half + 12, y, half, h);
        y += h + 12;
        button(c, MAP, Icons.PIN, "Parked", x, y, half, b, false);
        button(c, DELETE, -1, m.deleteArmed ? "Tap again" : "Delete", x + half + 12, y, half, b, m.deleteArmed);
        y += b + 12;
        if (m.driveAt + 1 < m.driveCount) button(c, OLDER, Icons.BACK, "Older", x, y, half, b, false);
        if (m.driveAt > 0) button(c, NEWER, Icons.NEXT, "Newer", x + half + 12, y, half, b, false);
    }

    /** The shape of the route, north up. A ring marks the start, a solid dot the end and red dots hard braking. */
    private void route(Canvas c, Drive d, float x, float y, float w, float h) {
        card(c, x, y, w, h);
        if (d.points == 0) return;
        float a0 = d.x[0], a1 = a0, b0 = d.y[0], b1 = b0;
        for (int i = 1; i < d.points; i++) {
            a0 = Math.min(a0, d.x[i]);
            a1 = Math.max(a1, d.x[i]);
            b0 = Math.min(b0, d.y[i]);
            b1 = Math.max(b1, d.y[i]);
        }
        float k = Math.min((w - 52) / Math.max(200, a1 - a0), (h - 52) / Math.max(200, b1 - b0));
        float mx = x + w / 2 - (a0 + a1) / 2 * k, my = y + h / 2 + (b0 + b1) / 2 * k;
        float px = mx + d.x[0] * k, py = my - d.y[0] * k, sx = px, sy = py;
        p.setColor(ink);
        p.setStrokeWidth(6);
        p.setStrokeCap(Paint.Cap.ROUND);
        for (int i = 1; i < d.points; i++) {
            float qx = mx + d.x[i] * k, qy = my - d.y[i] * k;
            // Steps too small to see are skipped, which keeps long drives quick to draw.
            if (i < d.points - 1 && Math.abs(qx - px) + Math.abs(qy - py) < 3) continue;
            c.drawLine(px, py, qx, qy, p);
            px = qx;
            py = qy;
        }
        for (int i = 0; i < d.brakes; i++) spot(c, mx + d.brakeX[i] * k, my - d.brakeY[i] * k, 9, m.night ? RED : DEEP_RED);
        spot(c, sx, sy, 13, ink);
        spot(c, sx, sy, 7, card);
        spot(c, px, py, 13, ink);
        spot(c, px, py, 9, accent);
    }

    private void spot(Canvas c, float x, float y, float size, int color) {
        p.setColor(color);
        c.drawCircle(x, y, size, p);
    }

    // Menu

    private void menu(Canvas c) {
        int cols = wide ? 4 : 2, rows = wide ? 3 : 6;
        float w = (x1 - x0 - 12 * (cols - 1)) / cols, h = (y1 - y0 - 12 * (rows - 1)) / rows, two = 2 * w + 12;
        if (wide) {
            option(c, UPDATE, Icons.DOWN, "Dash " + m.version, m.update, m.updateReady, x0, y0, two, h);
            option(c, STYLE, Icons.BRUSH, "Style", style.name, false, x0 + two + 12, y0, w, h);
            option(c, APPS, Icons.APPS, "Other apps", "Open", false, x0 + two + w + 24, y0, w, h);
        } else {
            option(c, UPDATE, Icons.DOWN, "Dash " + m.version, m.update, m.updateReady, x0, y0, two, h);
            option(c, STYLE, Icons.BRUSH, "Style", style.name, false, x0, y0 + h + 12, w, h);
            option(c, APPS, Icons.APPS, "Other apps", "Open", false, x0 + w + 12, y0 + h + 12, w, h);
        }
        int[] id = {NIGHT, MOUNT, UNITS, ALERT, WIFI, PHONE, HOME, ENGINE};
        int[] icon = {Icons.HALF, Icons.PHONE, Icons.DIAL, Icons.WARN, Icons.WIFI, Icons.LINK, Icons.HOME, Icons.PLUG};
        String[] name = {"Screen", "Phone sits", "Speed in", "Speed alert", "Wi-Fi", "Phone data", "Starts with", "Car plug"};
        String[] value = {m.night ? "Night" : "Day", m.mount, m.mph ? "mph" : "km/h",
            m.alertAt == 0 ? "Off" : m.alertAt + (m.mph ? " mph" : " km/h"), m.wifi, m.phone, m.home ? "Dash" : "Not set",
            m.demo ? "Demo" : m.hasPlug ? m.link.equals("OBD2") ? "Connected" : m.link : "None"};
        for (int i = 0; i < id.length; i++) {
            int at = i + 4;
            option(c, id[i], icon[i], name[i], value[i], id[i] == HOME && !m.home, x0 + at % cols * (w + 12), y0 + at / cols * (h + 12), w, h);
        }
    }

    private void option(Canvas c, int id, int icon, String name, String value, boolean strong, float x, float y, float w, float h) {
        boolean lit = strong || pressed == id;
        block(c, x, y, w, h, lit ? accent : card, lit ? accent : edge);
        int main = lit ? onAccent : ink, second = lit ? onAccent : inkSoft;
        if (wide && w < 250) {
            icons.draw(c, icon, x + 34, y + 36, 36, main);
            left(c, name, x + 16, y + h - 46, 20, w - 28, second, plain);
            left(c, value, x + 16, y + h - 18, 26, w - 28, main, bold);
        } else {
            icons.draw(c, icon, x + 38, y + h / 2, 40, main);
            left(c, name, x + 74, y + h / 2 - 8, 20, w - 86, second, plain);
            left(c, value, x + 74, y + h / 2 + 22, wide ? 30 : 25, w - 86, main, bold);
        }
        hit(id, x, y, w, h);
    }

    /** Every style, each shown in its own colours. Tapping one puts it on. */
    private void styles(Canvas c) {
        int n = Style.ALL.length, cols = wide ? 3 : 2, rows = (n + cols - 1) / cols;
        float w = (x1 - x0 - 12 * (cols - 1)) / cols, h = (y1 - y0 - 12 * (rows - 1)) / rows;
        for (int i = 0; i < n; i++) {
            float x = x0 + i % cols * (w + 12), y = y0 + i / cols * (h + 12);
            boolean on = i == m.style;
            wear(m.style);
            int frame = on ? accent : Style.mix(back, text, 0.5f);
            wear(i);
            float edge = on ? 8 : 3;
            r.set(x, y, x + w, y + h);
            p.setColor(frame);
            c.drawRoundRect(r, 18, 18, p);
            r.set(x + edge, y + edge, x + w - edge, y + h - edge);
            p.setColor(back);
            c.drawRoundRect(r, 14, 14, p);
            float k = Math.min(w - 40, h - 60) / 440;
            c.save();
            c.translate(x + w / 2, y + 16 + 215 * k);
            c.scale(k, k);
            scale(c, 0, 0, 200, 0.42f, 100, 20, Float.MAX_VALUE, false);
            fit(c, "42", 0, 40, 112, 50, 164, style.kind == Style.NEEDLE ? hubInk() : text, Paint.Align.CENTER, bold);
            c.restore();
            text(c, style.name, x + w / 2, y + h - 18, 26, text, Paint.Align.CENTER, bold);
            hit(LOOK + i, x, y, w, h);
        }
        wear(m.style);
    }

    /** The plug and everything that only works with one. */
    private void engine(Canvas c) {
        boolean plug = m.hasPlug || m.demo;
        int cols = wide ? 4 : 2;
        float w = (x1 - x0 - 12 * (cols - 1)) / cols, h = 120, y = y0;
        option(c, PLUG, Icons.PLUG, "Car plug", m.hasPlug ? m.plug : "Choose", false, x0, y, w, h);
        option(c, DEMO, Icons.PLAY, "Demo", m.demo ? "On" : "Off", m.demo, x0 + w + 12, y, w, h);
        float x = wide ? x0 + 2 * (w + 12) : x0;
        if (!wide) y += h + 12;
        option(c, REDLINE, Icons.DIAL, "Red line", m.redline + " rpm", false, x, y, w, h);
        option(c, SHIFT, Icons.WARN, "Change-up light", m.shiftAt == 0 ? "Off" : m.shiftAt + " rpm", false, x + w + 12, y, w, h);
        y += h + 44;
        float room = x1 - x0;
        if (!plug) {
            left(c, "These need an OBD2 plug in the car", x0, y, 30, room, text, bold);
            left(c, "With one, Dash shows your real revs, a", x0, y + 38, 24, room, soft, plain);
            left(c, "change-up light, coolant and battery,", x0, y + 70, 24, room, soft, plain);
            left(c, "and reads engine fault codes.", x0, y + 102, 24, room, soft, plain);
            left(c, "Tap Demo to see how it looks.", x0, y + 146, 24, room, text, bold);
            return;
        }
        y -= 12;
        left(c, m.codeState, x0, y, 28, room, text, bold);
        y += 16;
        float row = 62, foot = y1 - 84;
        int n = m.faults.size(), across = wide ? 2 : 1, max = across * (int) ((foot - y + 10) / (row + 10));
        float fw = (room - 12 * (across - 1)) / across;
        for (int i = 0; i < n && i < max; i++) {
            float x2 = x0 + i % across * (fw + 12), at = y + i / across * (row + 10);
            if (i == max - 1 && n > max) {
                text(c, "and " + (n - i) + " more", x2 + 16, at + 38, 24, soft, Paint.Align.LEFT, plain);
                break;
            }
            Faults.Fault f = m.faults.get(i);
            boolean down = pressed == FAULT + i;
            block(c, x2, at, fw, row, down ? accent : card, down ? accent : edge);
            spot(c, x2 + 26, at + row / 2, 11, f.pending ? inkSoft : f.level == 2 ? DEEP_RED : AMBER);
            float space = fw - (f.pending ? 130 : 62);
            p.setTypeface(bold);
            p.setTextSize(24);
            if (p.measureText(f.title) <= space) left(c, f.title, x2 + 48, at + row / 2 + 9, 26, space, down ? onAccent : ink, bold);
            else wrap(c, f.title, x2 + 48, at + 27, 20, 23, space, down ? onAccent : ink, bold);
            if (f.pending) text(c, "maybe", x2 + fw - 14, at + row / 2 + 8, 19, down ? onAccent : inkSoft, Paint.Align.RIGHT, plain);
            hit(FAULT + i, x2, at, fw, row);
        }
        float third = (room - 24) / 3;
        button(c, CHECK, -1, wide ? "Check a used car" : "Used car", x0, y1 - 72, third, 72, true);
        button(c, CODES_READ, -1, "Look again", x0 + third + 12, y1 - 72, third, 72, false);
        button(c, CODES_CLEAR, -1, m.clearArmed ? "Tap again" : "Clear faults", x0 + 2 * third + 24, y1 - 72, third, 72, false);
    }

    /** One fault, explained. */
    private void fault(Canvas c) {
        Faults.Fault f = m.fault;
        if (f == null) return;
        float w = x1 - x0;
        left(c, f.title, x0, y0 + 32, 34, w, text, bold);
        left(c, f.code + (f.pending ? ", seen once so far. It may come to nothing" : ""), x0, y0 + 62, 22, w, soft, plain);
        float y = y0 + 78, h = (y1 - y - 24) / 3;
        note(c, "What it means", f.means, y, h, 0);
        note(c, "Check this first", f.check, y + h + 12, h, 0);
        note(c, "OK to drive?", f.advice(), y + 2 * h + 24, h, f.level == 2 ? 2 : 0);
    }

    /** What a car's own computer says about how it's being sold. */
    private void check(Canvas c) {
        Check k = m.check;
        float w = x1 - x0;
        if (k == null) {
            left(c, "Used car check", x0, y0 + 32, 34, w, text, bold);
            wrap(c, m.checkState, x0, y0 + 76, 26, 34, w, soft, plain);
            return;
        }
        int fill = k.level() == 2 ? DEEP_RED : k.level() == 1 ? AMBER : 0xFF1E8E3E, main = k.level() == 1 ? ON_AMBER : 0xFFFFFFFF;
        block(c, x0, y0, w, 92, fill, fill);
        icons.draw(c, k.level() == 0 ? Icons.TICK : Icons.WARN, x0 + 46, y0 + 46, 48, main);
        left(c, k.verdict(), x0 + 86, y0 + 58, 36, w - 104, main, bold);
        float y = y0 + 104, h = (y1 - y - 12) / 2;
        if (!wide) h = Math.min(h, 210);
        note(c, "What the car says", k.why(m.mph), y, h, 0);
        note(c, "What to do", k.advice(), y + h + 12, h, 0);
    }

    private void note(Canvas c, String name, String words, float y, float h, int level) {
        int fill = level == 2 ? DEEP_RED : card, main = level == 2 ? 0xFFFFFFFF : ink;
        block(c, x0, y, x1 - x0, h, fill, level == 2 ? fill : edge);
        text(c, name, x0 + 18, y + 30, 20, level == 2 ? main : inkSoft, Paint.Align.LEFT, plain);
        wrap(c, words, x0 + 18, y + 60, 25, 30, x1 - x0 - 34, main, bold);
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
