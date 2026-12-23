package uk.tinker.dashlink;

import static org.junit.Assert.*;
import android.app.Notification;
import android.os.Bundle;
import android.os.Parcelable;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 19, manifest = Config.NONE)
public class ReaderTest {
    private static Notification n(String title, String text) {
        Notification n = new Notification();
        n.extras = new Bundle();
        n.extras.putCharSequence("android.title", title);
        n.extras.putCharSequence("android.text", text);
        return n;
    }

    private static Bundle said(String who, String what) {
        Bundle b = new Bundle();
        b.putCharSequence("sender", who);
        b.putCharSequence("text", what);
        return b;
    }

    @Test public void bothMapsLayouts() throws Exception {
        JSONObject o = Reader.turn("0.3 mi", "High St towards Town", "13 min · 4.6 mi · 11:55 ETA", "", "");
        assertEquals("0.3 mi", o.getString("far"));
        assertEquals("High St towards Town", o.getString("road"));
        assertEquals("11:55", o.getString("eta"));
        o = Reader.turn("In 200 yd turn left", "", "Arrive 8:14 am", "", "");
        assertEquals("200 yd", o.getString("far"));
        assertEquals("In 200 yd turn left", o.getString("road"));
        assertEquals("8:14 am", o.getString("eta"));
        o = Reader.turn("Turn left onto A34", "", "", "150 yd", "");
        assertEquals("150 yd", o.getString("far"));
        o = Reader.turn("Head towards M1 junction", "", "", "", "");
        assertEquals("M1 is a road, not a distance", "", o.getString("far"));
        assertNull(Reader.turn("", "", "", "", ""));
    }

    @Test public void messagesAreShort() throws Exception {
        Notification a = n("Footie: Sam", "ignored");
        a.extras.putCharSequence("android.conversationTitle", "Footie");
        a.extras.putParcelableArray("android.messages", new Parcelable[]{said("Al", "old"),
            said("Sam", "Look \uD83D\uDE00 https://example.com/abc\nthen meet by the big tree near the car park at half past eight please")});
        JSONObject o = Reader.note("k", null, a, true);
        assertEquals("Sam in Footie", o.getString("who"));
        assertTrue(o.getString("text"), o.getString("text").startsWith("Look (link) then meet by"));
        assertTrue(o.getString("text").length() <= 61 && o.getString("text").endsWith("…"));
        assertEquals("New message", Reader.note("k", null, a, false).getString("text"));
        a.extras.putParcelableArray("android.messages", new Parcelable[]{said("Al", "old"), said(null, "my own reply")});
        assertNull(Reader.note("k", null, a, true));
        assertNull("not a message", Reader.note("k", "promo", n("50% off", "Buy now"), true));
        assertEquals("(emoji)", Reader.note("k", "msg", n("Sam", "\uD83D\uDE00\uD83D\uDE00"), true).getString("text"));
        Notification sum = n("WhatsApp", "3 messages");
        sum.flags = 0x200;  // FLAG_GROUP_SUMMARY, hidden in 4.4
        assertNull(Reader.note("k", "msg", sum, true));
    }

    @Test public void onlyIncomingCalls() throws Exception {
        Notification c = n("Mum", "Incoming call");
        assertNull("one already under way", Reader.note("k", "call", c, true));
        c.extras.putInt("android.callType", 1);
        assertTrue(Reader.note("k", "call", c, true).getBoolean("call"));
        c.extras.putInt("android.callType", 2);
        assertNull(Reader.note("k", "call", c, true));
    }

    @Test public void arrowComesOffItsTile() {
        int[] tile = new int[16];
        java.util.Arrays.fill(tile, 0xFF006040);
        tile[9] = 0xFFFFFFFF;
        Reader.shape(tile, 4);
        assertEquals(0, tile[0] >>> 24);
        assertEquals(255, tile[9] >>> 24);
        int[] clear = new int[16];
        clear[9] = 0xFF000000;
        Reader.shape(clear, 4);
        assertEquals(0, clear[0] >>> 24);
        assertEquals(0xFFFFFFFF, clear[9]);
    }
}
