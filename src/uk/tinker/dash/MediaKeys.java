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
