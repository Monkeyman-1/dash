package uk.tinker.dash;

import static org.junit.Assert.*;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.Signature;
import com.sun.net.httpserver.*;
import java.io.*;
import java.net.InetSocketAddress;
import java.util.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 19, manifest = Config.NONE)
public class UpdaterTest {
    private final Map<String, byte[]> files = new HashMap<String, byte[]>();
    private HttpServer web;
    private Context c;
    private Updater u;
    private File dir;
    private PackageInfo mine, inside;

    @Before public void setUp() throws Exception {
        web = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        web.createContext("/", new HttpHandler() {
            @Override public void handle(HttpExchange x) throws IOException {
                byte[] b = files.get(x.getRequestURI().getPath().substring(1));
                x.sendResponseHeaders(b == null ? 404 : 200, b == null ? -1 : b.length);
                if (b != null) x.getResponseBody().write(b);
                x.close();
            }
        });
        web.start();
        c = RuntimeEnvironment.application;
        mine = info(3, "aa");
        pm().addPackage(mine);
        u = new Updater(c, "http://127.0.0.1:" + web.getAddress().getPort() + "/") {
            @Override PackageInfo read(File apk) { return inside; }
        };
        dir = c.getExternalFilesDir("update");
    }

    private org.robolectric.shadows.ShadowPackageManager pm() {
        return org.robolectric.shadow.api.Shadow.extract(c.getPackageManager());
    }

    @After public void tearDown() { web.stop(0); }

    private PackageInfo info(int code, String key) {
        PackageInfo p = new PackageInfo();
        p.packageName = c.getPackageName();
        p.versionCode = code;
        p.signatures = new Signature[]{new Signature(key)};
        return p;
    }

    private void publish(int code, String file, String body, String sha) throws Exception {
        files.put(file, body.getBytes("UTF-8"));
        files.put("version.json", ("{\"code\":" + code + ",\"name\":\"0." + code + "\",\"file\":\"" + file
                + "\",\"sha256\":\"" + sha + "\"}").getBytes("UTF-8"));
    }

    private static String sha(String s) throws Exception {
        File f = File.createTempFile("dash", "x");
        FileOutputStream o = new FileOutputStream(f);
        o.write(s.getBytes("UTF-8"));
        o.close();
        return Updater.sha256(f);
    }

    @Test public void findsNewVersionOnly() throws Exception {
        assertEquals("None published", u.fetch());
        publish(3, "dash-0.3.apk", "same", sha("same"));
        assertEquals("Up to date", u.fetch());
        assertFalse(u.ready());
        publish(4, "dash-0.4.apk", "newer", sha("newer"));
        inside = info(4, "aa");
        assertEquals("Install 0.4", u.fetch());
        assertTrue(u.ready());
        assertTrue(u.install().getDataString().endsWith("dash-0.4.apk"));
        web.stop(0);
        assertEquals("Can't reach GitHub", u.fetch());
    }

    @Test public void refusesBadFiles() throws Exception {
        publish(4, "dash-0.4.apk", "damaged", sha("original"));
        assertEquals("Bad download", u.fetch());
        publish(4, "dash-0.4.apk", "impostor", sha("impostor"));
        inside = info(4, "bb");
        assertEquals("Wrong signature", u.fetch());
        assertFalse(u.ready());
        assertEquals(0, dir.list().length);
        publish(4, "../dash-0.4.apk", "x", sha("x"));
        assertEquals("Bad version file", u.fetch());
    }

    @Test public void readsEveryRoot() throws Exception {
        javax.net.ssl.X509TrustManager t = (javax.net.ssl.X509TrustManager) Updater.trust(
                new FileInputStream(System.getProperty("roots"))).getTrustManagers()[0];
        assertEquals(Integer.getInteger("count").intValue(), t.getAcceptedIssuers().length);
    }
}
