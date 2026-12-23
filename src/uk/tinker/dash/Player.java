package uk.tinker.dash;

import android.content.ComponentName;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.PowerManager;
import android.provider.MediaStore;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Plays the songs Android has found on the phone and memory card. Android sends the sound to Bluetooth or the headphone socket. */
final class Player implements MediaPlayer.OnPreparedListener, MediaPlayer.OnCompletionListener,
        MediaPlayer.OnErrorListener, AudioManager.OnAudioFocusChangeListener {
    static final class Song {
        long id;
        String title, artist;
    }

    private static Player one;
    private final Context app;
    private final SharedPreferences prefs;
    private final AudioManager audio;
    private final Random random = new Random();
    List<Song> songs = new ArrayList<Song>();
    private MediaPlayer mp;
    private boolean ready, resume;
    private int at = -1, errors;
    boolean shuffle, playing;

    static Player get(Context c) {
        if (one == null) one = new Player(c.getApplicationContext());
        return one;
    }

    private Player(Context c) {
        app = c;
        prefs = c.getSharedPreferences("dash", 0);
        audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        shuffle = prefs.getBoolean("shuffle", false);
    }

    /** Slow on a big card, so call it off the main thread and pass the result to {@link #use}. */
    static List<Song> scan(Context c) {
        List<Song> out = new ArrayList<Song>();
        Cursor q = c.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST},
                MediaStore.Audio.Media.IS_MUSIC + "!=0", null, MediaStore.Audio.Media.TITLE + " COLLATE NOCASE");
        if (q == null) return out;
        try {
            while (q.moveToNext()) {
                Song s = new Song();
                s.id = q.getLong(0);
                s.title = q.getString(1) == null ? "Untitled" : q.getString(1);
                s.artist = q.getString(2) == null || q.getString(2).equals("<unknown>") ? "" : q.getString(2);
                out.add(s);
            }
        } finally {
            q.close();
        }
        return out;
    }

    void use(List<Song> found) {
        long id = at >= 0 ? songs.get(at).id : prefs.getLong("song", -1);
        songs = found;
        at = -1;
        for (int i = 0; i < found.size(); i++) if (found.get(i).id == id) at = i;
        if (at < 0) {
            if (playing || mp != null) stop();
            if (!found.isEmpty()) at = 0;
        }
    }

    Song current() { return at < 0 ? null : songs.get(at); }

    void play(int i) {
        if (songs.isEmpty()) return;
        at = (i + songs.size()) % songs.size();
        prefs.edit().putLong("song", current().id).putBoolean("radioLast", false).apply();
        Radio.get(app).stop();
        release();
        if (audio.requestAudioFocus(this, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
                != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            playing = false;
            return;
        }
        audio.registerMediaButtonEventReceiver(new ComponentName(app, MediaKeys.class));
        mp = new MediaPlayer();
        mp.setAudioStreamType(AudioManager.STREAM_MUSIC);
        mp.setWakeMode(app, PowerManager.PARTIAL_WAKE_LOCK);
        mp.setOnPreparedListener(this);
        mp.setOnCompletionListener(this);
        mp.setOnErrorListener(this);
        playing = true;
        try {
            mp.setDataSource(app, ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, current().id));
            mp.prepareAsync();
            app.startService(new Intent(app, MusicService.class));
        } catch (IOException e) {
            onError(mp, 0, 0);
        }
    }

    void toggle() {
        if (playing) pause();
        else if (mp != null && ready) start();
        else if (at >= 0) play(at);
    }

    private void start() {
        Radio.get(app).stop();
        if (audio.requestAudioFocus(this, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
                != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return;
        prefs.edit().putBoolean("radioLast", false).apply();
        mp.setVolume(1, 1);
        mp.start();
        playing = true;
        app.startService(new Intent(app, MusicService.class));
    }

    void pause() {
        resume = false;
        if (mp != null && ready && mp.isPlaying()) mp.pause();
        else if (mp != null && !ready) release();
        if (playing) app.stopService(new Intent(app, MusicService.class));
        playing = false;
    }

    void next() { play(shuffle && songs.size() > 1 ? at + 1 + random.nextInt(songs.size() - 1) : at + 1); }

    void back() {
        if (position() > 4000) mp.seekTo(0);
        else play(at - 1);
    }

    void setShuffle(boolean on) {
        shuffle = on;
        prefs.edit().putBoolean("shuffle", on).apply();
    }

    int position() { return mp != null && ready ? mp.getCurrentPosition() : 0; }

    int length() { return mp != null && ready ? mp.getDuration() : 0; }

    private void release() {
        if (mp != null) mp.release();
        mp = null;
        ready = false;
    }

    private void stop() {
        release();
        playing = false;
        audio.abandonAudioFocus(this);
        app.stopService(new Intent(app, MusicService.class));
    }

    @Override public void onPrepared(MediaPlayer p) {
        if (p != mp) return;
        ready = true;
        errors = 0;
        if (playing) p.start();
    }

    @Override public void onCompletion(MediaPlayer p) { if (p == mp) next(); }

    @Override public boolean onError(MediaPlayer p, int what, int extra) {
        if (p != mp) return true;
        // Skip a bad file, but give up rather than loop if nothing will play.
        if (++errors >= Math.min(5, songs.size())) {
            errors = 0;
            stop();
        } else next();
        return true;
    }

    @Override public void onAudioFocusChange(int f) {
        if (f == AudioManager.AUDIOFOCUS_GAIN) {
            if (mp != null && ready) mp.setVolume(1, 1);
            if (resume && mp != null && ready) start();
            resume = false;
        } else if (f == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            if (mp != null && ready) mp.setVolume(0.3f, 0.3f);
        } else {
            boolean was = playing;
            pause();
            resume = was && f == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT;
        }
    }
}
