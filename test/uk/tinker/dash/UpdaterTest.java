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
    private boolean runs = true;
    private int shell = Shell.VERSION;

    private static java.security.PrivateKey key;
    private static String cert;

    /** A throwaway key and certificate, made fresh for each run. */
    @BeforeClass public static void makeKey() throws Exception {
        File f = File.createTempFile("dash", ".jks");
        f.delete();
        String tool = System.getProperty("java.home") + "/../bin/keytool";
        if (!new File(tool).exists()) tool = "keytool";
        assertEquals(0, new ProcessBuilder(tool, "-genkeypair", "-keyalg", "RSA", "-keysize", "2048", "-alias", "a", "-dname", "CN=t",
                "-storetype", "JKS", "-keystore", f.getPath(), "-storepass", "secret", "-keypass", "secret").redirectErrorStream(true).start().waitFor());
        java.security.KeyStore k = java.security.KeyStore.getInstance("JKS");
        k.load(new FileInputStream(f), "secret".toCharArray());
        key = (java.security.PrivateKey) k.getKey("a", "secret".toCharArray());
        cert = new Signature(k.getCertificate("a").getEncoded()).toCharsString();
        f.delete();
    }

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
        mine = info(3, cert);
        pm().addPackage(mine);
        u = new Updater(c, "http://127.0.0.1:" + web.getAddress().getPort() + "/") {
            @Override PackageInfo read(File apk) { return inside; }

            @Override boolean runs(File apk) { return runs; }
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
        java.security.Signature s = java.security.Signature.getInstance("SHA256withRSA");
        s.initSign(key);
        s.update((code + "\n0." + code + "\n" + file + "\n" + sha + "\n" + shell + "\n").getBytes("UTF-8"));
        files.put("version.json", ("{\"code\":" + code + ",\"name\":\"0." + code + "\",\"file\":\"" + file + "\",\"sha256\":\"" + sha
                + "\",\"shell\":" + shell + ",\"sig\":\"" + Base64.getEncoder().encodeToString(s.sign()) + "\"}").getBytes("UTF-8"));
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
        inside = info(4, cert);
        assertEquals("Restart for 0.4", u.fetch());
        assertTrue(u.ready() && u.quiet());
        assertTrue(Shell.file(c, 4).exists());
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

    @Test public void usesTheInstallerWhenItMust() throws Exception {
        inside = info(4, cert);
        shell++;
        publish(4, "dash-0.4.apk", "deep", sha("deep"));
        assertEquals("Install 0.4", u.fetch());
        assertFalse(u.quiet());
        shell--;
        runs = false;
        publish(4, "dash-0.4.apk", "deep", sha("deep"));
        assertEquals("Install 0.4", u.fetch());
        assertFalse("a version that can't run must not be left in place", Shell.file(c, 4).exists());
    }

    @Test public void refusesAForgedVersionFile() throws Exception {
        inside = info(4, cert);
        publish(4, "dash-0.4.apk", "real", sha("real"));
        String real = new String(files.get("version.json"), "UTF-8");
        files.put("dash-0.4.apk", "evil".getBytes());
        files.put("version.json", real.replace(sha("real"), sha("evil")).getBytes("UTF-8"));
        assertEquals("Wrong signature", u.fetch());
        assertFalse(u.ready());
        files.put("version.json", real.replaceAll(",\"sig.*", "}").getBytes("UTF-8"));
        assertEquals("Bad version file", u.fetch());
    }

    @Test public void skipsAVersionThatCrashed() throws Exception {
        inside = info(4, cert);
        Shell.notes(c).edit().putInt("bad", 4).commit();
        publish(4, "dash-0.4.apk", "x", sha("x"));
        assertEquals("Waiting for a fix", u.fetch());
        publish(5, "dash-0.5.apk", "y", sha("y"));
        inside = info(5, cert);
        assertEquals("Restart for 0.5", u.fetch());
    }

    @Test public void readsEveryRoot() throws Exception {
        javax.net.ssl.X509TrustManager t = (javax.net.ssl.X509TrustManager) Net.trust(
                new FileInputStream(System.getProperty("roots"))).getTrustManagers()[0];
        assertEquals(Integer.getInteger("count").intValue(), t.getAcceptedIssuers().length);
    }
}
