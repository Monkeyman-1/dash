package uk.tinker.dash;

/** Turns temperature and voltage into plain words, and speaks up only when something lasts. Plain Java. */
final class Health {
    private static final long HOLD_MS = 30000, RISE_MS = 90000;
    String temp = "", battery = "", tempAdvice = "", batteryAdvice = "";
    int tempLevel, batteryLevel;
    private int batteryWas = -1;
    private long since, risenAt;
    private float risenFrom = Float.NaN;

    void update(long now, float rpm, float coolant, float volts) {
        boolean running = rpm > 400;
        temperature(now, coolant);
        int state = Float.isNaN(volts) ? 0
                : running ? volts < 11.8f ? 5 : volts < 13 ? 4 : volts > 15.3f ? 6 : 1
                : volts < 11.8f ? 3 : volts < 12.2f ? 2 : 1;
        if (state != batteryWas) {
            batteryWas = state;
            since = now;
        }
        // Starting the engine, or switching everything on, dips the voltage for a moment, so a problem has to last.
        if (state > 1 && now - since < HOLD_MS) return;
        batteryLevel = state <= 1 ? 0 : state == 2 || state == 4 ? 1 : 2;
        battery = state == 0 ? "--" : state == 1 ? running ? "Charging" : "Good" : state == 2 ? "Low" : state == 3 ? "Nearly flat"
                : state == 6 ? "Overcharging" : "Not charging";
        batteryAdvice = state <= 1 ? "" : state == 2 ? "Battery is low. It may struggle to start"
                : state == 3 ? "Battery nearly flat. It may not start next time"
                : state == 4 ? "Alternator isn't charging. Get it checked"
                : state == 5 ? "Battery is running out. Head somewhere safe"
                : "Battery is overcharging. Get it checked";
    }

    /** Warns while it is still climbing, since a warning at boiling point is too late to help. */
    private void temperature(long now, float c) {
        if (Float.isNaN(c)) {
            temp = "--";
            tempLevel = 0;
            tempAdvice = "";
            risenFrom = Float.NaN;
            return;
        }
        if (Float.isNaN(risenFrom) || now - risenAt > RISE_MS || c < risenFrom) {
            risenFrom = c;
            risenAt = now;
        }
        // The fan normally holds it to about 105. Climbing quickly past that is not normal.
        boolean climbing = c >= 107 && c - risenFrom >= 5;
        tempLevel = c >= 116 ? 2 : climbing || c >= 111 || tempLevel > 0 && c >= 106 ? 1 : 0;
        temp = tempLevel == 2 ? "Too hot" : tempLevel == 1 ? "Climbing" : c < 40 ? "Cold" : c < 75 ? "Warming up" : "Normal";
        tempAdvice = tempLevel == 2 ? "Engine is too hot. Stop when safe and let it cool"
                : tempLevel == 1 ? "Engine getting hot. Heater on full, ease off" : "";
    }
}
