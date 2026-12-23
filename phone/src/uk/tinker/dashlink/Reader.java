package uk.tinker.dashlink;

import android.app.Notification;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;
import android.os.Bundle;
import android.os.Parcelable;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONException;
import org.json.JSONObject;

/** Turns a notification into something short enough to take in at a glance. */
final class Reader {
    static final String MAPS = "com.google.android.apps.maps";
    private static final Pattern DISTANCE = Pattern.compile("\\d+(?:[.,]\\d+)?\\s*(?:yards|yard|yd|metres|meters|km|miles|mile|mi|ft|m)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final int WHO_MAX = 28, TEXT_MAX = 60, ICON = 72;

    private Reader() {}

    // Google Maps

    /** The next turn, or null if this isn't Maps giving directions. */
    static JSONObject turn(Context c, String app, Notification n) {
        if (!MAPS.equals(app) || (n.flags & Notification.FLAG_ONGOING_EVENT) == 0) return null;
        return turn(get(n, Notification.EXTRA_TITLE), get(n, Notification.EXTRA_TEXT), get(n, Notification.EXTRA_SUB_TEXT),
                get(n, "android.shortCriticalText"), icon(c, n));
    }

    static JSONObject turn(String title, String text, String sub, String status, String icon) {
        // Maps has two layouts. The older one has the distance as its title and the road under it. The newer one has the
        // instruction as its title, and the distance inside that or in the few letters kept for the status bar.
        String far = "", road = title;
        if (DISTANCE.matcher(title).matches()) {
            far = title;
            road = text;
        } else {
            Matcher brief = DISTANCE.matcher(status), within = DISTANCE.matcher(title);
            if (brief.find()) far = brief.group();
            else if (within.find()) far = within.group();
        }
        if (road.length() == 0 && far.length() == 0) return null;
        try {
            return new JSONObject().put("t", "nav").put("on", true).put("far", far).put("road", cut(road, 70)).put("eta", eta(sub)).put("icon", icon);
        } catch (JSONException e) {
            return null;
        }
    }

    /** "13 min · 4.6 mi · 11:55 ETA" and "Arrive 11:55" both become "11:55". */
    static String eta(String s) {
        Matcher m = Pattern.compile("\\d{1,2}[:.]\\d{2}(?:\\s*[ap]\\.?m\\.?)?", Pattern.CASE_INSENSITIVE).matcher(s);
        String last = "";
        while (m.find()) last = m.group();
        return last;
    }

    /** The arrow as a small see-through picture, so that Dash can draw it in its own colours. */
    private static String icon(Context c, Notification n) {
        try {
            Icon i = n.getLargeIcon();
            Drawable d = i == null ? null : i.loadDrawable(c);
            if (d == null) return "";
            Bitmap b = Bitmap.createBitmap(ICON, ICON, Bitmap.Config.ARGB_8888);
            d.setBounds(0, 0, ICON, ICON);
            d.draw(new Canvas(b));
            int[] px = new int[ICON * ICON];
            b.getPixels(px, 0, ICON, 0, 0, ICON, ICON);
            shape(px, ICON);
            b.setPixels(px, 0, ICON, 0, 0, ICON, ICON);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
            return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
        } catch (RuntimeException e) {
            return "";  // Dash draws its own arrow instead
        }
    }

    /** Leaves white where the arrow is and nothing elsewhere, even when the arrow sits on a coloured tile. */
    static void shape(int[] px, int size) {
        int edge = px[size / 2];  // the middle of the top edge, which is inside a tile but outside an arrow
        boolean tile = Color.alpha(edge) > 200;
        for (int i = 0; i < px.length; i++) {
            int a = Color.alpha(px[i]);
            if (tile) {
                int off = Math.abs(Color.red(px[i]) - Color.red(edge)) + Math.abs(Color.green(px[i]) - Color.green(edge))
                        + Math.abs(Color.blue(px[i]) - Color.blue(edge));
                a = Math.min(a, Math.min(255, off * 2));
            }
            px[i] = a << 24 | 0xFFFFFF;
        }
    }

    // Messages and calls

    /** Who a message or call is from and how it starts, or null for anything else. Adverts, emails and the like are left out. */
    static JSONObject note(String key, String category, Notification n, boolean words) {
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return null;
        try {
            if (Notification.CATEGORY_CALL.equals(category)) return call(key, n);
            Parcelable[] messages = n.extras.getParcelableArray("android.messages");
            boolean chat = messages != null && messages.length > 0;
            if (!chat && !Notification.CATEGORY_MESSAGE.equals(category)) return null;
            if ((n.flags & Notification.FLAG_ONGOING_EVENT) != 0) return null;
            String who = get(n, Notification.EXTRA_TITLE), text = get(n, Notification.EXTRA_TEXT);
            if (chat) {
                Bundle last = (Bundle) messages[messages.length - 1];
                String from = said(last.getCharSequence("sender"));
                // With no sender, it's the owner's own reply.
                if (from.length() == 0 && last.get("sender_person") == null) return null;
                text = said(last.getCharSequence("text"));
                String group = get(n, "android.conversationTitle");
                if (from.length() > 0) who = group.length() > 0 && !group.equals(from) ? from + " in " + group : from;
            }
            who = cut(plain(who), WHO_MAX);
            if (who.length() == 0) return null;
            text = words ? cut(plain(text), TEXT_MAX) : "New message";
            if (text.length() == 0) text = "Sent something";
            return new JSONObject().put("t", "note").put("key", key).put("who", who).put("text", text).put("call", false);
        } catch (JSONException e) {
            return null;
        }
    }

    private static JSONObject call(String key, Notification n) throws JSONException {
        // 1 is a call coming in. Older apps don't say, but only an incoming call wants to fill the screen.
        int type = n.extras.getInt("android.callType", 0);
        if (type != 1 && !(type == 0 && n.fullScreenIntent != null)) return null;
        String who = cut(plain(get(n, Notification.EXTRA_TITLE)), WHO_MAX);
        return new JSONObject().put("t", "note").put("key", key).put("who", who.length() == 0 ? "Phone" : who).put("text", "Calling you")
                .put("call", true);
    }

    // Words

    static String get(Notification n, String name) { return n.extras == null ? "" : said(n.extras.getCharSequence(name)); }

    private static String said(CharSequence s) { return s == null ? "" : s.toString().replaceAll("[\\s\\u00A0\\u202F]+", " ").trim(); }

    /** Links are no use on Dash, and the old phone has no pictures for most emoji. */
    static String plain(String s) {
        s = s.replaceAll("https?://\\S+", "(link)");
        StringBuilder out = new StringBuilder();
        boolean lost = false;
        for (int i = 0; i < s.length(); i++) {
            char q = s.charAt(i);
            if (Character.isSurrogate(q) || q == '\uFE0F' || q == '\u200D') lost = true;
            else out.append(q);
        }
        String left = out.toString().replaceAll(" +", " ").trim();
        return left.length() == 0 && lost ? "(emoji)" : left;
    }

    /** Ends at a whole word where it can. */
    static String cut(String s, int max) {
        if (s.length() <= max) return s;
        int at = s.lastIndexOf(' ', max - 1);
        return s.substring(0, at > max / 2 ? at : max - 1).trim() + "…";
    }
}
