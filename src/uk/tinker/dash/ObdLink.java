package uk.tinker.dash;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import java.io.IOException;
import java.util.UUID;

/** Keeps a Bluetooth connection to the plug, and reconnects when it drops. */
final class ObdLink extends Thread {
    private static final UUID SERIAL = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");
    private final String address;
    private final Car car;
    private volatile boolean stop;
    private volatile boolean wantRead, wantClear, wantCheck;
    private volatile BluetoothSocket socket;

    ObdLink(String address, Car car) {
        super("obd");
        this.address = address;
        this.car = car;
    }

    void readCodes() { wantRead = true; }

    void clearCodes() { wantClear = true; }

    void check() { wantCheck = true; }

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

    private void say(String s) { if (!stop) car.link = s; }

    @Override public void run() {
        long wait = 2000;
        while (!stop) {
            boolean connected = false;
            try {
                say("CONNECTING");
                connect();
                connected = true;
                Elm elm = new Elm(socket.getInputStream(), socket.getOutputStream(), car);
                elm.start();
                talk(elm);
            } catch (IOException e) {
                say("PLUG NOT FOUND");
            } catch (RuntimeException e) {
                say("PLUG ERROR");
            }
            close();
            if (wantCheck) car.setCheck(null, "Lost the plug. Try again");
            wantCheck = false;
            if (wantRead || wantClear) {
                wantRead = wantClear = false;
                car.setCodeState("Lost the plug. Try again");
            }
            wait = connected ? 2000 : Math.min(wait * 2, 15000);
            try { Thread.sleep(stop ? 0 : wait); } catch (InterruptedException e) { /* stop is checked above */ }
        }
    }

    private void connect() throws IOException {
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (a == null) throw new IOException("no bluetooth");
        if (!a.isEnabled()) {
            a.enable();
            for (int i = 0; i < 40 && !a.isEnabled(); i++) Elm.pause(250);
        }
        a.cancelDiscovery();
        BluetoothDevice d = a.getRemoteDevice(address);
        try {
            socket = d.createRfcommSocketToServiceRecord(SERIAL);
            socket.connect();
        } catch (IOException e) {
            // Many cheap plugs refuse the secure link but accept this one.
            close();
            if (stop) throw e;
            BluetoothSocket s = d.createInsecureRfcommSocketToServiceRecord(SERIAL);
            socket = s;
            s.connect();
        }
        if (stop) throw new IOException("stopped");
    }

    private void talk(Elm elm) throws IOException {
        while (!stop) {
            say("FINDING CAR");
            while (!elm.findCar()) {
                // Charging means the engine is running, so the plug is at fault, not the key.
                say(car.get(Obd.VOLTS) > 13.2f ? "CAN'T READ THIS CAR" : "IGNITION OFF?");
                if (wantCheck) car.setCheck(null, "The car is not answering. Turn the ignition on");
                wantCheck = false;
                if (wantRead || wantClear) {
                    wantRead = wantClear = false;
                    car.setCodeState("The car is not answering. Turn the ignition on");
                }
                Elm.pause(3000);
                if (stop) return;
            }
            say("OBD2");
            // Looks for faults by itself each time the car is started.
            wantRead = true;
            do {
                if (wantClear) {
                    wantClear = false;
                    // Checked again here: the car may have moved off since the button was pressed.
                    float v = car.get(Obd.SPEED);
                    if (!(v == 0)) car.setCodeState("Stop the car first");
                    else if (elm.clearCodes()) wantRead = true;
                    else car.setCodeState("The car refused to clear codes");
                }
                if (wantCheck) {
                    elm.check();
                    wantCheck = false;
                }
                if (wantRead) {
                    elm.readCodes();
                    wantRead = false;
                }
                if (stop) return;
            } while (elm.poll());
        }
    }
}
