package uk.tinker.dash;

import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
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
import android.graphics.PixelFormat;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.os.AsyncTask;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.provider.Settings;
import android.view.Surface;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.Toast;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class MainActivity extends Activity implements DashView.Actions, SensorEventListener, LocationListener, Runnable {
    private static final int FRAME_MS = 100;
    private static final int[] REDLINES = {4500, 5000, 5500, 6000, 6500, 7000, 7500, 8000};
    private static final int[] ALERTS_MPH = {0, 20, 30, 40, 50, 60, 70};
    private static final int[] ALERTS_KMH = {0, 30, 50, 60, 80, 90, 100, 110, 120, 130};
    private static final float KNOCK_G = 2.0f;

    private final Handler handler = new Handler();
    private final SimpleDateFormat time = new SimpleDateFormat("HH:mm", Locale.UK);
    private final Car car = new Car();
    private final GForce g = new GForce();
    private final Trip trip = new Trip();
    private final Model m = new Model();
    private Demo demo = new Demo();
    private Trip demoTrip = new Trip();
    private SharedPreferences prefs;
    private DashView view;
    private DashCam cam;
    private Player player;
    private Updater updater;
    private Wifi wifi;
    private ObdLink link;
    private SensorManager sensors;
    private LocationManager gps;
    private ToneGenerator tone;
    private Location fix;
    private long fixAt, last, demoStart, resetBy, clearBy, savedAt, hotBeepAt, bumpAt;
    private boolean recording, wasSpeeding, portrait, visible;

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
        m.demo = prefs.getBoolean("demo", true);
        m.mph = prefs.getBoolean("mph", true);
        m.night = prefs.getBoolean("night", false);
        m.redline = prefs.getInt("redline", 5500);
        m.alertAt = prefs.getInt("alert", 0);
        m.camSound = prefs.getBoolean("camSound", false);
        portrait = prefs.getBoolean("portrait", false);
        trip.km = prefs.getFloat("tripKm", 0);
        trip.movingSec = prefs.getFloat("tripSec", 0);
        trip.maxKmh = prefs.getFloat("tripMax", 0);
        cam = new DashCam(this);
        player = Player.get(this);
        updater = new Updater(this);
        wifi = new Wifi(this);
        try {
            m.version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            m.version = "";
        }
        Preview preview = new Preview(this);
        preview.getHolder().setFormat(PixelFormat.OPAQUE);
        preview.getHolder().addCallback(cam);
        view = new DashView(this, this);
        FrameLayout f = new FrameLayout(this);
        f.addView(preview, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER));
        f.addView(view);
        setContentView(f);
        sensors = (SensorManager) getSystemService(SENSOR_SERVICE);
        gps = (LocationManager) getSystemService(LOCATION_SERVICE);
        turn();
        light();
    }

    @Override protected void onStart() {
        super.onStart();
        visible = true;
        registerReceiver(power, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        Sensor s = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (s != null) sensors.registerListener(this, s, SensorManager.SENSOR_DELAY_GAME);
        if (gps.getAllProviders().contains(LocationManager.GPS_PROVIDER))
            gps.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500, 0, this);
        try {
            tone = new ToneGenerator(AudioManager.STREAM_MUSIC, 90);
        } catch (RuntimeException e) {
            tone = null;  // no beeps, but the colours still warn
        }
        wifi.start();
        demoStart = Car.now();
        last = 0;
        connect();
        camera();
        findSongs();
        handler.post(this);
    }

    @Override protected void onResume() {
        super.onResume();
        m.home = isHome();
    }

    @Override protected void onStop() {
        visible = false;
        wifi.stop();
        handler.removeCallbacks(this);
        saveTrip();
        recording = false;
        camera();
        if (link != null) link.end();
        link = null;
        gps.removeUpdates(this);
        sensors.unregisterListener(this);
        unregisterReceiver(power);
        if (tone != null) tone.release();
        tone = null;
        super.onStop();
    }

    @Override protected void onDestroy() {
        cam.end();
        super.onDestroy();
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        go(Model.DRIVE);
    }

    @Override public void onBackPressed() {
        if (m.page != Model.DRIVE) go(Model.DRIVE);
        else if (!isHome()) super.onBackPressed();
    }

    private boolean isHome() {
        ResolveInfo r = getPackageManager().resolveActivity(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY);
        return r != null && r.activityInfo.packageName.equals(getPackageName());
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
        resetBy = clearBy = 0;
        camera();
    }

    private void findSongs() {
        new AsyncTask<Void, Void, List<Player.Song>>() {
            @Override protected List<Player.Song> doInBackground(Void... v) { return Player.scan(getApplicationContext()); }

            @Override protected void onPostExecute(List<Player.Song> s) { player.use(s); }
        }.execute();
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

    private void camera() {
        int d = 0;
        switch (getWindowManager().getDefaultDisplay().getRotation()) {
            case Surface.ROTATION_90: d = 90; break;
            case Surface.ROTATION_180: d = 180; break;
            case Surface.ROTATION_270: d = 270; break;
            default:
        }
        cam.set(visible && m.page == Model.CAM, visible && recording, m.camSound, d);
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
        prefs.edit().putFloat("tripKm", (float) trip.km).putFloat("tripSec", (float) trip.movingSec)
                .putFloat("tripMax", trip.maxKmh).apply();
    }

    /** One refresh, ten times a second. */
    @Override public void run() {
        handler.postDelayed(this, FRAME_MS);
        long now = Car.now();
        double sec = last == 0 ? 0 : (now - last) / 1000.0;
        last = now;
        if (m.demo) demo.fill(m, (now - demoStart) / 1000.0);
        else live(now);
        m.trip = m.demo ? demoTrip : trip;
        m.trip.tick(m.kmh, sec);
        if (now - savedAt > 30000) {
            savedAt = now;
            saveTrip();
        }
        m.clock = time.format(new Date());
        m.resetArmed = now < resetBy;
        m.clearArmed = now < clearBy;
        Player.Song s = player.current();
        m.songCount = player.songs.size();
        m.song = s == null ? "" : s.title;
        m.artist = s == null ? "" : s.artist;
        m.songPos = player.position();
        m.songLen = player.length();
        m.playing = player.playing;
        m.shuffle = player.shuffle;
        m.camOpen = cam.open;
        m.recording = cam.recording;
        m.camState = cam.state;
        m.plug = prefs.getString("plugName", "Choose");
        if (wifi.tick(now)) updater.connected(now);
        updater.tick(now);
        m.wifi = wifi.state;
        m.update = updater.state;
        m.updateReady = updater.ready();
        m.mount = portrait ? "Upright" : "Sideways";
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
        m.gpsAccuracy = fresh && fix.hasAccuracy() ? fix.getAccuracy() : Float.NaN;
        m.altitude = fresh && fix.hasAltitude() ? (float) fix.getAltitude() : Float.NaN;
        // GPS direction is meaningless when standing still.
        m.heading = fresh && fix.hasBearing() && fix.getSpeed() > 1.5f ? fix.getBearing() : Float.NaN;
        m.kmh = car.get(Obd.SPEED);
        m.source = "OBD";
        if (Float.isNaN(m.kmh)) {
            m.source = "GPS";
            if (fresh && fix.hasSpeed()) m.kmh = fix.getSpeed() < 0.7f ? 0 : fix.getSpeed() * 3.6f;
        }
        m.gForward = g.forward;
        m.gRight = g.right;
        m.gPeak = g.peak;
        m.gReady = g.zeroed;
        m.link = car.link;
        m.stored = car.stored();
        m.pending = car.pending();
        m.codeState = car.codeState();
    }

    private void warn(long now) {
        if (m.speeding()) {
            if (!wasSpeeding) beep(ToneGenerator.TONE_PROP_BEEP2);
            wasSpeeding = true;
        } else if (m.speed(m.kmh) < m.alertAt - 2) wasSpeeding = false;
        if ((m.coolantLevel() == 2 || m.voltsLevel() == 2) && now - hotBeepAt > 15000) {
            hotBeepAt = now;
            beep(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD);
        }
    }

    private void beep(int t) { if (tone != null) tone.startTone(t, 400); }

    @Override public void tap(int id) {
        if (id < 7) {
            go(id);
            return;
        }
        long now = Car.now();
        SharedPreferences.Editor e = prefs.edit();
        switch (id) {
            case DashView.TRIP_RESET:
                if (now < resetBy) {
                    m.trip.reset();
                    resetBy = 0;
                    saveTrip();
                } else resetBy = now + 4000;
                break;
            case DashView.G_ZERO: g.zero(); break;
            case DashView.CODES_READ:
                if (m.demo) demo.read();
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
            case DashView.REC:
                recording = !cam.recording;
                camera();
                break;
            case DashView.PREV: player.back(); break;
            case DashView.PLAY: player.toggle(); break;
            case DashView.NEXT: player.next(); break;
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
            case DashView.SOUND:
                m.camSound = !m.camSound;
                e.putBoolean("camSound", m.camSound).apply();
                camera();
                break;
            case DashView.APPS: pickApp(); break;
            case DashView.UPDATE: update(); break;
            case DashView.WIFI: startActivity(new Intent(Settings.ACTION_WIFI_SETTINGS)); break;
            case DashView.HOME: chooseHome(); break;
            default:
        }
    }

    private void update() {
        if (!updater.ready()) updater.check();
        else if (!m.demo && m.kmh > 5) Toast.makeText(this, "Stop the car first", Toast.LENGTH_SHORT).show();
        else startActivity(updater.install());
    }

    private static int after(int[] list, int v) {
        for (int i = 0; i < list.length; i++) if (list[i] == v) return list[(i + 1) % list.length];
        return list[0];
    }

    private void setDemo(boolean on) {
        m.demo = on;
        prefs.edit().putBoolean("demo", on).apply();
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
        new AlertDialog.Builder(this).setTitle("Choose your OBD2 plug")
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
                }).show();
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
        new AlertDialog.Builder(this).setTitle("Songs").setItems(names, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int i) {
                for (int n = 0; n < player.songs.size(); n++)
                    if (player.songs.get(n).id == list.get(i).id) { player.play(n); return; }
            }
        }).show();
    }

    private void pickApp() {
        final PackageManager pm = getPackageManager();
        final List<ResolveInfo> apps = new ArrayList<ResolveInfo>();
        for (ResolveInfo r : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0))
            if (!r.activityInfo.packageName.equals(getPackageName())) apps.add(r);
        Collections.sort(apps, new ResolveInfo.DisplayNameComparator(pm));
        String[] names = new String[apps.size()];
        for (int i = 0; i < names.length; i++) names[i] = apps.get(i).loadLabel(pm).toString();
        new AlertDialog.Builder(this).setTitle("Other apps").setItems(names, new DialogInterface.OnClickListener() {
            @Override public void onClick(DialogInterface d, int i) {
                ActivityInfo a = apps.get(i).activityInfo;
                try {
                    startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                            .setComponent(new ComponentName(a.packageName, a.name)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (RuntimeException e) {
                    Toast.makeText(MainActivity.this, "That app would not open", Toast.LENGTH_SHORT).show();
                }
            }
        }).show();
    }

    @Override public void onSensorChanged(SensorEvent e) {
        g.sample(e.values[0], e.values[1], e.values[2]);
        long now = Car.now();
        if (g.zeroed && g.impact > KNOCK_G && now - bumpAt > 5000) {
            bumpAt = now;
            cam.bump();
        }
    }

    @Override public void onAccuracyChanged(Sensor s, int a) { }

    @Override public void onLocationChanged(Location l) {
        fix = l;
        fixAt = Car.now();
    }

    @Override public void onStatusChanged(String p, int s, Bundle b) { }

    @Override public void onProviderEnabled(String p) { }

    @Override public void onProviderDisabled(String p) { }

    @Override public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        camera();
    }
}
