package uk.tinker.dash;

/** Distance and time, added up from the speed. Plain Java. */
final class Trip {
    double km;
    double movingSec;
    float maxKmh;

    void tick(float kmh, double sec) {
        // A long gap means the app was asleep, so that time is not counted.
        if (Float.isNaN(kmh) || kmh < 2 || sec <= 0 || sec > 2) return;
        km += kmh * sec / 3600;
        movingSec += sec;
        maxKmh = Math.max(maxKmh, kmh);
    }

    float average() { return movingSec < 1 ? 0 : (float) (km / (movingSec / 3600)); }

    void reset() {
        km = movingSec = 0;
        maxKmh = 0;
    }
}
