package uk.tinker.dashlink;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** The phone's end, for tests. */
public class Ends implements Link.Owner {
    public volatile String pressed = "";
    private final Link link = new Link(this);

    public void serve(final InputStream in, final OutputStream out) {
        new Thread() {
            @Override public void run() {
                try { link.talk(in, out); } catch (IOException e) { /* the end of the test */ }
            }
        }.start();
    }

    @Override public String allowed() { return null; }
    @Override public void joined() { link.send(Reader.turn("200 yd", "Café Street", "13 min · 4.6 mi · 11:55 ETA", "", "")); }
    @Override public void press(String what) { pressed += what; }
}
