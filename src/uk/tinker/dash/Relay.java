package uk.tinker.dash;

import android.content.Context;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;

/**
 * Android 4.4's player can't open modern https streams. This fetches one with the app's newer
 * encryption and hands it on inside the phone, where only the current station can be reached.
 */
final class Relay implements Runnable {
    private final Context app;
    private ServerSocket door;
    private volatile String address;

    Relay(Context c) { app = c.getApplicationContext(); }

    synchronized String serve(String url) throws IOException {
        address = url;
        if (door == null) {
            door = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"));
            Thread t = new Thread(this, "relay");
            t.setDaemon(true);
            t.start();
        }
        return "http://127.0.0.1:" + door.getLocalPort() + "/live";
    }

    @Override public void run() {
        while (true) {
            final Socket s;
            try {
                s = door.accept();
            } catch (IOException e) {
                return;
            }
            Thread t = new Thread("relay-stream") {
                @Override public void run() { pass(s); }
            };
            t.setDaemon(true);
            t.start();
        }
    }

    private void pass(Socket s) {
        HttpURLConnection h = null;
        String mine = address;
        try {
            s.setSoTimeout(10000);
            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), "US-ASCII"));
            for (String l = r.readLine(); l != null && l.length() > 0; l = r.readLine()) { /* skip the request */ }
            OutputStream out = s.getOutputStream();
            h = Net.open(app, mine);
            if (h.getResponseCode() != 200) {
                out.write("HTTP/1.0 502 Bad Gateway\r\n\r\n".getBytes("US-ASCII"));
                return;
            }
            String type = h.getContentType();
            out.write(("HTTP/1.0 200 OK\r\nContent-Type: " + (type == null ? "audio/mpeg" : type) + "\r\n\r\n").getBytes("US-ASCII"));
            InputStream in = h.getInputStream();
            byte[] buf = new byte[8192];
            int n;
            // Ends when the player hangs up, or the station is changed.
            while (mine.equals(address) && (n = in.read(buf)) > 0) out.write(buf, 0, n);
        } catch (Exception e) {
            // The player sees the stream end, and Radio tries again.
        } finally {
            if (h != null) h.disconnect();
            try { s.close(); } catch (IOException e) { /* already closed */ }
        }
    }
}
