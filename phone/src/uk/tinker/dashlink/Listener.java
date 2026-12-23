package uk.tinker.dashlink;

import android.app.Notification;
import android.content.ComponentName;
import android.content.SharedPreferences;
import android.os.Handler;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import org.json.JSONException;
import org.json.JSONObject;

/** Android keeps this running for as long as the app is allowed to read notifications, so nothing else has to. */
public final class Listener extends NotificationListenerService implements Link.Owner, Songs.Heard {
    static final int WORDS = 0, NAMES = 1, OFF = 2;
    /** The running one, for the settings screen. */
    static volatile Listener on;

    private final Handler main = new Handler();
    private SharedPreferences prefs;
    private Link link;
    private Songs songs;
    private JSONObject nav, song;
    private String navKey, lastNote = "", lastKey = "";
    private long startedAt;
    /** What Maps last sent, to look at on the settings screen when the next turn isn't showing. */
    String seen = "";

    @Override public void onListenerConnected() {
        prefs = getSharedPreferences("link", 0);
        end();
        startedAt = System.currentTimeMillis();
        on = this;
        link = new Link(this);
        link.start();
        songs = new Songs(this, new ComponentName(this, Listener.class), this);
        songs.start();
        StatusBarNotification[] now = getActiveNotifications();
        if (now != null) for (StatusBarNotification n : now) maps(n);
    }

    /** Only Android 7 and later call this, so the library this is built with has nothing to override. */
    public void onListenerDisconnected() { end(); }

    @Override public void onDestroy() {
        end();
        super.onDestroy();
    }

    private void end() {
        on = null;
        if (link != null) link.end();
        if (songs != null) songs.stop();
        link = null;
        songs = null;
    }

    boolean linked() { return link != null && link.linked(); }

    void changed() { if (link != null) link.drop(); }

    private void send(JSONObject o) { if (link != null) link.send(o); }

    @Override public void onNotificationPosted(StatusBarNotification n) {
        if (n == null || prefs == null || maps(n)) return;
        int show = prefs.getInt("notes", WORDS);
        // Nothing old, and nothing the phone itself is keeping quiet about.
        if (show == OFF || n.getPostTime() < startedAt - 5000 || n.getPackageName().equals(getPackageName()) || quiet(n.getKey())) return;
        JSONObject o = Reader.note(n.getKey(), n.getNotification().category, n.getNotification(), show == WORDS);
        // Apps often post the same thing again.
        if (o == null || o.toString().equals(lastNote)) return;
        lastNote = o.toString();
        lastKey = n.getKey();
        send(o);
    }

    private boolean quiet(String key) {
        Ranking r = new Ranking();
        RankingMap all = getCurrentRanking();
        if (all == null || !all.getRanking(key, r)) return false;
        if (!r.matchesInterruptionFilter()) return true;
        try {
            // Android 7's getImportance(), which the Android 6 library this is built with lacks. Under 3 makes no sound.
            return (Integer) Ranking.class.getMethod("getImportance").invoke(r) < 3;
        } catch (Exception e) {
            return false;
        }
    }

    /** True for anything from Maps, whether or not it was a turn. */
    private boolean maps(StatusBarNotification n) {
        if (!n.getPackageName().equals(Reader.MAPS)) return false;
        Notification a = n.getNotification();
        JSONObject o = Reader.turn(this, n.getPackageName(), a);
        if (o == null) return true;
        seen = Reader.get(a, Notification.EXTRA_TITLE) + "\n" + Reader.get(a, Notification.EXTRA_TEXT) + "\n" + Reader.get(a, Notification.EXTRA_SUB_TEXT)
                + "\n" + Reader.get(a, "android.shortCriticalText") + "\n" + Reader.get(a, "android.template");
        navKey = n.getKey();
        if (nav == null || !nav.toString().equals(o.toString())) send(o);
        nav = o;
        return true;
    }

    @Override public void onNotificationRemoved(StatusBarNotification n) {
        if (n == null) return;
        try {
            if (n.getKey().equals(navKey)) {
                nav = null;
                navKey = null;
                send(new JSONObject().put("t", "nav").put("on", false));
            } else {
                // The next one may say exactly the same.
                if (n.getKey().equals(lastKey)) lastNote = "";
                send(new JSONObject().put("t", "gone").put("key", n.getKey()));
            }
        } catch (JSONException e) { /* can't happen with these values */ }
    }

    @Override public void song(JSONObject o) {
        song = o;
        send(o);
    }

    // From Dash. These arrive on the link's own thread.

    @Override public String allowed() { return prefs.getString("dash", null); }

    @Override public void joined() {
        main.post(new Runnable() {
            @Override public void run() {
                if (nav != null) send(nav);
                if (songs != null) songs.tell();
            }
        });
    }

    @Override public void press(final String what) {
        main.post(new Runnable() {
            @Override public void run() { if (songs != null) songs.press(what); }
        });
    }

    /** Shows Dash a pretend turn and message for a few seconds. */
    void test() {
        try {
            send(new JSONObject().put("t", "nav").put("on", true).put("far", "200 yd").put("road", "Turn left onto Test Street").put("eta", "12:34").put("icon", ""));
            send(new JSONObject().put("t", "note").put("key", "test").put("who", "Dash Link").put("text", "It works").put("call", false));
        } catch (JSONException e) { /* can't happen with these values */ }
        main.postDelayed(new Runnable() {
            @Override public void run() {
                try {
                    send(nav != null ? nav : new JSONObject().put("t", "nav").put("on", false));
                } catch (JSONException e) { /* can't happen with these values */ }
            }
        }, 12000);
    }
}
