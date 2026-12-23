package uk.tinker.dash;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/** The shiny parts: backdrops, glass and jelly panels, and bubbles. */
final class Gloss {
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    /** Making a shader for every shape of every frame would keep the old phone busy clearing up, so they are kept. */
    private final int[][] made = new int[160][];
    private final Shader[] shaders = new Shader[160];
    private int count;

    private int find(float a, float b, float c, int x, int y) {
        for (int i = 0; i < count; i++) {
            int[] k = made[i];
            if (k[3] == x && k[4] == y && k[0] == Float.floatToIntBits(a) && k[1] == Float.floatToIntBits(b) && k[2] == Float.floatToIntBits(c))
                return i;
        }
        return -1;
    }

    private Shader keep(Shader s, float a, float b, float c, int x, int y) {
        if (count == made.length) count = 0;
        made[count] = new int[]{Float.floatToIntBits(a), Float.floatToIntBits(b), Float.floatToIntBits(c), x, y};
        shaders[count++] = s;
        return s;
    }

    /** From one colour down to another. */
    private Shader down(float y, float h, int top, int bottom) {
        int i = find(y, h, -1, top, bottom);
        return i >= 0 ? shaders[i] : keep(new LinearGradient(0, y, 0, y + h, top, bottom, Shader.TileMode.CLAMP), y, h, -1, top, bottom);
    }

    /** From one colour in the middle out to another. */
    private Shader round(float x, float y, float rad, int in, int out) {
        int i = find(x, y, rad, in, out);
        return i >= 0 ? shaders[i] : keep(new RadialGradient(x, y, rad, in, out, Shader.TileMode.CLAMP), x, y, rad, in, out);
    }

    private void fill(Shader s) {
        p.setColor(0xFF000000);
        p.setShader(s);
    }

    private void fill(int color) {
        p.setShader(null);
        p.setColor(color);
    }

    private void box(Canvas c, float x, float y, float w, float h, float round) {
        r.set(x, y, x + w, y + h);
        c.drawRoundRect(r, round, round, p);
    }

    private static int clear(int color, int alpha) { return color & 0xFFFFFF | alpha << 24; }

    // Panels

    void panel(Canvas c, int skin, float corner, float x, float y, float w, float h, int fill) {
        float round = Math.min(corner, h / 2);
        boolean solid = fill >>> 24 == 255;
        switch (skin) {
            case Style.ARCADE:
                fill(0xFFE4002B);
                c.drawRect(x + 4, y + 4, x + w, y + h, p);
                fill(fill);
                c.drawRect(x, y, x + w - 4, y + h - 4, p);
                break;
            case Style.GLASS:
                fill(down(y, h, 0xD9FFFFFF, 0x40FFFFFF));
                rim(c, x, y, w, h, round, 2);
                if (solid) fill(fill);
                else fill(down(y, h, clear(fill, 0x66), clear(fill, 0x99)));
                box(c, x + 1, y + 1, w - 2, h - 2, round);
                break;
            case Style.ICE:
                fill(0x26001A20);
                box(c, x + 1, y + 4, w, h, round);
                if (solid) fill(fill);
                else fill(down(y, h, 0xF5FFFFFF, 0xCCE9F3F3));
                box(c, x, y, w, h, round);
                fill(0xFFFFFFFF);
                rim(c, x, y, w, h, round, 2);
                break;
            default:
                boolean light = (fill >> 8 & 255) > 90;
                fill(0x40000000);
                box(c, x, y + 4, w, h, round);
                fill(down(y, h, Style.mix(fill, 0xFF000000, 0.05f), Style.mix(fill, 0xFFFFFFFF, light ? 0.3f : 0.1f)));
                box(c, x, y, w, h, round);
                fill(Style.mix(fill, 0xFF000000, 0.25f));
                rim(c, x, y, w, h, round, 1.5f);
                fill(down(y + 3, h * 0.42f, light ? 0xD9FFFFFF : 0x59FFFFFF, light ? 0x33FFFFFF : 0x0DFFFFFF));
                box(c, x + 5, y + 3, w - 10, h * 0.42f, Math.max(4, Math.min(round - 4, h * 0.21f)));
        }
        fill(0);
    }

    private void rim(Canvas c, float x, float y, float w, float h, float round, float thick) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(thick);
        box(c, x, y, w, h, round);
        p.setStyle(Paint.Style.FILL);
    }

    void bubble(Canvas c, float x, float y, float rad, int color) {
        fill(0x59000000);
        c.drawCircle(x + rad * 0.03f, y + rad * 0.05f, rad, p);
        fill(round(x - rad * 0.2f, y - rad * 0.3f, rad * 1.3f, color, Style.mix(color, 0xFF000000, 0.32f)));
        c.drawCircle(x, y, rad, p);
        // Light coming through at the bottom, then the shine on top.
        fill(round(x, y + rad * 0.95f, rad * 0.7f, 0x66FFFFFF, 0x00FFFFFF));
        c.drawCircle(x, y, rad, p);
        fill(down(y - rad * 0.95f, rad * 0.5f, 0xCCFFFFFF, 0x0DFFFFFF));
        r.set(x - rad * 0.62f, y - rad * 0.95f, x + rad * 0.62f, y - rad * 0.42f);
        c.drawOval(r, p);
        fill(0);
    }

    /** What the scale of a round dial sits on. rad is the middle of the coloured band. */
    void face(Canvas c, int skin, float x, float y, float rad, boolean hot) {
        switch (skin) {
            case Style.BUBBLE:
                bubble(c, x, y, rad + 20, hot ? 0xFFD81E10 : 0xFFF06A00);
                break;
            case Style.JELLY:
                fill(0x40000000);
                c.drawCircle(x, y + 4, rad + 21, p);
                fill(down(y - rad - 21, 2 * rad + 42, 0xFFFFFFFF, 0xFF8A908C));
                c.drawCircle(x, y, rad + 21, p);
                fill(0xFF8A908C);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(1.5f);
                c.drawCircle(x, y, rad + 21, p);
                c.drawCircle(x, y, rad + 13, p);
                p.setStyle(Paint.Style.FILL);
                fill(round(x, y + rad * 0.3f, rad * 1.35f, 0xFFA8EC2E, 0xFF4E9A00));
                c.drawCircle(x, y, rad + 14, p);
                fill(down(y - rad - 8, rad * 0.85f, 0xB3FFFFFF, 0x0DFFFFFF));
                r.set(x - rad * 0.8f, y - rad - 8, x + rad * 0.8f, y - rad * 0.15f);
                c.drawOval(r, p);
                break;
            case Style.ICE:
                fill(0x26001A20);
                c.drawCircle(x, y + 5, rad + 20, p);
                fill(round(x, y, rad + 20, 0xF2FFFFFF, 0x99DCEBEB));
                c.drawCircle(x, y, rad + 20, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(3);
                fill(0xFFFFFFFF);
                c.drawCircle(x, y, rad + 19, p);
                p.setStyle(Paint.Style.FILL);
                break;
            default:
        }
        fill(0);
    }

    // Backdrops

    void scene(Canvas c, int skin, float w, float h) {
        float big = Math.max(w, h);
        switch (skin) {
            case Style.BUBBLE:
                glow(c, w, h, w * 0.4f, h * 0.45f, big * 0.8f, 0xFF4A1550, 0xFF12041A);
                for (int i = 0; i < 26; i++) {
                    float x = spread(i, 7) * w, y = spread(i, 13) * h, rad = 5 + 24 * spread(i, 29) * spread(i, 5);
                    fill(0x12FFFFFF);
                    c.drawCircle(x, y, rad, p);
                    fill(0x4DFFFFFF);
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(1.5f);
                    c.drawCircle(x, y, rad, p);
                    p.setStyle(Paint.Style.FILL);
                    c.drawCircle(x - rad * 0.35f, y - rad * 0.4f, rad * 0.18f, p);
                }
                break;
            case Style.JELLY:
                fill(down(0, h, 0xFFF1F4F0, 0xFFC9D0CA));
                c.drawRect(0, 0, w, h, p);
                fill(0x14304030);
                for (float y = 0; y < h; y += 16) c.drawRect(0, y, w, y + 8, p);
                break;
            case Style.ICE:
                fill(down(0, h, 0xFFE4ECEC, 0xFFA3B8BA));
                c.drawRect(0, 0, w, h, p);
                glow(c, w, h, w * 0.15f, h * 0.1f, big * 0.5f, 0xE6FFFFFF, 0x00FFFFFF);
                glow(c, w, h, w * 0.8f, h * 0.75f, big * 0.4f, 0x99FFFFFF, 0x00FFFFFF);
                p.setStrokeWidth(1.5f);
                for (int i = 0; i < 9; i++) {
                    float x = spread(i, 11) * w, y = spread(i, 17) * h, a = spread(i, 23) * 6.28f;
                    fill(0xB3FFFFFF);
                    for (int s = 0; s < 5; s++) {
                        float len = big * (0.03f + 0.05f * spread(i * 7 + s, 19));
                        a += (spread(i * 5 + s, 31) - 0.5f) * 1.6f;
                        float x2 = x + (float) Math.cos(a) * len, y2 = y + (float) Math.sin(a) * len;
                        c.drawLine(x, y, x2, y2, p);
                        if (s % 2 == 1) c.drawLine(x, y, x + (float) Math.cos(a + 1) * len * 0.7f, y + (float) Math.sin(a + 1) * len * 0.7f, p);
                        x = x2;
                        y = y2;
                    }
                }
                break;
            case Style.GLASS:
                fill(0xFF6A1470);
                c.drawRect(0, 0, w, h, p);
                glow(c, w, h, w * 0.55f, h * 0.05f, big * 0.55f, 0xFFE06800, 0x00E06800);
                glow(c, w, h, w * 0.1f, h, big * 0.6f, 0xFFE0185C, 0x00E0185C);
                glow(c, w, h, w * 0.95f, h * 0.9f, big * 0.5f, 0xFF6A1CC0, 0x006A1CC0);
                glow(c, w, h, 0, 0, big * 0.35f, 0xFF4A0E44, 0x004A0E44);
                break;
            case Style.ARCADE:
                fill(0xFF0B0418);
                c.drawRect(0, 0, w, h, p);
                for (int i = 0; i < 60; i++) {
                    fill(i % 3 == 0 ? 0xFFFFE14D : 0xFFB9B0D0);
                    float x = Math.round(spread(i, 7) * w), y = Math.round(spread(i, 13) * h), s = i % 4 == 0 ? 3 : 2;
                    c.drawRect(x, y, x + s, y + s, p);
                }
                break;
            default:
        }
        fill(0);
    }

    private void glow(Canvas c, float w, float h, float x, float y, float rad, int in, int out) {
        fill(round(x, y, rad, in, out));
        c.drawRect(0, 0, w, h, p);
    }

    /** The same scattered-looking numbers every time, from 0 to 1. */
    private static float spread(int i, int k) {
        double v = Math.sin(i * 12.9898 + k * 78.233) * 43758.5453;
        return (float) (v - Math.floor(v));
    }

    private static final String[] CAR = {
        "......rrrrrrr.......",
        ".....rwwrwwwrr......",
        "....rwwwrwwwwrr.....",
        ".rrrrrrrrrrrrrrrrr..",
        "rrrrrrrrrrrrrrrrrry.",
        "orrkkkrrrrrrrkkkrrr.",
        ".rkkgkkrrrrrkkgkkr..",
        "...kkk.......kkk....",
    };

    /** A road with the Fiesta on it. at is how far along it is, and moved is how far it has driven. */
    void road(Canvas c, float x, float y, float w, float h, float at, float moved) {
        fill(0xFF3C3C44);
        c.drawRect(x, y, x + w, y + h, p);
        fill(0xFFFFFFFF);
        c.drawRect(x, y, x + w, y + 4, p);
        fill(0xFFFFE100);
        float line = y + h * 0.62f;
        for (float d = -(moved % 72); d < w; d += 72) c.drawRect(Math.max(x, x + d), line, Math.min(x + w, x + d + 40), line + 6, p);
        float k = 4, left = Math.round(x + 10 + at * (w - 20 * k - 20)), top = y + h * 0.45f - 8 * k;
        for (int j = 0; j < CAR.length; j++) {
            String row = CAR[j];
            for (int i = 0; i < row.length(); ) {
                char q = row.charAt(i);
                int n = i;
                while (n < row.length() && row.charAt(n) == q) n++;
                if (q != '.') {
                    fill(q == 'r' ? 0xFF2F6BFF : q == 'w' ? 0xFFD6F2FF : q == 'k' ? 0xFF000000 : q == 'g' ? 0xFFC0C0C0 : q == 'y' ? 0xFFFFF07A : 0xFFFF3020);
                    c.drawRect(left + i * k, top + j * k, left + n * k, top + (j + 1) * k, p);
                }
                i = n;
            }
        }
        fill(0);
    }
}
