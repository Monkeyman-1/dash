package uk.tinker.dash;

import static org.junit.Assert.*;
import android.content.Context;
import android.net.wifi.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.*;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 19, manifest = Config.NONE)
public class WifiTest {
    @Test public void turnsOnRejoinsAndReportsOnce() throws Exception {
        WifiManager m = (WifiManager) RuntimeEnvironment.application.getSystemService(Context.WIFI_SERVICE);
        ShadowWifiManager sm = Shadow.extract(m);
        WifiInfo info = Shadow.newInstanceOf(WifiInfo.class);
        ShadowWifiInfo si = Shadow.extract(info);
        sm.setConnectionInfo(info);
        m.setWifiEnabled(false);
        Wifi w = new Wifi(RuntimeEnvironment.application);
        w.start();
        assertFalse(w.tick(1000));
        assertTrue(m.isWifiEnabled());
        ReflectionHelpers.setField(info, "mSupplicantState", SupplicantState.DISCONNECTED);
        assertFalse(w.tick(4000));
        assertEquals("Choose", w.state);
        WifiConfiguration c = new WifiConfiguration();
        c.SSID = "\"Hotspot\"";
        int id = m.addNetwork(c);
        assertFalse(w.tick(60000));
        assertEquals("Looking", w.state);
        assertEquals(id, sm.getLastEnabledNetwork().first.intValue());
        assertFalse("must not drop the other networks", sm.getLastEnabledNetwork().second);
        ReflectionHelpers.setField(info, "mSupplicantState", SupplicantState.COMPLETED);
        si.setSSID("\"Hotspot\"");
        assertFalse(w.tick(63000));
        assertEquals("Joining", w.state);
        ReflectionHelpers.setField(info, "mIpAddress", java.net.InetAddress.getByName("192.168.43.7"));
        assertTrue(w.tick(66000));
        assertEquals("Hotspot", w.state);
        assertFalse(w.tick(69000));
        w.stop();
    }
}
