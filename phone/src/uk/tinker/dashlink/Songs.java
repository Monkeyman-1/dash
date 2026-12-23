package uk.tinker.dashlink;

import android.content.ComponentName;
import android.content.Context;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.view.KeyEvent;
import java.util.List;
import org.json.JSONException;
import org.json.JSONObject;

/** Follows whichever music app is playing, and presses its buttons. */
final class Songs implements MediaSessionManager.OnActiveSessionsChangedListener {
    interface Heard { void song(JSONObject o); }

    private final MediaSessionManager sessions;
    private final AudioManager audio;
    private final ComponentName me;
    private final Handler main = new Handler();
    private final Heard heard;
    private List<MediaController> all;
    private MediaController now;
    private final MediaController.Callback changes = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata m) { tell(); }
        @Override public void onPlaybackStateChanged(PlaybackState s) { choose(); }
        @Override public void onSessionDestroyed() { choose(); }
    };

    Songs(Context c, ComponentName listener, Heard heard) {
        sessions = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
        audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        me = listener;
        this.heard = heard;
    }

    void start() {
        sessions.addOnActiveSessionsChangedListener(this, me, main);
        onActiveSessionsChanged(sessions.getActiveSessions(me));
    }

    void stop() {
        sessions.removeOnActiveSessionsChangedListener(this);
        listen(null);
    }

    @Override public void onActiveSessionsChanged(List<MediaController> list) { listen(list); }

    private void listen(List<MediaController> list) {
        if (all != null) for (MediaController c : all) c.unregisterCallback(changes);
        all = list;
        if (all == null) return;
        for (MediaController c : all) c.registerCallback(changes, main);
        choose();
    }

    private static boolean playing(MediaController c) {
        PlaybackState s = c.getPlaybackState();
        return s != null && (s.getState() == PlaybackState.STATE_PLAYING || s.getState() == PlaybackState.STATE_BUFFERING);
    }

    /** The one that's playing, or else the one that was, or else the first with a song. */
    private void choose() {
        MediaController best = null;
        for (MediaController c : all) if (best == null && playing(c)) best = c;
        if (best == null && now != null)
            for (MediaController c : all) if (c.getSessionToken().equals(now.getSessionToken())) best = c;
        for (MediaController c : all) if (best == null && c.getMetadata() != null) best = c;
        now = best;
        tell();
    }

    void tell() {
        try {
            JSONObject o = new JSONObject().put("t", "song").put("title", "").put("artist", "").put("on", false).put("at", 0).put("len", 0);
            MediaMetadata m = now == null ? null : now.getMetadata();
            if (m != null) {
                CharSequence title = m.getText(MediaMetadata.METADATA_KEY_TITLE), artist = m.getText(MediaMetadata.METADATA_KEY_ARTIST);
                if (title == null) title = m.getText(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
                if (artist == null) artist = m.getText(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
                o.put("title", title == null ? "" : Reader.cut(Reader.plain(title.toString()), 60));
                o.put("artist", artist == null ? "" : Reader.cut(Reader.plain(artist.toString()), 60));
                o.put("len", Math.max(0, m.getLong(MediaMetadata.METADATA_KEY_DURATION)));
            }
            PlaybackState s = now == null ? null : now.getPlaybackState();
            if (s != null) {
                long at = s.getPosition();
                if (s.getState() == PlaybackState.STATE_PLAYING)
                    at += (long) ((android.os.SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime()) * s.getPlaybackSpeed());
                o.put("on", playing(now)).put("at", Math.max(0, at));
            }
            heard.song(o);
        } catch (JSONException e) { /* can't happen with these values */ }
    }

    void press(String what) {
        if (now == null) {
            // Wakes up whichever music app was used last.
            if (what.equals("play")) key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
            return;
        }
        MediaController.TransportControls t = now.getTransportControls();
        if (what.equals("next")) t.skipToNext();
        else if (what.equals("prev")) t.skipToPrevious();
        else if (what.equals("play")) {
            if (playing(now)) t.pause();
            else t.play();
        }
    }

    private void key(int code) {
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        audio.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
    }
}
