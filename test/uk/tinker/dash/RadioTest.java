package uk.tinker.dash;

import static org.junit.Assert.*;
import android.bluetooth.*;
import android.content.Context;
import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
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
public class RadioTest {
    private final Context c = RuntimeEnvironment.application;

    private static String station(String name, String url, String codec, int hls) {
        return "{\"name\":\"" + name + "\",\"url_resolved\":\"" + url + "\",\"codec\":\"" + codec + "\",\"hls\":" + hls + "}";
    }

    @Test public void keepsOnlyPlayableStations() throws Exception {
        List<Radio.Station> s = Radio.parse("[" + station(" One ", "http://a/1", "MP3", 0) + "," + station("Two", "https://a/2", "AAC+", 0)
                + "," + station("Copy", "http://a/1", "MP3", 0) + "," + station("Ogg", "http://a/3", "OGG", 0)
                + "," + station("Hls", "http://a/4.m3u8", "UNKNOWN", 1) + "," + station("Hls2", "https://a/5.m3u8", "AAC", 1)
                + "," + station("Odd", "file:///etc", "MP3", 0) + "]");
        StringBuilder b = new StringBuilder();
        for (Radio.Station x : s) b.append(x.name).append(' ');
        assertEquals("One Two Hls ", b.toString());
        assertTrue(Radio.parse("[]").isEmpty());
    }

    @Test public void findsOtherAddressesForTheSameStation() {
        List<Radio.Station> found = new ArrayList<Radio.Station>();
        for (String n : new String[]{"Heart UK", "Heart 80s", "Heart London 106.2 FM", "Heart (128k)", "Hearts", "Heart Dance", "Radio X", "Heart"})
            found.add(new Radio.Station(n, "http://a/" + n));
        StringBuilder b = new StringBuilder();
        for (Radio.Station s : Radio.sameStation(new Radio.Station("Heart", "http://a/Heart"), found)) b.append(s.url.substring(9)).append('|');
        assertEquals("Heart UK|Heart London 106.2 FM|Heart (128k)|", b.toString());
        found.add(new Radio.Station("Radio X UK", "http://b"));
        assertEquals(2, Radio.sameStation(new Radio.Station("Radio X", "http://c"), found).size());
    }

    @Test public void savesAChosenStation() {
        Radio r = Radio.get(c);
        assertEquals(8, r.stations.size());
        r.save(2, new Radio.Station("Mine", "http://a/mine"));
        ReflectionHelpers.setStaticField(Radio.class, "one", null);
        assertEquals("Mine", Radio.get(c).stations.get(2).name);
        assertEquals("Heart", Radio.get(c).stations.get(0).name);
        ReflectionHelpers.setStaticField(Radio.class, "one", null);
    }

    @Test(timeout = 20000) public void relayFollowsRedirectsAndSwitches() throws Exception {
        HttpServer web = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        final byte[] sound = new byte[50000];
        new Random(1).nextBytes(sound);
        web.createContext("/go", new HttpHandler() {
            @Override public void handle(HttpExchange x) throws IOException {
                x.getResponseHeaders().add("Location", "/live");
                x.sendResponseHeaders(302, -1);
                x.close();
            }
        });
        web.createContext("/live", new HttpHandler() {
            @Override public void handle(HttpExchange x) throws IOException {
                x.getResponseHeaders().add("Content-Type", "audio/aacp");
                x.sendResponseHeaders(200, 0);
                x.getResponseBody().write(sound);
                x.close();
            }
        });
        web.start();
        try {
            String base = "http://127.0.0.1:" + web.getAddress().getPort();
            Relay r = new Relay(c);
            HttpURLConnection h = (HttpURLConnection) new URL(r.serve(base + "/go")).openConnection();
            assertEquals("audio/aacp", h.getContentType());
            ByteArrayOutputStream got = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = h.getInputStream().read(buf)) > 0) got.write(buf, 0, n);
            assertArrayEquals(sound, got.toByteArray());
            assertEquals(502, ((HttpURLConnection) new URL(r.serve(base + "/nothing")).openConnection()).getResponseCode());
        } finally {
            web.stop(0);
        }
    }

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
