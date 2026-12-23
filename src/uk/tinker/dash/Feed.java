package uk.tinker.dash;

import org.json.JSONException;
import org.json.JSONObject;

/** What the driver's own phone last said: the next turn, the song, and who's trying to reach them. */
final class Feed {
    /** Long enough to be noticed at a junction, short enough not to nag. */
    static final long NOTE_MS = 12000, CALL_MS = 45000;
    private boolean linked, nav, songOn, call;
    private String far = "", road = "", eta = "", icon = "", title = "", artist = "", who = "", text = "", key = "";
    private long songAt, songLen, songSetAt, noteUntil;

    synchronized void joined(boolean on) {
        linked = on;
        if (on) return;
        // Old directions are worse than none.
        nav = false;
        title = artist = "";
        songOn = false;
        noteUntil = 0;
    }

    synchronized void hear(String line, long now) {
        try {
            JSONObject o = new JSONObject(line);
            String t = o.optString("t");
            if (t.equals("nav")) {
                nav = o.optBoolean("on");
                far = o.optString("far");
                road = o.optString("road");
                eta = o.optString("eta");
                icon = o.optString("icon");
            } else if (t.equals("song")) {
                title = o.optString("title");
                artist = o.optString("artist");
                songOn = o.optBoolean("on");
                songAt = o.optLong("at");
                songLen = o.optLong("len");
                songSetAt = now;
            } else if (t.equals("note")) {
                who = o.optString("who");
                text = o.optString("text");
                key = o.optString("key");
                call = o.optBoolean("call");
                noteUntil = now + (call ? CALL_MS : NOTE_MS);
            } else if (t.equals("gone") && o.optString("key").equals(key)) noteUntil = 0;
        } catch (JSONException e) { /* half a line, or something newer than this version knows */ }
    }

    synchronized void hideNote() { noteUntil = 0; }

    synchronized void fill(Model m, long now) {
        m.linked = linked;
        m.nav = nav;
        m.navFar = far;
        m.navRoad = road;
        m.navEta = eta;
        m.navIcon = icon;
        m.phoneSong = title;
        m.phoneArtist = artist;
        m.phoneOn = songOn;
        long at = songAt + (songOn ? now - songSetAt : 0);
        m.phoneLen = (int) songLen;
        m.phonePos = (int) (songLen > 0 ? Math.min(at, songLen) : at);
        boolean show = linked && now < noteUntil;
        m.noteWho = show ? who : "";
        m.noteText = show ? text : "";
        m.noteCall = call;
    }
}
