package uk.tinker.dash;

/** Turns raw accelerometer readings into forward and sideways g, however the phone is tilted. Plain Java. */
final class GForce {
    private static final float G = 9.80665f;
    private float ux, uy, uz, rest;  // "up" while standing still
    private float sx, sy, sz;
    private int settle;
    /** Positive when speeding up, and when turning right. */
    float forward, right;
    float peak, impact;
    boolean zeroed;

    void zero() {
        zeroed = false;
        settle = 0;
        sx = sy = sz = 0;
        peak = 0;
        forward = right = 0;
    }

    void sample(float x, float y, float z) {
        if (!zeroed) {
            sx += x; sy += y; sz += z;
            if (++settle < 25) return;
            sx /= settle; sy /= settle; sz /= settle;
            rest = (float) Math.sqrt(sx * sx + sy * sy + sz * sz);
            if (rest < 5) { zero(); return; }
            ux = sx / rest; uy = sy / rest; uz = sz / rest;
            zeroed = true;
            return;
        }
        float ax = x - ux * rest, ay = y - uy * rest, az = z - uz * rest;
        // The screen faces the driver, so forward is out of the back of the phone, levelled with the road.
        float fx = 0, fy = 0, fz = -1;
        float dot = fz * uz;
        // A phone lying flat has no such direction. Its long edge is used instead.
        if (Math.abs(dot) > 0.94f) { fy = 1; fz = 0; dot = uy; }
        fx -= dot * ux; fy -= dot * uy; fz -= dot * uz;
        float n = (float) Math.sqrt(fx * fx + fy * fy + fz * fz);
        fx /= n; fy /= n; fz /= n;
        float rx = fy * uz - fz * uy, ry = fz * ux - fx * uz, rz = fx * uy - fy * ux;
        float f = (ax * fx + ay * fy + az * fz) / G, r = (ax * rx + ay * ry + az * rz) / G;
        impact = (float) Math.sqrt(ax * ax + ay * ay + az * az) / G;
        forward += (f - forward) * 0.15f;
        right += (r - right) * 0.15f;
        peak = Math.max(peak, (float) Math.sqrt(forward * forward + right * right));
    }
}
