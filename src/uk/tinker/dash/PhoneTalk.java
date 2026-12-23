package uk.tinker.dash;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothSocket;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Keeps a Bluetooth connection to Dash Link, the app on the driver's phone, and reconnects when it drops. */
final class PhoneTalk extends Thread {
    /** Dash Link listens on this same number. */
    private static final UUID ID = UUID.fromString("6c0f2d54-5b1e-4c0b-9a55-1d5a7c4e0b21");
    private static final int LINE_MAX = 60000;
    private static final long QUIET_MS = 35000;
    final String address;
    private final Feed feed;
    private final LinkedBlockingQueue<String> queue = new LinkedBlockingQueue<String>(10);
    private volatile boolean stop, up;
    private volatile long heardAt;
    private volatile BluetoothSocket socket;

    PhoneTalk(String address, Feed feed) {
        super("phone");
        this.address = address;
        this.feed = feed;
    }

    /** play, next or prev. */
    void press(String what) { if (up) queue.offer("{\"t\":\"do\",\"what\":\"" + what + "\"}"); }

    void end() {
        stop = true;
        interrupt();
        close();
    }

    private void close() {
        BluetoothSocket s = socket;
        socket = null;
        if (s != null) try { s.close(); } catch (IOException e) { /* already gone */ }
    }

    @Override public void run() {
        long wait = 5000;
        while (!stop) {
            try {
                BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
                // PhoneLink turns Bluetooth on.
                if (a == null || !a.isEnabled()) throw new IOException("bluetooth is off");
                BluetoothSocket s = a.getRemoteDevice(address).createRfcommSocketToServiceRecord(ID);
                socket = s;
                s.connect();
                if (stop) throw new IOException("stopped");
                wait = 5000;
                talk(s.getInputStream(), s.getOutputStream());
            } catch (IOException e) {
                // Out of range, or the app isn't on that phone.
            } catch (RuntimeException e) { /* Bluetooth is starting or stopping */ }
            close();
            if (stop) break;
            try { Thread.sleep(wait); } catch (InterruptedException e) { /* stop is checked above */ }
            wait = Math.min(wait * 2, 30000);
        }
    }

    /** Returns or throws when the connection ends. */
    void talk(InputStream in, final OutputStream out) throws IOException {
        queue.clear();
        up = true;
        heardAt = Car.now();
        feed.joined(true);
        Thread writer = new Thread("phone-out") {
            @Override public void run() {
                try {
                    while (up) {
                        String s = queue.poll(10, TimeUnit.SECONDS);
                        // A phone that has gone out of range can leave the connection looking open.
                        if (Car.now() - heardAt > QUIET_MS) break;
                        out.write(((s == null ? "{\"t\":\"ping\"}" : s) + "\n").getBytes("UTF-8"));
                        out.flush();
                    }
                } catch (IOException e) {
                    // Closed below, which ends the reading side too.
                } catch (InterruptedException e) { /* the connection has ended */ }
                if (up) close();
            }
        };
        writer.start();
        try {
            byte[] line = new byte[LINE_MAX], some = new byte[4096];
            int at = 0;
            for (int n; (n = in.read(some)) >= 0; ) {
                heardAt = Car.now();
                for (int i = 0; i < n; i++) {
                    if (some[i] != '\n') {
                        if (at == LINE_MAX) throw new IOException("line too long");
                        line[at++] = some[i];
                        continue;
                    }
                    feed.hear(new String(line, 0, at, "UTF-8"), Car.now());
                    at = 0;
                }
            }
        } finally {
            up = false;
            writer.interrupt();
            feed.joined(false);
        }
    }
}
