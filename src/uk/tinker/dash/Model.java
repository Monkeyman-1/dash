package uk.tinker.dash;

import java.util.Collections;
import java.util.List;

/** Everything one screen refresh needs. Plain Java. NaN means "not known". */
final class Model {
    static final int DRIVE = 0, RADIO = 1, MUSIC = 2, GFORCE = 3, TRIP = 4, CODES = 5, MENU = 6;
    int page;
    boolean demo, mph = true;
    /** 0 amber, 1 white, 2 night. */
    int look;
    /** Revs at which to change up, or 0 for no shift light. */
    int shiftAt;
    boolean shifting, flash;
    float kmh = Float.NaN, rpm = Float.NaN, coolant = Float.NaN, volts = Float.NaN, load = Float.NaN,
            fuel = Float.NaN, intake = Float.NaN, heading = Float.NaN, altitude = Float.NaN, gpsAccuracy = Float.NaN;
    String source = "", link = "", clock = "";
    int redline = 5500, alertAt;
    float gForward, gRight, gPeak;
    boolean gReady;
    Trip trip = new Trip();
    boolean resetArmed, clearArmed;
    String codeState = "";
    List<String> stored = Collections.emptyList(), pending = Collections.emptyList();
    String song = "", artist = "";
    int songPos, songLen, songCount;
    boolean playing, shuffle;
    String plug = "", mount = "";
    String update = "", version = "";
    boolean updateReady, home;
    String wifi = "", phone = "";
    String station = "", radioState = "";
    String[] stations = {};
    int preset = -1;
    boolean radioOn, fm;

    float speed(float k) { return mph ? k * 0.621371f : k; }

    boolean speeding() { return alertAt > 0 && speed(kmh) > alertAt; }

    /** Whether the car is telling us its revs. */
    boolean hasRevs() { return !Float.isNaN(rpm); }

    boolean engineOn() { return rpm > 400; }

    /**
     * 0 fine, 1 take note, 2 act now. Set for a 2001 Fiesta: an owner of a similar one saw the fan cut in
     * at about 105, so a warning below that would go off in every traffic jam. Not Ford's own figures.
     */
    int coolantLevel() { return coolant >= 118 ? 2 : coolant >= 110 ? 1 : 0; }

    int voltsLevel() {
        if (!engineOn()) return volts < 11.8f ? 1 : 0;
        return volts < 12f || volts > 15.6f ? 2 : volts < 12.8f || volts > 15.1f ? 1 : 0;
    }
}
