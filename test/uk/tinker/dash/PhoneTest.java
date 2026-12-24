package uk.tinker.dash;

import static org.junit.Assert.*;
import android.bluetooth.*;
import android.content.Context;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowBluetoothAdapter;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 19, manifest = Config.NONE)
public class PhoneTest {
    private final Context c = RuntimeEnvironment.application;

    public static final class FakePan implements BluetoothProfile {
        int state = STATE_DISCONNECTED, asked;
        public boolean connect(BluetoothDevice d) { asked++; return true; }
        @Override public List<BluetoothDevice> getConnectedDevices() { return null; }
        @Override public List<BluetoothDevice> getDevicesMatchingConnectionStates(int[] s) { return null; }
        @Override public int getConnectionState(BluetoothDevice d) { return state; }
    }

    @Test public void joinsPhoneOnlyWhenOffline() {
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        ((ShadowBluetoothAdapter) Shadow.extract(a)).setEnabled(true);
        BluetoothDevice d = a.getRemoteDevice("00:11:22:33:44:55");
        ((ShadowBluetoothAdapter) Shadow.extract(a)).setBondedDevices(Collections.singleton(d));
        ((org.robolectric.shadows.ShadowBluetoothDevice) Shadow.extract(d)).setName("Galaxy A17");
        PhoneLink p = new PhoneLink(c);
        p.tick(1000, false);
        assertEquals("Set up", p.state);
        p.use(d);
        ReflectionHelpers.setField(p, "running", true);
        FakePan pan = new FakePan();
        p.onServiceConnected(5, pan);
        p.tick(5000, true);
        assertEquals(0, pan.asked);
        p.tick(9000, false);
        assertEquals(1, pan.asked);
        p.tick(13000, false);
        assertEquals("must leave time to join", 1, pan.asked);
        p.tick(60000, false);
        assertEquals(2, pan.asked);
        pan.state = BluetoothProfile.STATE_CONNECTED;
        p.tick(64000, true);
        assertEquals("Galaxy A17", p.state);
    }
}
