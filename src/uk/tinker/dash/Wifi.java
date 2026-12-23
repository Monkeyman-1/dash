package uk.tinker.dash;

import android.content.Context;
import android.net.wifi.SupplicantState;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.provider.Settings;
import java.util.List;

/** Keeps Wi-Fi on and joined to any network the phone already knows, such as home or a phone's hotspot. */
final class Wifi {
    private static final long LOOK_MS = 2000, RETRY_MS = 45000;
    private final Context app;
    private final WifiManager wifi;
    private final WifiManager.WifiLock lock;
    private long lookedAt, triedAt;
    private boolean joined;
    String state = "";

    Wifi(Context c) {
        app = c.getApplicationContext();
        wifi = (WifiManager) app.getSystemService(Context.WIFI_SERVICE);
        lock = wifi.createWifiLock(WifiManager.WIFI_MODE_FULL, "dash");
        lock.setReferenceCounted(false);
    }

    void start() {
        lookedAt = triedAt = 0;
        lock.acquire();
    }

    void stop() { lock.release(); }

    /** True once each time a connection comes up. */
    boolean tick(long now) {
        if (lookedAt != 0 && now - lookedAt < LOOK_MS) return false;
        lookedAt = now;
        boolean was = joined;
        joined = look(now);
        return joined && !was;
    }

    private boolean look(long now) {
        if (Settings.Global.getInt(app.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) != 0) {
            state = "Flight mode";
            return false;
        }
        boolean due = triedAt == 0 || now - triedAt > RETRY_MS;
        if (!wifi.isWifiEnabled()) {
            state = "Turning on";
            if (due) {
                triedAt = now;
                wifi.setWifiEnabled(true);
            }
            return false;
        }
        WifiInfo i = wifi.getConnectionInfo();
        SupplicantState s = i == null ? null : i.getSupplicantState();
        if (s == SupplicantState.COMPLETED) {
            if (i.getIpAddress() == 0) {
                state = "Joining";
                return false;
            }
            state = i.getSSID() == null ? "Connected" : i.getSSID().replaceAll("^\"|\"$", "");
            return true;
        }
        List<WifiConfiguration> known = wifi.getConfiguredNetworks();
        if (known != null && known.isEmpty()) {
            state = "Choose";
            return false;
        }
        state = "Looking";
        // Halfway through joining: trying again now would only start it over.
        boolean busy = s == SupplicantState.AUTHENTICATING || s == SupplicantState.ASSOCIATING
                || s == SupplicantState.ASSOCIATED || s == SupplicantState.FOUR_WAY_HANDSHAKE
                || s == SupplicantState.GROUP_HANDSHAKE;
        if (known != null && due && !busy) {
            triedAt = now;
            // Android gives up on a network after a few failed tries. This puts every known one back in play.
            for (WifiConfiguration k : known) wifi.enableNetwork(k.networkId, false);
            wifi.startScan();
            wifi.reconnect();
        }
        return false;
    }
}
