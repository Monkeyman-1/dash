package uk.tinker.dashlink;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothServerSocket;
import android.bluetooth.BluetoothSocket;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.json.JSONException;
import org.json.JSONObject;

/** Waits for Dash to connect over Bluetooth, then passes things each way, one line of JSON at a time. */
final class Link extends Thread {
    /** Dash looks for this same number. */
    static final UUID ID = UUID.fromString("6c0f2d54-5b1e-4c0b-9a55-1d5a7c4e0b21");

    interface Owner {
        /** The Bluetooth address of the one device allowed in, or null. */
        String allowed();
        /** Dash has just connected and knows nothing yet. */
        void joined();
        /** A button on Dash: play, next or prev. */
        void press(String what);
    }

    private final Owner owner;
    private final LinkedBlockingQueue<String> queue = new LinkedBlockingQueue<String>(60);
    private volatile boolean stop, linked;
    private volatile BluetoothServerSocket door;
    private volatile BluetoothSocket socket;

    Link(Owner owner) {
        super("link");
        this.owner = owner;
    }

    boolean linked() { return linked; }

    void send(JSONObject o) {
        // A full queue means Dash has stopped listening, and it gets everything again when it comes back.
        if (linked && o != null) queue.offer(o.toString());
    }

    void end() {
        stop = true;
        drop();
        interrupt();
    }

    /** Hangs up, so that a change of device takes effect. */
    void drop() {
        try { if (door != null) door.close(); } catch (IOException e) { /* already shut */ }
        try { if (socket != null) socket.close(); } catch (IOException e) { /* already gone */ }
    }

    @Override public void run() {
        while (!stop) {
            try {
                BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
                if (a == null || !a.isEnabled() || owner.allowed() == null) throw new IOException("not ready");
                door = a.listenUsingRfcommWithServiceRecord("Dash", ID);
                BluetoothSocket s = door.accept();
                door.close();
                socket = s;
                if (s.getRemoteDevice().getAddress().equals(owner.allowed())) talk(s.getInputStream(), s.getOutputStream());
            } catch (IOException e) {
                nap();
            } catch (RuntimeException e) {
                nap();  // the Bluetooth permission hasn't been given yet
            }
            linked = false;
            drop();
        }
    }

    private void nap() {
        try { if (!stop) Thread.sleep(8000); } catch (InterruptedException e) { /* stop is checked next */ }
    }

    /** Returns or throws when the connection ends. */
    void talk(InputStream in, final OutputStream out) throws IOException {
        queue.clear();
        linked = true;
        final Thread writer = new Thread("link-out") {
            @Override public void run() {
                try {
                    while (linked) {
                        String s = queue.poll(2, TimeUnit.SECONDS);
                        if (s == null) continue;
                        out.write((s + "\n").getBytes("UTF-8"));
                        out.flush();
                    }
                } catch (IOException e) {
                    // The reading side notices too, and ends the connection.
                } catch (InterruptedException e) { /* the connection has ended */ }
            }
        };
        writer.start();
        try {
            owner.joined();
            BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            for (String line; (line = r.readLine()) != null; ) {
                try {
                    JSONObject o = new JSONObject(line);
                    if (o.optString("t").equals("ping")) send(new JSONObject().put("t", "pong"));
                    if (o.optString("t").equals("do")) owner.press(o.optString("what"));
                } catch (JSONException e) { /* not for us */ }
            }
        } finally {
            linked = false;
            writer.interrupt();
        }
    }
}
