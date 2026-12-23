package uk.tinker.dash;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.os.IBinder;

/** Stops Android closing the app while music plays behind something else. */
public final class MusicService extends Service {
    // Bluetooth dropped or the lead was pulled out: pause rather than blare from the phone's own speaker.
    private final BroadcastReceiver unplugged = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            Player.get(c).pause();
            Radio.get(c).stop();
        }
    };

    @Override public void onCreate() {
        registerReceiver(unplugged, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
        startForeground(1, new Notification.Builder(this).setSmallIcon(R.drawable.icon)
                .setContentTitle("Dash").setContentText("Playing")
                .setContentIntent(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), 0)).build());
    }

    @Override public int onStartCommand(Intent i, int flags, int id) { return START_NOT_STICKY; }

    @Override public void onDestroy() { unregisterReceiver(unplugged); }

    @Override public IBinder onBind(Intent i) { return null; }
}
