package uk.tinker.dash;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.PorterDuff;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.StateListDrawable;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.media.MediaScannerConnection;
import android.media.ToneGenerator;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class MainActivity extends Activity implements DashView.Actions, LocationListener, Runnable {
    private static final int FRAME_MS = 100;
    private static final int[] REDLINES = {4500, 5000, 5500, 6000, 6500, 7000, 7500, 8000};
    private static final int[] SHIFTS = {0, 2000, 2500, 3000, 3500, 4000, 4500, 5000, 5500};
    private static final int[] ALERTS_MPH = {0, 20, 30, 40, 50, 60, 70};
    private static final int[] ALERTS_KMH = {0, 30, 50, 60, 80, 90, 100, 110, 120, 130};

    private final Handler handler = new Handler();
    private final SimpleDateFormat time = new SimpleDateFormat("HH:mm", Locale.UK);
    private final Car car = new Car();
    private final Trip trip = new Trip();
    private Faults faults;
    private List<String> shownStored = Collections.emptyList(), shownPending = Collections.emptyList();
    private final Model m = new Model();
    private Demo demo = new Demo();
    private Trip demoTrip = new Trip();
    private SharedPreferences prefs;
    private DashView view;
    private Player player;
    private Updater updater;
    private Wifi wifi;
    private PhoneLink phone;
    private final Feed feed = new Feed();
    private PhoneTalk talk;
    /** Whose music the Music screen shows: 0 for whichever makes sense, or Model.FROM_HERE or FROM_PHONE once chosen. */
    private int musicFrom;
    private Radio radio;
    private Intent fmApp;
    private boolean wasOnline, busy;
    private long touchedAt;
    private ObdLink link;
    private LocationManager gps;
    private ToneGenerator tone;
    private Location fix;
    private long onlineAt, fixAt, last, demoStart, clearBy, deleteBy, savedAt, hotBeepAt, startedAt;
    private boolean wasSpeeding, portrait, visible;

    private final BroadcastReceiver power = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            // Stay lit while the car is charging the phone. Otherwise let the screen sleep, or the small battery soon dies.
            if (i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0)
                getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        prefs = getSharedPreferences("dash", 0);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                | WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        m.demo = prefs.getBoolean("demoOn", false);
        m.mph = prefs.getBoolean("mph", true);
        m.night = prefs.getBoolean("night", false);
        m.style = Math.min(prefs.getInt("style", 0), Style.ALL.length - 1);
        m.shiftAt = prefs.getInt("shift", 5000);
        m.redline = prefs.getInt("redline", 5500);
        m.alertAt = prefs.getInt("alert", 0);
        portrait = prefs.getBoolean("portrait", false);
        trip.km = prefs.getFloat("tripKm", 0);
        trip.movingSec = prefs.getFloat("tripSec", 0);
        player = Player.get(this);
        updater = new Updater(this);
        wifi = new Wifi(this);
        phone = new PhoneLink(this);
        radio = Radio.get(this);
        m.version = Running.name(this);
        String before = prefs.getString("version", m.version);
        prefs.edit().putString("version", m.version).apply();
        if (!before.equals(m.version)) Toast.makeText(this, "Updated to Dash " + m.version, Toast.LENGTH_LONG).show();
        try {
            faults = new Faults(Running.assets(this).open("faults.txt"));
        } catch (IOException e) {
            faults = new Faults();
        }
        view = new DashView(this, this);
        setContentView(view);
        gps = (LocationManager) getSystemService(LOCATION_SERVICE);
        turn();
        light();
    }

    @Override protected void onStart() {
        super.onStart();
        visible = true;
        startedAt = Car.now();
        registerReceiver(recents, new IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS));
        registerReceiver(power, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (gps.getAllProviders().contains(LocationManager.GPS_PROVIDER))
            gps.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500, 0, this);
        try {
            tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 90);
        } catch (RuntimeException e) {
            tone = null;  // no beeps, but the colours still warn
        }
        BlackBox.showing = true;
        BlackBox.start(this);
        wifi.start();
        phone.start();
        fmApp = findFm();
        wasOnline = false;
        touchedAt = Car.now();
        demoStart = Car.now();
        last = 0;
        connect();
        findSongs();
        handler.post(this);
    }

    @Override protected void onResume() {
        super.onResume();
        m.home = isHome();
        busy = false;
    }

    @Override protected void onPause() {
        busy = true;
        super.onPause();
    }

    @Override public void onUserInteraction() { touchedAt = Car.now(); }

    @Override protected void onStop() {
        visible = false;
        BlackBox.showing = false;
        BlackBox.rpm = Float.NaN;
        wifi.stop();
        phone.stop();
        if (talk != null) talk.end();
        talk = null;
        handler.removeCallbacks(this);
        saveTrip();
        if (link != null) link.end();
        link = null;
        gps.removeUpdates(this);
        unregisterReceiver(power);
        unregisterReceiver(recents);
        if (tone != null) tone.release();
        tone = null;
        super.onStop();
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        // The home button. From another app it only comes back here.
        boolean here = m.page == Model.DRIVE && i.hasCategory(Intent.CATEGORY_HOME) && Car.now() - startedAt > 1500;
        go(Model.DRIVE);
        if (here) tap(DashView.playId(m.source()));
    }

    @Override public void onBackPressed() {
        if (m.page > Model.STYLE) go(Model.ENGINE);
        else if (m.page >= Model.ENGINE) go(Model.MENU);
        else if (m.page != Model.DRIVE) go(Model.DRIVE);
        else if (!isHome()) super.onBackPressed();
        else tap(DashView.NIGHT);
    }

    // The phone's own buttons, so that the common things can be done by feel.

    /** The third button under the screen: round the driving screens on the move, or the menu when parked. */
    private void thirdButton() {
        boolean driving = !Float.isNaN(m.kmh) && m.kmh > 5;
        if (!driving) go(m.page == Model.MENU ? Model.DRIVE : Model.MENU);
        else go(m.page == Model.DRIVE ? Model.RADIO : m.page == Model.RADIO ? Model.MUSIC : Model.DRIVE);
    }

    private final BroadcastReceiver recents = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            // Android keeps this button for its list of recent apps, but says so first, and the list can be closed again.
            if (!"recentapps".equals(i.getStringExtra("reason"))) return;
            thirdButton();
            handler.postDelayed(new Runnable() {
                @Override public void run() { sendBroadcast(new Intent(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)); }
            }, 150);
        }
    };

    private static boolean volume(int key) { return key == KeyEvent.KEYCODE_VOLUME_UP || key == KeyEvent.KEYCODE_VOLUME_DOWN; }

    @Override public boolean onKeyDown(int key, KeyEvent e) {
        if (volume(key)) {
            e.startTracking();
            return true;
        }
        if (key != KeyEvent.KEYCODE_MENU) return super.onKeyDown(key, e);
        if (e.getRepeatCount() == 0) thirdButton();
        return true;
    }

    /** Holding a volume button skips to the next or last song or station. */
    @Override public boolean onKeyLongPress(int key, KeyEvent e) {
        if (!volume(key)) return super.onKeyLongPress(key, e);
        boolean on = key == KeyEvent.KEYCODE_VOLUME_UP;
        int from = m.source();
        if (from == Model.FROM_PHONE) press(on ? "next" : "prev");
        else if (from == Model.FROM_RADIO) radio.step(on ? 1 : -1);
        else if (on) player.next();
        else player.back();
        return true;
    }

    @Override public boolean onKeyUp(int key, KeyEvent e) {
        if (!volume(key)) return super.onKeyUp(key, e);
        if (e.isTracking() && !e.isCanceled()) ((AudioManager) getSystemService(AUDIO_SERVICE)).adjustStreamVolume(AudioManager.STREAM_MUSIC,
                key == KeyEvent.KEYCODE_VOLUME_UP ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
        return true;
    }

    private boolean isHome() {
        ResolveInfo r = getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && r.activityInfo.packageName.equals(getPackageName());
    }

    private void openDrive(final int at) {
        deleteBy = 0;
        new AsyncTask<Void, Void, Drive>() {
            private int place, count;

            @Override protected Drive doInBackground(Void... v) {
                List<File> all = Drive.all(BlackBox.folder(MainActivity.this));
                count = all.size();
                place = Math.max(0, Math.min(at, count - 1));
                try {
                    return count == 0 ? null : Drive.read(all.get(place));
                } catch (IOException e) {
                    return null;
                }
            }

            @Override protected void onPostExecute(Drive d) {
                m.drive = d;
                m.driveAt = place;
                m.driveCount = count;
            }
        }.execute();
    }

    private void openMap() {
        if (m.drive == null) return;
        String at = String.format(Locale.US, "%.6f,%.6f", m.drive.lat, m.drive.lon);
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + at + "?q=" + at)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "This phone has no map app", Toast.LENGTH_SHORT).show();
        }
    }

    private void deleteDrive(long now) {
        if (m.drive == null) return;
        if (m.drive.file.equals(BlackBox.current())) {
            Toast.makeText(this, "This drive is still being saved", Toast.LENGTH_SHORT).show();
        } else if (now >= deleteBy) {
            deleteBy = now + 4000;
        } else {
            m.drive.file.delete();
            openDrive(m.driveAt);
        }
    }

    /** Android won't let an app make itself the start-up screen. It asks which one to use when home is pressed. */
    private void chooseHome() {
        if (isHome()) {
            Toast.makeText(this, "Dash already starts with the phone", Toast.LENGTH_SHORT).show();
            return;
        }
        Toast.makeText(this, "Pick Dash, then Always", Toast.LENGTH_LONG).show();
        startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    private void go(int page) {
        m.page = page;
        clearBy = deleteBy = 0;
        if (page == Model.DRIVES) openDrive(0);
    }

    private void findSongs() {
        new AsyncTask<Void, Void, List<Player.Song>>() {
            @Override protected List<Player.Song> doInBackground(Void... v) { return Player.scan(getApplicationContext()); }

            @Override protected void onPostExecute(List<Player.Song> s) { player.use(s); }
        }.execute();
    }

    /** Asks Android to look for new music, then fetches its list. */
    private void rescan() {
        Toast.makeText(this, "Looking for songs", Toast.LENGTH_SHORT).show();
        String[] places = {Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC).getPath(),
            Environment.getExternalStorageDirectory().getPath()};
        MediaScannerConnection.scanFile(this, places, null, null);
        handler.postDelayed(new Runnable() {
            @Override public void run() { findSongs(); }
        }, 3000);
    }

    private void connect() {
        if (link != null) link.end();
        link = null;
        car.forget();
        car.link = "NOT SET";
        String a = prefs.getString("plug", null);
        if (a == null || m.demo || !visible) return;
        link = new ObdLink(a, car);
        link.start();
    }

    private void turn() {
        setRequestedOrientation(portrait ? ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                : ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
    }

    private void light() {
        WindowManager.LayoutParams p = getWindow().getAttributes();
        p.screenBrightness = m.night ? 0.06f : 1f;
        getWindow().setAttributes(p);
    }

    private void saveTrip() {
        prefs.edit().putFloat("tripKm", (float) trip.km).putFloat("tripSec", (float) trip.movingSec).apply();
    }

    /** One refresh, ten times a second. */
    @Override public void run() {
        handler.postDelayed(this, FRAME_MS);
        long now = Car.now();
        double sec = last == 0 ? 0 : (now - last) / 1000.0;
        last = now;
        if (!m.demo) live(now);
        String address = prefs.getString("phone", null);
        if (address != null && (talk == null || !talk.address.equals(address))) {
            if (talk != null) talk.end();
            talk = new PhoneTalk(address, feed);
            talk.start();
        }
        feed.fill(m, now);
        if (m.demo) {
            demo.fill(m, (now - demoStart) / 1000.0);
            m.check = Demo.check();
        }
        // Stays on until the revs have clearly dropped, so it doesn't flicker at the edge.
        m.shifting = m.shiftAt > 0 && m.rpm >= (m.shifting ? m.shiftAt - 200 : m.shiftAt);
        // Two and a half flashes a second. Faster than three can set off seizures.
        m.flash = m.shifting && now / 200 % 2 == 0;
        m.trip = m.demo ? demoTrip : trip;
        m.trip.tick(m.kmh, sec);
        if (now - savedAt > 30000) {
            savedAt = now;
            saveTrip();
        }
        m.clock = time.format(new Date());
        m.clearArmed = now < clearBy;
        m.deleteArmed = now < deleteBy;
        BlackBox.rpm = car.get(Obd.RPM);
        File saving = BlackBox.current();
        m.recording = saving != null;
        // The distance on the main screen starts again by itself with each new drive.
        if (saving != null && !saving.getName().equals(prefs.getString("drive", ""))) {
            prefs.edit().putString("drive", saving.getName()).apply();
            trip.reset();
        }
        Player.Song s = player.current();
        m.songCount = player.songs.size();
        m.song = s == null ? "" : s.title;
        m.artist = s == null ? "" : s.artist;
        m.songPos = player.position();
        m.songLen = player.length();
        m.playing = player.playing;
        m.shuffle = player.shuffle;
        m.plug = prefs.getString("plugName", "Choose");
        m.hasPlug = prefs.contains("plug");
        wifi.tick(now);
        if (now - onlineAt > 2000) {
            onlineAt = now;
            boolean online = Net.online(this);
            if (online && !wasOnline) updater.connected(now);
            wasOnline = online;
        }
        phone.tick(now, wasOnline);
        if (!m.linked) musicFrom = 0;
        m.fromPhone = m.linked && (musicFrom == 0 ? m.songCount == 0 || m.phoneOn && !m.playing : musicFrom == Model.FROM_PHONE);
        updater.tick(now);
        offerUpdate(now);
        m.wifi = wifi.state;
        m.phone = m.linked ? "Linked" : phone.state;
        m.station = radio.current().name;
        m.radioState = radio.state;
        m.radioOn = radio.on;
        m.preset = radio.preset();
        m.fm = fmApp != null;
        if (m.stations.length == 0) nameStations();
        m.update = updater.state;
        m.updateReady = updater.ready();
        m.mount = portrait ? "Upright" : "Sideways";
        diagnose(now);
        if (!m.demo) warn(now);
        view.show(m);
    }

    private void live(long now) {
        m.rpm = car.get(Obd.RPM);
        m.coolant = car.get(Obd.COOLANT);
        m.volts = car.get(Obd.VOLTS);
        m.load = car.get(Obd.LOAD);
        m.fuel = car.get(Obd.FUEL);
        m.intake = car.get(Obd.INTAKE);
        boolean fresh = fix != null && now - fixAt < 3000;
        m.kmh = car.get(Obd.SPEED);
        if (Float.isNaN(m.kmh)) {
            if (fresh && fix.hasSpeed()) m.kmh = fix.getSpeed() < 0.7f ? 0 : fix.getSpeed() * 3.6f;
        }
        m.link = car.link;
        m.stored = car.stored();
        m.pending = car.pending();
        m.codeState = car.codeState();
        m.check = car.check();
        m.checkState = car.checkState();
    }

    /** Works out what the car's readings mean, and which one thing is worth saying. */
    private void diagnose(long now) {
        m.health.update(now, m.rpm, m.coolant, m.volts);
        if (!m.stored.equals(shownStored) || !m.pending.equals(shownPending)) {
            shownStored = m.stored;
            shownPending = m.pending;
            List<Faults.Fault> all = new ArrayList<Faults.Fault>();
            for (String c : m.stored) all.add(faults.get(c, false));
            for (String c : m.pending) all.add(faults.get(c, true));
            m.faults = all;
        }
        if (m.page == Model.ENGINE && !m.demo && !m.stored.isEmpty()) prefs.edit().putString("seenFaults", m.stored.toString()).apply();
        Health h = m.health;
        m.adviceLevel = Math.max(h.tempLevel, h.batteryLevel);
        m.advice = m.adviceLevel == 0 ? "" : h.tempLevel == m.adviceLevel ? h.tempAdvice : h.batteryAdvice;
        if (m.adviceLevel > 0 || !m.hasRevs() || m.kmh > 5) return;
        // A new fault can wait until the car is standing still.
        String seen = m.demo ? "" : prefs.getString("seenFaults", "");
        for (Faults.Fault f : m.faults) {
            if (f.pending || seen.contains(f.code)) continue;
            m.advice = "New fault: " + f.title;
            m.adviceLevel = 1;
            return;
        }
    }

    private void warn(long now) {
        if (m.speeding()) {
            if (!wasSpeeding) beep(ToneGenerator.TONE_PROP_BEEP2);
            wasSpeeding = true;
        } else if (m.speed(m.kmh) < m.alertAt - 2) wasSpeeding = false;
        if ((m.health.tempLevel == 2 || m.health.batteryLevel == 2) && now - hotBeepAt > 15000) {
            hotBeepAt = now;
            beep(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD);
        }
    }

    private void beep(int t) { if (tone != null) tone.startTone(t, 400); }

    @Override public void tap(int id) {
        if (id >= DashView.PRESET && id < DashView.PRESET + Radio.PRESETS) {
            int i = id - DashView.PRESET;
            if (radio.on && radio.preset() == i) radio.stop();
            else radio.play(radio.stations.get(i));
            return;
        }
        if (id >= DashView.LOOK && id < DashView.LOOK + Style.ALL.length) {
            m.style = id - DashView.LOOK;
            prefs.edit().putInt("style", m.style).apply();
            return;
        }
        if (id >= DashView.FAULT && id < DashView.FAULT + m.faults.size()) {
            m.fault = m.faults.get(id - DashView.FAULT);
            go(Model.FAULT);
            return;
        }
        if (id < DashView.TABS) {
            go(id);
            return;
        }
        long now = Car.now();
        SharedPreferences.Editor e = prefs.edit();
        switch (id) {
            case DashView.OLDER: openDrive(m.driveAt + 1); break;
            case DashView.NEWER: openDrive(m.driveAt - 1); break;
            case DashView.MAP: openMap(); break;
            case DashView.DELETE: deleteDrive(now); break;
            case DashView.RESCAN: rescan(); break;
            case DashView.ENGINE: go(Model.ENGINE); break;
            case DashView.CHECK:
                go(Model.CHECK);
                if (m.demo) break;
                car.setCheck(null, link == null ? "Choose your plug first" : "Asking the car…");
                if (link != null) link.check();
                break;
            case DashView.STYLE: go(Model.STYLE); break;
            case DashView.CODES_READ:
                if (m.demo) demo = new Demo();
                else if (link == null) car.setCodeState("Choose your plug in Menu first");
                else {
                    car.setCodeState("Reading…");
                    link.readCodes();
                }
                break;
            case DashView.CODES_CLEAR:
                if (now >= clearBy) clearBy = now + 4000;
                else {
                    clearBy = 0;
                    if (m.demo) demo.clear();
                    else if (link == null) car.setCodeState("Choose your plug in Menu first");
                    else {
                        car.setCodeState("Clearing…");
                        link.clearCodes();
                    }
                }
                break;
            case DashView.PREV:
                if (m.fromPhone) press("prev");
                else player.back();
                break;
            case DashView.PLAY:
                if (m.fromPhone && m.page == Model.MUSIC) press("play");
                else player.toggle();
                break;
            case DashView.NEXT:
                if (m.fromPhone) press("next");
                else player.next();
                break;
            case DashView.PHONE_PLAY: press("play"); break;
            case DashView.MUSIC_FROM: musicFrom = m.fromPhone ? Model.FROM_HERE : Model.FROM_PHONE; break;
            case DashView.NOTE: feed.hideNote(); break;
            case DashView.SHUFFLE: player.setShuffle(!player.shuffle); break;
            case DashView.SONGS: pickSong(); break;
            case DashView.PLUG: pickPlug(); break;
            case DashView.DEMO: setDemo(!m.demo); break;
            case DashView.UNITS:
                m.mph = !m.mph;
                m.alertAt = 0;
                e.putBoolean("mph", m.mph).putInt("alert", 0).apply();
                break;
            case DashView.REDLINE:
                m.redline = after(REDLINES, m.redline);
                e.putInt("redline", m.redline).apply();
                break;
            case DashView.ALERT:
                m.alertAt = after(m.mph ? ALERTS_MPH : ALERTS_KMH, m.alertAt);
                e.putInt("alert", m.alertAt).apply();
                break;
            case DashView.NIGHT:
                m.night = !m.night;
                e.putBoolean("night", m.night).apply();
                light();
                break;
            case DashView.MOUNT:
                portrait = !portrait;
                e.putBoolean("portrait", portrait).apply();
                turn();
                break;
            case DashView.APPS: pickApp(); break;
            case DashView.UPDATE: update(); break;
            case DashView.WIFI: startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS)); break;
            case DashView.HOME: chooseHome(); break;
            case DashView.PHONE: pickPhone(); break;
            case DashView.RADIO_PLAY: radio.toggle(); break;
            case DashView.FIND: findStation(); break;
            case DashView.FM: openFm(); break;
            case DashView.SHIFT:
                m.shiftAt = after(SHIFTS, m.shiftAt);
                e.putInt("shift", m.shiftAt).apply();
                break;
            default:
        }
    }

    private void press(String what) { if (talk != null) talk.press(what); }

    private void nameStations() {
        String[] n = new String[radio.stations.size()];
        for (int i = 0; i < n.length; i++) n[i] = radio.stations.get(i).name;
        m.stations = n;
    }

    /** Puts an update on by itself when nobody is using the phone. If Android has to ask, it does so once for each version. */
    private void offerUpdate(long now) {
        if (!updater.ready() || busy || radio.on || player.playing || now - touchedAt < 15000 || moving(now)) return;
        if (BlackBox.current() != null) return;
        if (updater.quiet()) {
            restart();
            return;
        }
        if (updater.waiting().equals(prefs.getString("offered", ""))) return;
        prefs.edit().putString("offered", updater.waiting()).apply();
        startActivity(updater.install());
    }

    /** Comes straight back as the new version. */
    private void restart() {
        saveTrip();
        PendingIntent again = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_CANCEL_CURRENT);
        ((AlarmManager) getSystemService(ALARM_SERVICE)).set(AlarmManager.RTC, System.currentTimeMillis() + 300, again);
        finish();
        System.exit(0);
    }

    private boolean moving(long now) {
        return car.get(Obd.SPEED) > 0 || (fix != null && now - fixAt < 5000 && fix.getSpeed() > 1.5f);
    }

    /** Only the maker's own app can work the FM tuner. It needs a lead in the headphone socket as its aerial. */
    private Intent findFm() {
        Intent i = new Intent(Intent.ACTION_MAIN).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .setComponent(new ComponentName("com.mediatek.FMRadio", "com.mediatek.FMRadio.FMRadioActivity"));
        return getPackageManager().resolveActivity(i, 0) == null ? null : i;
    }

    private void openFm() {
        if (fmApp == null) return;
        radio.stop();
        player.pause();
        try {
            startActivity(fmApp);
        } catch (RuntimeException e) {
            Toast.makeText(this, "FM Radio would not open", Toast.LENGTH_SHORT).show();
        }
    }

    /** Shows a list or question with Android's blue swapped for the style's colour. */
    private void show(AlertDialog d) {
        int color = Style.ALL[m.style].onDark();
        d.show();
        View title = d.findViewById(getResources().getIdentifier("alertTitle", "id", "android"));
        if (title instanceof TextView) ((TextView) title).setTextColor(color);
        View line = d.findViewById(getResources().getIdentifier("titleDivider", "id", "android"));
        if (line != null) line.setBackgroundColor(color);
        if (d.getListView() == null) return;
        StateListDrawable press = new StateListDrawable();
        press.addState(new int[]{android.R.attr.state_pressed}, new ColorDrawable(color));
        d.getListView().setSelector(press);
    }

    private void findStation() {
        final EditText box = new EditText(this);
        box.setHint("Station name");
        box.setSingleLine();
        box.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        final AlertDialog d = new AlertDialog.Builder(this).setTitle("Find a station").setView(box)
                .setPositiveButton("Search", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface x, int i) {
                        String q = box.getText().toString().trim();
                        if (q.length() > 0) search(q);
                    }
                }).setNegativeButton("Cancel", null).create();
        d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        if (box.getBackground() != null) box.getBackground().setColorFilter(Style.ALL[m.style].onDark(), PorterDuff.Mode.SRC_ATOP);
        show(d);
    }

    private void search(final String q) {
        Toast.makeText(this, "Searching…", Toast.LENGTH_SHORT).show();
        new AsyncTask<Void, Void, List<Radio.Station>>() {
            @Override protected List<Radio.Station> doInBackground(Void... v) { return Radio.search(getApplicationContext(), q); }

            @Override protected void onPostExecute(List<Radio.Station> s) {
                if (!visible) return;
                if (s == null) Toast.makeText(MainActivity.this, "Can't reach the station list", Toast.LENGTH_LONG).show();
                else if (s.isEmpty()) Toast.makeText(MainActivity.this, "Nothing found that this phone can play", Toast.LENGTH_LONG).show();
                else pickStation(s);
            }
        }.execute();
    }

    private void pickStation(final List<Radio.Station> found) {
        String[] names = new String[found.size()];
        for (int i = 0; i < names.length; i++) names[i] = found.get(i).name;
        show(new AlertDialog.Builder(this).setTitle("Play").setItems(names, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int i) {
                radio.play(found.get(i));
                if (radio.preset() < 0) keepStation(found.get(i));
            }
        }).create());
    }

    private void keepStation(final Radio.Station s) {
        show(new AlertDialog.Builder(this).setTitle("Swap a button for " + s.name + "?")
                .setItems(m.stations, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        radio.save(i, s);
                        nameStations();
                    }
                }).setNegativeButton("Just play it", null).create());
    }

    private void pickPhone() {
        final List<BluetoothDevice> found = phone.phones();
        String[] names = new String[found.size() + 1];
        for (int i = 0; i < found.size(); i++) names[i] = PhoneLink.name(found.get(i));
        names[found.size()] = "Pair a phone…";
        show(new AlertDialog.Builder(this).setTitle("Which phone is yours?").setItems(names, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int i) {
                if (i == found.size()) startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                else phone.use(found.get(i));
            }
        }).create());
    }

    private void update() {
        if (!updater.ready()) updater.check();
        else if (!m.demo && m.kmh > 5) Toast.makeText(this, "Stop the car first", Toast.LENGTH_SHORT).show();
        else if (updater.quiet()) restart();
        else startActivity(updater.install());
    }

    private static int after(int[] list, int v) {
        for (int i = 0; i < list.length; i++) if (list[i] == v) return list[(i + 1) % list.length];
        return list[0];
    }

    private void setDemo(boolean on) {
        m.demo = on;
        prefs.edit().putBoolean("demoOn", on).apply();
        demo = new Demo();
        demoTrip = new Trip();
        demoStart = Car.now();
        connect();
    }

    private void pickPlug() {
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (a == null) return;
        if (!a.isEnabled()) {
            a.enable();
            Toast.makeText(this, "Turning Bluetooth on. Tap again in a moment.", Toast.LENGTH_LONG).show();
            return;
        }
        final List<BluetoothDevice> found = new ArrayList<BluetoothDevice>(a.getBondedDevices());
        String[] names = new String[found.size() + 1];
        for (int i = 0; i < found.size(); i++) names[i] = name(found.get(i));
        names[found.size()] = "Pair a new plug…";
        show(new AlertDialog.Builder(this).setTitle("Choose your OBD2 plug")
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) {
                        if (i == found.size()) {
                            startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS));
                            return;
                        }
                        prefs.edit().putString("plug", found.get(i).getAddress())
                                .putString("plugName", name(found.get(i))).apply();
                        setDemo(false);
                    }
                }).create());
    }

    private static String name(BluetoothDevice d) { return d.getName() == null ? d.getAddress() : d.getName(); }

    private void pickSong() {
        if (player.songs.isEmpty()) return;
        // Kept as its own list, since a rescan can replace the player's one while this is open.
        final List<Player.Song> list = player.songs;
        String[] names = new String[list.size()];
        for (int i = 0; i < names.length; i++) {
            Player.Song s = list.get(i);
            names[i] = s.artist.length() == 0 ? s.title : s.title + ", " + s.artist;
        }
        show(new AlertDialog.Builder(this).setTitle("Songs").setItems(names, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int i) {
                for (int n = 0; n < player.songs.size(); n++)
                    if (player.songs.get(n).id == list.get(i).id) { player.play(n); return; }
            }
        }).create());
    }

    private void pickApp() {
        final PackageManager pm = getPackageManager();
        final List<ResolveInfo> apps = new ArrayList<ResolveInfo>();
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0))
            if (!r.activityInfo.packageName.equals(getPackageName())) apps.add(r);
        Collections.sort(apps, new ResolveInfo.DisplayNameComparator(pm));
        String[] names = new String[apps.size()];
        for (int i = 0; i < names.length; i++) names[i] = apps.get(i).loadLabel(pm).toString();
        show(new AlertDialog.Builder(this).setTitle("Other apps").setItems(names, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int i) {
                ActivityInfo a = apps.get(i).activityInfo;
                try {
                    startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                            .setComponent(new ComponentName(a.packageName, a.name)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (RuntimeException e) {
                    Toast.makeText(MainActivity.this, "That app would not open", Toast.LENGTH_SHORT).show();
                }
            }
        }).create());
    }

    @Override public void onLocationChanged(Location l) {
        fix = l;
        fixAt = Car.now();
    }

    @Override public void onStatusChanged(String p, int s, Bundle b) { }

    @Override public void onProviderEnabled(String p) { }

    @Override public void onProviderDisabled(String p) { }
}
