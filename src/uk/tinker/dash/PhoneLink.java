package uk.tinker.dash;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.SharedPreferences;
import java.util.ArrayList;
import java.util.List;

/** Gets this phone online through another phone's Bluetooth tethering, and keeps rejoining it. */
final class PhoneLink implements BluetoothProfile.ServiceListener {
    /** Bluetooth's network profile. Android 4.4 has it, but leaves it out of the official list. */
    private static final int PAN = 5;
    private static final long LOOK_MS = 3000, RETRY_MS = 40000;
    private final Context app;
    private final SharedPreferences prefs;
    private final BluetoothAdapter radio = BluetoothAdapter.getDefaultAdapter();
    private BluetoothProfile pan;
    private boolean running;
    private long lookedAt, triedAt;
    String state = "Set up";

    PhoneLink(Context c) {
        app = c.getApplicationContext();
        prefs = app.getSharedPreferences("dash", 0);
    }

    void start() {
        running = true;
        lookedAt = triedAt = 0;
        ask();
    }

    private void ask() {
        if (radio == null) return;
        try {
            radio.getProfileProxy(app, this, PAN);
        } catch (RuntimeException e) { /* Bluetooth isn't up yet. tick() asks again */ }
    }

    void stop() {
        running = false;
        if (pan != null) radio.closeProfileProxy(PAN, pan);
        pan = null;
    }

    @Override public void onServiceConnected(int profile, BluetoothProfile p) {
        if (running) pan = p;
        else radio.closeProfileProxy(PAN, p);
    }

    @Override public void onServiceDisconnected(int profile) { pan = null; }

    /** Phones this one is paired with. */
    List<BluetoothDevice> phones() {
        List<BluetoothDevice> out = new ArrayList<BluetoothDevice>();
        if (radio == null || radio.getBondedDevices() == null) return out;
        for (BluetoothDevice d : radio.getBondedDevices()) {
            BluetoothClass k = d.getBluetoothClass();
            if (k != null && k.getMajorDeviceClass() == BluetoothClass.Device.Major.PHONE) out.add(d);
        }
        return out;
    }

    void use(BluetoothDevice d) {
        prefs.edit().putString("phone", d.getAddress()).apply();
        lookedAt = triedAt = 0;
    }

    void tick(long now, boolean online) {
        if (lookedAt != 0 && now - lookedAt < LOOK_MS) return;
        lookedAt = now;
        String address = prefs.getString("phone", null);
        if (radio == null || address == null) {
            state = "Set up";
            return;
        }
        boolean due = triedAt == 0 || now - triedAt > RETRY_MS;
        if (!radio.isEnabled()) {
            state = "Turning on";
            if (due) {
                triedAt = now;
                radio.enable();
            }
            return;
        }
        BluetoothDevice d = null;
        if (radio.getBondedDevices() != null)
            for (BluetoothDevice b : radio.getBondedDevices()) if (b.getAddress().equals(address)) d = b;
        if (d == null) {
            state = "Pair again";
            return;
        }
        if (pan == null) {
            state = "Starting";
            // Bluetooth may have been off when this was first asked for.
            if (due) {
                triedAt = now;
                ask();
            }
            return;
        }
        int s = pan.getConnectionState(d);
        if (s == BluetoothProfile.STATE_CONNECTED) {
            state = name(d);
            return;
        }
        if (s == BluetoothProfile.STATE_CONNECTING) {
            state = "Joining";
            return;
        }
        // Wi-Fi is faster, so Bluetooth is only tried when there is nothing else.
        state = online ? "Not needed" : "Looking";
        if (online || !due) return;
        triedAt = now;
        try {
            pan.getClass().getMethod("connect", BluetoothDevice.class).invoke(pan, d);
        } catch (Exception e) {
            state = "Not allowed";
        }
    }

    static String name(BluetoothDevice d) { return d.getName() == null ? d.getAddress() : d.getName(); }
}
