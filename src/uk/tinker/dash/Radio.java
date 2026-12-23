package uk.tinker.dash;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Internet radio. Keeps trying when the signal drops, until told to stop. */
final class Radio implements MediaPlayer.OnPreparedListener, MediaPlayer.OnErrorListener, MediaPlayer.OnCompletionListener,
        MediaPlayer.OnInfoListener, AudioManager.OnAudioFocusChangeListener {
    static final int PRESETS = 8;
    private static final int GIVE_UP = 2, START_MS = 15000;
    private static final String[] SEARCH = {"https://de1.api.radio-browser.info", "https://fi1.api.radio-browser.info"};
    // Plain http and MP3 where the station has it, since that suits this phone best.
    private static final String[] DEFAULTS = {
        "Heart", "http://media-ice.musicradio.com/HeartUKMP3",
        "Capital", "http://media-ice.musicradio.com/CapitalMP3",
        "Radio X", "http://icecast.thisisdax.com/RadioXUKMP3",
        "Smooth Chill", "http://icecast.thisisdax.com/SmoothChillMP3",
        "Virgin Radio", "https://radio.virginradio.co.uk/stream",
        "Classic FM", "http://media-ice.musicradio.com/ClassicFMMP3",
        "talkSPORT", "https://radio.talksport.com/stream",
        "LBC", "http://media-sov.musicradio.com/LBC973MP3Low",
    };

    static final class Station {
        final String name, url;

        Station(String name, String url) {
            this.name = name;
            this.url = url;
        }
    }

    private static Radio one;
    private final Context app;
    private final SharedPreferences prefs;
    private final AudioManager audio;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Relay relay;
    private final WifiManager.WifiLock lock;
    final List<Station> stations = new ArrayList<Station>();
    private Station now;
    /** Which button started it, or -1. */
    private int slot = -1;
    /** Other addresses for the same station, once looked up. */
    private List<Station> others;
    private MediaPlayer mp;
    private boolean ready, everReady, resume;
    private int fails;
    boolean on;
    String state = "";

    private final Runnable retry = new Runnable() {
        @Override public void run() { if (on) connect(); }
    };
    private final Runnable tooSlow = new Runnable() {
        @Override public void run() { if (on && !ready) failed(); }
    };

    static Radio get(Context c) {
        if (one == null) one = new Radio(c.getApplicationContext());
        return one;
    }

    private Radio(Context c) {
        app = c;
        prefs = c.getSharedPreferences("dash", 0);
        audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        relay = new Relay(c);
        lock = ((WifiManager) c.getSystemService(Context.WIFI_SERVICE)).createWifiLock(WifiManager.WIFI_MODE_FULL, "dash-radio");
        lock.setReferenceCounted(false);
        load();
        now = stations.get(Math.max(0, Math.min(stations.size() - 1, prefs.getInt("station", 0))));
    }

    private void load() {
        try {
            JSONArray a = new JSONArray(prefs.getString("stations", "[]"));
            for (int i = 0; i < a.length() && i < PRESETS; i++)
                stations.add(new Station(a.getJSONObject(i).getString("name"), a.getJSONObject(i).getString("url")));
        } catch (JSONException e) {
            stations.clear();
        }
        for (int i = stations.size(); i < PRESETS; i++) stations.add(new Station(DEFAULTS[i * 2], DEFAULTS[i * 2 + 1]));
    }

    /** Puts a found station on one of the eight buttons. */
    void save(int at, Station s) {
        stations.set(at, s);
        JSONArray a = new JSONArray();
        try {
            for (Station x : stations) a.put(new JSONObject().put("name", x.name).put("url", x.url));
        } catch (JSONException e) {
            return;
        }
        prefs.edit().putString("stations", a.toString()).apply();
    }

    Station current() { return now; }

    int preset() {
        if (slot >= 0) return slot;
        for (int i = 0; i < stations.size(); i++) if (stations.get(i).url.equals(now.url)) return i;
        return -1;
    }

    void play(Station s) {
        now = s;
        slot = -1;
        others = null;
        int i = slot = preset();
        if (i >= 0) prefs.edit().putInt("station", i).apply();
        prefs.edit().putBoolean("radioLast", true).apply();
        Player.get(app).pause();
        on = true;
        resume = false;
        everReady = false;
        fails = 0;
        app.startService(new Intent(app, MusicService.class));
        lock.acquire();
        connect();
    }

    void toggle() {
        if (on) stop();
        else play(now);
    }

    void step(int by) { play(stations.get((Math.max(0, preset()) + by + stations.size()) % stations.size())); }

    void stop() {
        if (!on && mp == null) return;
        on = false;
        resume = false;
        state = "";
        release();
        lock.release();
        app.stopService(new Intent(app, MusicService.class));
    }

    private void connect() {
        release();
        if (!Net.online(app)) {
            state = "Waiting for internet";
            handler.postDelayed(retry, 4000);
            return;
        }
        if (audio.requestAudioFocus(this, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
                != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            stop();
            return;
        }
        audio.registerMediaButtonEventReceiver(new ComponentName(app, MediaKeys.class));
        state = everReady ? "Reconnecting" : "Connecting";
        mp = new MediaPlayer();
        mp.setAudioStreamType(AudioManager.STREAM_MUSIC);
        mp.setWakeMode(app, PowerManager.PARTIAL_WAKE_LOCK);
        mp.setOnPreparedListener(this);
        mp.setOnErrorListener(this);
        mp.setOnCompletionListener(this);
        mp.setOnInfoListener(this);
        try {
            // Even an http address can lead to an https one, which only the relay can follow. A playlist has to go direct.
            mp.setDataSource(now.url.contains(".m3u8") ? now.url : relay.serve(now.url));
            mp.prepareAsync();
            handler.postDelayed(tooSlow, START_MS);
        } catch (Exception e) {
            failed();
        }
    }

    private void failed() {
        release();
        if (!on) return;
        if (++fails >= (others == null ? GIVE_UP : 1) && !everReady && Net.online(app)) {
            tryAnother();
            return;
        }
        state = everReady ? "Reconnecting" : "Trying again";
        handler.postDelayed(retry, Math.min(15000, 1000L << Math.min(fails, 4)));
    }

    /** Stations move their streams, so when an address is dead this looks for a newer one for the same station. */
    private void tryAnother() {
        final Station wanted = now;
        if (others == null) {
            state = "Looking for a better link";
            new Thread("radio-search") {
                @Override public void run() {
                    final List<Station> found = search(app, wanted.name);
                    handler.post(new Runnable() {
                        @Override public void run() {
                            if (!on || now != wanted) return;
                            others = found == null ? new ArrayList<Station>() : sameStation(wanted, found);
                            tryAnother();
                        }
                    });
                }
            }.start();
        } else if (others.isEmpty()) {
            stop();
            state = "Can't connect. Try another station";
        } else {
            now = others.remove(0);
            fails = 0;
            connect();
        }
    }

    static List<Station> sameStation(Station wanted, List<Station> found) {
        List<Station> out = new ArrayList<Station>();
        for (Station s : found)
            if (out.size() < 5 && plain(s.name).equals(plain(wanted.name)) && !s.url.equals(wanted.url)) out.add(new Station(wanted.name, s.url));
        return out;
    }

    /** "Heart UK (128k)" and "Heart London" are both Heart, but "Heart 80s" is not. */
    private static String plain(String name) {
        return name.toLowerCase(Locale.UK).replaceAll("\\(.*?\\)|\\[.*?\\]", " ")
                .replaceAll("\\b(uk|london|radio(?! x\\b)|fm|am|dab|live|mp3|aac|\\d+(\\.\\d+)?( ?(k|kbps))?)\\b", " ").replaceAll("[^a-z0-9]", "");
    }

    private void release() {
        handler.removeCallbacks(retry);
        handler.removeCallbacks(tooSlow);
        final MediaPlayer old = mp;
        mp = null;
        ready = false;
        if (old == null) return;
        old.setOnPreparedListener(null);
        old.setOnErrorListener(null);
        old.setOnCompletionListener(null);
        old.setOnInfoListener(null);
        // Letting go of a stream that is still connecting can take seconds, which would freeze the screen.
        new Thread("radio-release") {
            @Override public void run() { old.release(); }
        }.start();
    }

    @Override public void onPrepared(MediaPlayer p) {
        if (p != mp) return;
        handler.removeCallbacks(tooSlow);
        ready = everReady = true;
        fails = 0;
        // This address works where the old one did not, so the button keeps it.
        if (slot >= 0 && !stations.get(slot).url.equals(now.url)) save(slot, now);
        state = "Playing";
        p.start();
    }

    @Override public boolean onError(MediaPlayer p, int what, int extra) {
        if (p == mp) failed();
        return true;
    }

    /** A live station never finishes, so this means the connection dropped. */
    @Override public void onCompletion(MediaPlayer p) { if (p == mp) failed(); }

    @Override public boolean onInfo(MediaPlayer p, int what, int extra) {
        if (p != mp) return true;
        if (what == MediaPlayer.MEDIA_INFO_BUFFERING_START) state = "Buffering";
        if (what == MediaPlayer.MEDIA_INFO_BUFFERING_END) state = "Playing";
        return true;
    }

    @Override public void onAudioFocusChange(int f) {
        if (f == AudioManager.AUDIOFOCUS_GAIN) {
            if (mp != null && ready) mp.setVolume(1, 1);
            if (resume) play(now);
        } else if (f == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            if (mp != null && ready) mp.setVolume(0.3f, 0.3f);
        } else {
            boolean was = on;
            stop();
            resume = was && f == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT;
        }
    }

    /** Looks a station up by name, British ones first. Slow, so not for the main thread. Null when the search can't be reached. */
    static List<Station> search(Context c, String name) {
        for (String server : SEARCH) {
            try {
                String q = server + "/json/stations/search?hidebroken=true&order=clickcount&reverse=true&limit=40&name="
                        + URLEncoder.encode(name, "UTF-8");
                List<Station> found = parse(Net.text(c, q + "&countrycode=GB", 1 << 20));
                return found.isEmpty() ? parse(Net.text(c, q, 1 << 20)) : found;
            } catch (Exception e) { /* try the next server */ }
        }
        return null;
    }

    /** Keeps only what this phone's player can manage. */
    static List<Station> parse(String json) throws JSONException {
        List<Station> out = new ArrayList<Station>();
        if (json == null) return out;
        JSONArray a = new JSONArray(json);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            String url = o.optString("url_resolved"), codec = o.optString("codec"), name = o.optString("name").trim();
            boolean list = o.optInt("hls") == 1 || url.contains(".m3u8");
            if (name.length() == 0 || !url.matches("https?://.+") || (list && url.startsWith("https:"))) continue;
            if (!list && !codec.startsWith("MP3") && !codec.startsWith("AAC")) continue;
            boolean seen = false;
            for (Station s : out) seen |= s.url.equals(url);
            if (!seen) out.add(new Station(name.length() > 40 ? name.substring(0, 40) : name, url));
        }
        return out;
    }
}
