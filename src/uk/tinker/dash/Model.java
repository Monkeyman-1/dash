package uk.tinker.dash;

import java.util.Collections;
import java.util.List;

/** Everything one screen refresh needs. Plain Java. NaN means "not known". */
final class Model {
    static final int DRIVE = 0, RADIO = 1, MUSIC = 2, DRIVES = 3, MENU = 4, ENGINE = 5, STYLE = 6, FAULT = 7, CHECK = 8;
    int page;
    boolean demo, mph = true;
    /** hasPlug: one has been chosen, connected or not. */
    boolean night, hasPlug;
    /** Which of Style.ALL is on. */
    int style;
    /** Revs at which to change up, or 0 for no shift light. */
    int shiftAt;
    boolean shifting, flash;
    float kmh = Float.NaN, rpm = Float.NaN, coolant = Float.NaN, volts = Float.NaN, load = Float.NaN,
            fuel = Float.NaN, intake = Float.NaN;
    String link = "", clock = "";
    int redline = 5500, alertAt;
    Trip trip = new Trip();
    boolean clearArmed, deleteArmed;
    /** A drive is being saved now. */
    boolean recording;
    /** The saved drive on show, or null, and its place counted from the newest. */
    Drive drive;
    int driveAt, driveCount;
    String codeState = "";
    List<Faults.Fault> faults = Collections.emptyList();
    /** The one opened to read, or null. */
    Faults.Fault fault;
    Check check;
    String checkState = "";
    Health health = new Health();
    /** Something to act on, or "". Level 1 is worth knowing, 2 is urgent. */
    String advice = "";
    int adviceLevel;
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
}
