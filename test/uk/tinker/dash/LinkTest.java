package uk.tinker.dash;

import static org.junit.Assert.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

/** The two apps talking to each other, without the Bluetooth in between. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 19, manifest = Config.NONE)
public class LinkTest {
    private static Model at(Feed f, long now) {
        Model m = new Model();
        f.fill(m, now);
        return m;
    }

    @Test public void bothEndsAgree() throws Exception {
        final uk.tinker.dashlink.Ends far = new uk.tinker.dashlink.Ends();
        final java.io.PipedInputStream toDash = new java.io.PipedInputStream(100000), toPhone = new java.io.PipedInputStream(1000);
        final java.io.PipedOutputStream fromPhone = new java.io.PipedOutputStream(toDash), fromDash = new java.io.PipedOutputStream(toPhone);
        final Feed f = new Feed();
        final PhoneTalk talk = new PhoneTalk("00:11:22:33:44:55", f);
        far.serve(toPhone, fromPhone);
        Thread t = new Thread() {
            @Override public void run() {
                try { talk.talk(toDash, fromDash); } catch (java.io.IOException e) { /* the end of the test */ }
            }
        };
        t.start();
        for (int i = 0; i < 100 && !(at(f, Car.now()).nav && far.pressed.length() > 0); i++) {
            talk.press("next");
            Thread.sleep(50);
        }
        Model m = at(f, Car.now());
        assertTrue(m.linked);
        assertEquals("200 yd", m.navFar);
        assertEquals("Café Street", m.navRoad);
        assertEquals("11:55", m.navEta);
        assertTrue(far.pressed.startsWith("next"));
        fromPhone.close();
        t.join(3000);
        assertFalse("old directions must not stay up", at(f, Car.now()).nav);
        assertFalse(at(f, Car.now()).linked);
    }

    @Test public void notesFadeAndSongsRunOn() {
        Feed f = new Feed();
        f.joined(true);
        f.hear("{\"t\":\"note\",\"key\":\"a\",\"who\":\"Sam\",\"text\":\"Hi\",\"call\":false}", 1000);
        assertEquals("Sam", at(f, 2000).noteWho);
        assertEquals("", at(f, 14000).noteWho);
        f.hear("{\"t\":\"note\",\"key\":\"b\",\"who\":\"Mum\",\"text\":\"Calling you\",\"call\":true}", 20000);
        assertEquals("Mum", at(f, 40000).noteWho);
        f.hear("{\"t\":\"gone\",\"key\":\"a\"}", 40000);
        assertEquals("Mum", at(f, 41000).noteWho);
        f.hear("{\"t\":\"gone\",\"key\":\"b\"}", 41000);
        assertEquals("", at(f, 41000).noteWho);
        f.hear("{\"t\":\"song\",\"title\":\"One\",\"artist\":\"Two\",\"on\":true,\"at\":5000,\"len\":9000}", 50000);
        assertEquals(7000, at(f, 52000).phonePos);
        assertEquals(9000, at(f, 99000).phonePos);
        assertEquals(Model.FROM_PHONE, at(f, 52000).source());
        f.hear("{\"t\":\"nonsense", 1);
        f.hear("[]", 1);
        assertEquals("One", at(f, 52000).phoneSong);
    }
}
