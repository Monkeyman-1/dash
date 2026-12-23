package uk.tinker.dash;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.view.KeyEvent;

/** Play, pause and skip from a Bluetooth car radio or steering wheel. */
public final class MediaKeys extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        KeyEvent k = i.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
        if (k == null || k.getAction() != KeyEvent.ACTION_DOWN || k.getRepeatCount() > 0) return;
        Radio r = Radio.get(c);
        // The buttons belong to whichever played last.
        if (c.getSharedPreferences("dash", 0).getBoolean("radioLast", false)) {
            switch (k.getKeyCode()) {
                case KeyEvent.KEYCODE_MEDIA_PLAY: if (!r.on) r.toggle(); break;
                case KeyEvent.KEYCODE_MEDIA_PAUSE: case KeyEvent.KEYCODE_MEDIA_STOP: r.stop(); break;
                case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: case KeyEvent.KEYCODE_HEADSETHOOK: r.toggle(); break;
                case KeyEvent.KEYCODE_MEDIA_NEXT: r.step(1); break;
                case KeyEvent.KEYCODE_MEDIA_PREVIOUS: r.step(-1); break;
                default:
            }
            return;
        }
        Player p = Player.get(c);
        switch (k.getKeyCode()) {
            case KeyEvent.KEYCODE_MEDIA_PLAY: if (!p.playing) p.toggle(); break;
            case KeyEvent.KEYCODE_MEDIA_PAUSE: case KeyEvent.KEYCODE_MEDIA_STOP: p.pause(); break;
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: case KeyEvent.KEYCODE_HEADSETHOOK: p.toggle(); break;
            case KeyEvent.KEYCODE_MEDIA_NEXT: p.next(); break;
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS: p.back(); break;
            default:
        }
    }
}
