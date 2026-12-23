package uk.tinker.dash;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.PowerManager;
import android.os.SystemClock;
import java.io.File;
import java.io.IOException;

/**
 * Saves every drive by itself, whatever is on the screen. Runs while the phone has power or Dash is showing.
 * Drives stay in the app's private storage. Nothing sends them anywhere.
 */
public final class BlackBox extends Service implements LocationListener, Runnable {
    /** Revs from the plug, or NaN. */
    static volatile float rpm = Float.NaN;
    /** Whether Dash is on the screen. */
    static volatile boolean showing;
    private static volatile Recorder recorder;
    private HandlerThread thread;
    private Handler handler;
    private PowerManager.WakeLock awake;

    static File folder(Context c) { return new File(c.getFilesDir(), "drives"); }

    /** The drive being saved, or null. */
    static File current() {
        Recorder r = recorder;
        return r == null ? null : r.current;
    }

    static void start(Context c) { c.startService(new Intent(c, BlackBox.class)); }

    /** Starts it when the car powers up, even if Dash isn't showing. */
    public static final class Power extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) { start(c); }
    }

    @Override public void onCreate() {
        startForeground(2, new Notification.Builder(this).setSmallIcon(R.drawable.icon)
                .setContentTitle("Dash").setContentText("Drives save themselves")
                .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), 0)).build());
        awake = ((PowerManager) getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "blackbox");
        awake.acquire();
        recorder = new Recorder(folder(this));
        thread = new HandlerThread("blackbox");
        thread.start();
        handler = new Handler(thread.getLooper());
        LocationManager gps = (LocationManager) getSystemService(LOCATION_SERVICE);
        if (gps.getAllProviders().contains(LocationManager.GPS_PROVIDER))
            gps.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this, thread.getLooper());
        handler.postDelayed(this, 5000);
    }

    @Override public int onStartCommand(Intent i, int flags, int id) { return START_STICKY; }

    @Override public void onDestroy() {
        ((LocationManager) getSystemService(LOCATION_SERVICE)).removeUpdates(this);
        final Recorder r = recorder;
        recorder = null;
        handler.removeCallbacks(this);
        handler.post(new Runnable() {
            @Override public void run() {
                try {
                    r.finish(SystemClock.elapsedRealtime());
                } catch (IOException e) { /* what was written so far is kept */ }
            }
        });
        thread.quitSafely();
        awake.release();
    }

    /** Every five seconds: has the car stopped, and is this still needed? */
    @Override public void run() {
        Recorder r = recorder;
        if (r == null) return;
        Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        boolean powered = b != null && b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
        try {
            r.tick(SystemClock.elapsedRealtime(), powered);
        } catch (IOException e) { /* storage is full or failing: nothing useful to do while driving */ }
        if (!powered && !showing && r.current == null) stopSelf();
        else handler.postDelayed(this, 5000);
    }

    @Override public void onLocationChanged(Location l) {
        Recorder r = recorder;
        if (r == null || !l.hasSpeed()) return;
        long now = l.getElapsedRealtimeNanos() / 1000000;
        try {
            r.fix(System.currentTimeMillis(), now > 0 ? now : SystemClock.elapsedRealtime(), l.getLatitude(), l.getLongitude(),
                    l.getSpeed(), l.hasAccuracy() ? l.getAccuracy() : 30, rpm);
        } catch (IOException e) { /* as above */ }
    }

    @Override public void onStatusChanged(String p, int s, Bundle b) { }

    @Override public void onProviderEnabled(String p) { }

    @Override public void onProviderDisabled(String p) { }

    @Override public IBinder onBind(Intent i) { return null; }
}
