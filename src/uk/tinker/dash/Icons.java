package uk.tinker.dash;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** Small pictures, drawn on a 24 by 24 grid centred on nought. */
final class Icons {
    static final int DIAL = 0, RADIO = 1, NOTE = 2, ROUTE = 3, MENU = 4, DOWN = 5, APPS = 6, HALF = 7, PHONE = 8, WARN = 9, WIFI = 10,
            LINK = 11, HOME = 12, PLUG = 13, PLAY = 14, PAUSE = 15, STOP = 16, BACK = 17, NEXT = 18, SEARCH = 19, MIX = 20, LIST = 21, PIN = 22, BRUSH = 23, TICK = 24, LEFT = 25, RIGHT = 26, AHEAD = 27, TALK = 28, CALL = 29;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path path = new Path();
    private Canvas c;

    Icons() { p.setStrokeCap(Paint.Cap.ROUND); }

    void draw(Canvas canvas, int icon, float x, float y, float size, int color) {
        c = canvas;
        c.save();
        c.translate(x, y);
        c.scale(size / 24, size / 24);
        p.setColor(color);
        p.setStrokeWidth(2.4f);
        switch (icon) {
            case DIAL:
                arc(0, 1, 9.5f, 140, 260);
                line(0, 1, 4.5f, -4);
                dot(0, 1, 2);
                break;
            case RADIO:
                box(-10, -4, 10, 9, false);
                line(-6, -4, 6, -10);
                ring(-4, 2.5f, 2.6f);
                line(3.5f, 0.5f, 6.5f, 0.5f);
                line(3.5f, 4.5f, 6.5f, 4.5f);
                break;
            case NOTE:
                dot(-5, 7, 3.2f);
                dot(6, 5, 3.2f);
                line(-2.6f, 7, -2.6f, -7);
                line(8.4f, 5, 8.4f, -9);
                line(-2.6f, -7, 8.4f, -9);
                break;
            case ROUTE:
                ring(-7, 7, 2.4f);
                dot(7, -7, 3.4f);
                line(-4.6f, 7, 6, 7);
                line(6, 7, 6, 0);
                line(6, 0, -6, 0);
                line(-6, 0, -6, -7);
                line(-6, -7, 4, -7);
                break;
            case MENU:
                box(-9, -9, -2, -2, true);
                box(2, -9, 9, -2, true);
                box(-9, 2, -2, 9, true);
                box(2, 2, 9, 9, true);
                break;
            case DOWN:
                line(0, -9, 0, 3);
                line(-5, -2, 0, 3);
                line(5, -2, 0, 3);
                line(-9, 9, 9, 9);
                break;
            case APPS:
                for (int i = 0; i < 9; i++) dot(i % 3 * 7.5f - 7.5f, i / 3 * 7.5f - 7.5f, 2.5f);
                break;
            case HALF:
                ring(0, 0, 9);
                r.set(-9, -9, 9, 9);
                p.setStyle(Paint.Style.FILL);
                c.drawArc(r, 90, 180, true, p);
                break;
            case PHONE:
                box(-6, -10, 6, 10, false);
                dot(0, 6.5f, 1.4f);
                break;
            case WARN:
                line(0, -9, -10, 8);
                line(0, -9, 10, 8);
                line(-10, 8, 10, 8);
                line(0, -3, 0, 2);
                dot(0, 5, 1.3f);
                break;
            case WIFI:
                arc(0, 8, 16, 225, 90);
                arc(0, 8, 10, 225, 90);
                dot(0, 7, 2.6f);
                break;
            case LINK:
                box(-10, -8, -1, 9, false);
                arc(-1, 0.5f, 5.5f, -50, 100);
                arc(-1, 0.5f, 10, -50, 100);
                break;
            case HOME:
                line(-10, 0, 0, -9);
                line(0, -9, 10, 0);
                line(-7, -1, -7, 9);
                line(7, -1, 7, 9);
                line(-7, 9, 7, 9);
                break;
            case PLUG:
                box(-7, -3, 7, 5, true);
                line(-3.5f, -9, -3.5f, -3);
                line(3.5f, -9, 3.5f, -3);
                line(0, 5, 0, 10);
                break;
            case PLAY: triangle(-6, 9); break;
            case PAUSE:
                box(-7, -9, -2, 9, true);
                box(2, -9, 7, 9, true);
                break;
            case STOP: box(-8, -8, 8, 8, true); break;
            case BACK:
                triangle(8, -6);
                box(-9, -8, -6, 8, true);
                break;
            case NEXT:
                triangle(-8, 6);
                box(6, -8, 9, 8, true);
                break;
            case SEARCH:
                ring(-2, -2, 6.5f);
                line(3.5f, 3.5f, 9, 9);
                break;
            case MIX:
                line(-10, -5, -4, -5);
                line(-4, -5, 4, 5);
                line(4, 5, 10, 5);
                line(-10, 5, -4, 5);
                line(-4, 5, 4, -5);
                line(4, -5, 10, -5);
                line(7, -8, 10, -5);
                line(7, -2, 10, -5);
                line(7, 2, 10, 5);
                line(7, 8, 10, 5);
                break;
            case LIST:
                for (int i = -1; i < 2; i++) {
                    dot(-9, i * 7, 1.6f);
                    line(-4, i * 7, 10, i * 7);
                }
                break;
            case LEFT:
            case RIGHT:
                if (icon == LEFT) c.scale(-1, 1);
                p.setStrokeWidth(3.2f);
                line(-6, 10, -6, -2);
                line(-6, -2, 7, -2);
                line(2, -8, 8, -2);
                line(2, 4, 8, -2);
                break;
            case AHEAD:
                p.setStrokeWidth(3.2f);
                line(0, 10, 0, -8);
                line(-6, -3, 0, -9);
                line(6, -3, 0, -9);
                break;
            case TALK:
                box(-10, -9, 10, 5, false);
                line(-5, 5, -6, 10);
                line(-6, 10, 0, 5);
                break;
            case CALL:
                p.setStrokeWidth(4.5f);
                line(-7, -7, -5, 0);
                line(-5, 0, 0, 5);
                line(0, 5, 7, 7);
                line(-7, -8, -4, -7);
                line(8, 4, 7, 7);
                break;
            case TICK:
                line(-8, 0, -2.5f, 6);
                line(-2.5f, 6, 8, -6);
                break;
            case BRUSH:
                line(9, -9, 0, 1);
                line(9.5f, -8, 1.5f, 2.5f);
                dot(-3, 4.5f, 4);
                line(-3, 7, -9, 9);
                break;
            default:
                ring(0, -3, 6.5f);
                dot(0, -3, 2);
                line(-4.5f, 2, 0, 10);
                line(4.5f, 2, 0, 10);
        }
        c.restore();
    }

    private void line(float a, float b, float d, float e) { c.drawLine(a, b, d, e, p); }

    private void dot(float x, float y, float size) {
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(x, y, size, p);
    }

    private void ring(float x, float y, float size) {
        p.setStyle(Paint.Style.STROKE);
        c.drawCircle(x, y, size, p);
    }

    private void arc(float x, float y, float size, float from, float sweep) {
        p.setStyle(Paint.Style.STROKE);
        r.set(x - size, y - size, x + size, y + size);
        c.drawArc(r, from, sweep, false, p);
    }

    private void box(float a, float b, float d, float e, boolean solid) {
        p.setStyle(solid ? Paint.Style.FILL : Paint.Style.STROKE);
        r.set(a, b, d, e);
        c.drawRoundRect(r, 2, 2, p);
    }

    private void triangle(float flat, float tip) {
        p.setStyle(Paint.Style.FILL);
        path.reset();
        path.moveTo(flat, -9);
        path.lineTo(tip, 0);
        path.lineTo(flat, 9);
        path.close();
        c.drawPath(path, p);
    }
}
