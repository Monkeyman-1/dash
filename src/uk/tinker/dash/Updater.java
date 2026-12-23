package uk.tinker.dash;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.util.Base64;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.util.Arrays;
import java.util.Calendar;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;
import org.conscrypt.Conscrypt;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Fetches new versions of this app from GitHub over Wi-Fi. Android asks before installing,
 * and refuses anything not signed with the same key as the version already on the phone.
 */
class Updater {
    private static final String SITE = "https://raw.githubusercontent.com/Monkeyman-1/dash/updates/";
    private static final int MAX_BYTES = 30 << 20;
    private static final long EVERY_MS = 30 * 60000;

    /** What the published version.json says. */
    static final class Release {
        int code;
        String name, file, sha256;
    }

    private final Context app;
    private final String site;
    private SSLSocketFactory tls;
    private Thread worker;
    private long checkedAt;
    private volatile File ready;
    volatile String state = "Check now";

    Updater(Context c) { this(c, SITE); }

    Updater(Context c, String site) {
        app = c.getApplicationContext();
        this.site = site;
    }

    boolean ready() { return ready != null; }

    /** Called often. Does nothing unless a check is due. */
    void tick(long now) {
        if (ready == null && (checkedAt == 0 || now - checkedAt > EVERY_MS) && onWifi()) check();
    }

    /** A connection just came up, so look now unless a check has only just run. */
    void connected(long now) {
        if (ready == null && (checkedAt == 0 || now - checkedAt > 60000 || !state.equals("Up to date"))) check();
    }

    synchronized void check() {
        if (worker != null && worker.isAlive()) return;
        checkedAt = Car.now();
        if (!onWifi()) {
            state = "Needs Wi-Fi";
            return;
        }
        state = "Checking";
        worker = new Thread("update") {
            @Override public void run() { state = fetch(); }
        };
        worker.setPriority(Thread.MIN_PRIORITY);
        worker.start();
    }

    /** Opens Android's own installer on the downloaded version. */
    Intent install() {
        return new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(ready), "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    private boolean onWifi() {
        NetworkInfo n = ((ConnectivityManager) app.getSystemService(Context.CONNECTIVITY_SERVICE)).getActiveNetworkInfo();
        return n != null && n.isConnected() && n.getType() == ConnectivityManager.TYPE_WIFI;
    }

    String fetch() {
        try {
            PackageInfo mine = app.getPackageManager().getPackageInfo(app.getPackageName(), PackageManager.GET_SIGNATURES);
            byte[] json = get("version.json", 1 << 16);
            if (json == null) return "None published";
            Release r = parse(new String(json, "UTF-8"));
            File dir = app.getExternalFilesDir("update");
            if (dir == null) return "No storage";
            clean(dir, r.code > mine.versionCode ? r.file : "");
            if (r.code <= mine.versionCode) return "Up to date";
            File f = new File(dir, r.file);
            if (!f.exists() || !r.sha256.equals(sha256(f))) {
                state = "Downloading";
                File part = new File(dir, "part");
                if (!download(r.file, part)) return "Not there yet";
                if (!r.sha256.equals(sha256(part)) || !part.renameTo(f)) {
                    part.delete();
                    return "Bad download";
                }
            }
            if (!mineToo(f, mine, r.code)) {
                f.delete();
                return "Wrong signature";
            }
            ready = f;
            return "Install " + r.name;
        } catch (SSLException e) {
            // Certificates look out of date when the phone's clock is wrong, which a flat battery can cause.
            return Calendar.getInstance().get(Calendar.YEAR) < 2026 ? "Set phone date" : "Secure link failed";
        } catch (IOException e) {
            return "Can't reach GitHub";
        } catch (JSONException e) {
            return "Bad version file";
        } catch (Exception e) {
            return "Update failed";
        } catch (LinkageError e) {
            return "Update failed";
        }
    }

    PackageInfo read(File apk) {
        return app.getPackageManager().getPackageArchiveInfo(apk.getPath(), PackageManager.GET_SIGNATURES);
    }

    private boolean mineToo(File f, PackageInfo mine, int code) {
        PackageInfo p = read(f);
        return p != null && p.packageName.equals(mine.packageName) && p.versionCode == code
                && p.signatures != null && Arrays.equals(p.signatures, mine.signatures);
    }

    static Release parse(String s) throws JSONException {
        JSONObject j = new JSONObject(s);
        Release r = new Release();
        r.code = j.getInt("code");
        r.name = j.getString("name");
        r.file = j.getString("file");
        r.sha256 = j.getString("sha256");
        // The name becomes a path on the phone, so nothing but the expected shape is allowed.
        if (!r.file.matches("dash-[0-9.]{1,12}\\.apk") || r.name.length() > 12) throw new JSONException("bad name");
        return r;
    }

    private static void clean(File dir, String keep) {
        File[] all = dir.listFiles();
        if (all != null) for (File f : all) if (!f.getName().equals(keep)) f.delete();
    }

    private byte[] get(String name, int max) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        return copy(name, b, max) ? b.toByteArray() : null;
    }

    private boolean download(String name, File to) throws Exception {
        OutputStream o = new FileOutputStream(to);
        try {
            return copy(name, o, MAX_BYTES);
        } finally {
            o.close();
        }
    }

    /** False when the file isn't there. */
    private boolean copy(String name, OutputStream to, int max) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(site + name).openConnection();
        try {
            if (c instanceof HttpsURLConnection) ((HttpsURLConnection) c).setSSLSocketFactory(tls());
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setUseCaches(false);
            c.setRequestProperty("User-Agent", "dash-updater");
            int code = c.getResponseCode();
            if (code == 404) return false;
            if (code != 200) throw new IOException("status " + code);
            InputStream in = c.getInputStream();
            byte[] buf = new byte[16384];
            int n, total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > max) throw new IOException("too big");
                to.write(buf, 0, n);
            }
            return true;
        } finally {
            c.disconnect();
        }
    }

    /** Android 4.4's own encryption and list of trusted certificates are too old for GitHub, so the app carries newer ones. */
    private SSLSocketFactory tls() throws Exception {
        if (tls != null) return tls;
        SSLContext s = SSLContext.getInstance("TLS", Conscrypt.newProvider());
        s.init(null, trust(app.getAssets().open("roots.pem")).getTrustManagers(), null);
        return tls = s.getSocketFactory();
    }

    static TrustManagerFactory trust(InputStream pem) throws Exception {
        KeyStore k = KeyStore.getInstance(KeyStore.getDefaultType());
        k.load(null, null);
        try {
            int i = 0;
            CertificateFactory x = CertificateFactory.getInstance("X.509");
            BufferedReader in = new BufferedReader(new InputStreamReader(pem, "US-ASCII"));
            StringBuilder b = new StringBuilder();
            for (String l = in.readLine(); l != null; l = in.readLine()) {
                if (l.startsWith("-----BEGIN")) b.setLength(0);
                else if (!l.startsWith("-----END")) b.append(l);
                else try {
                    k.setCertificateEntry("root" + i, x.generateCertificate(
                            new ByteArrayInputStream(Base64.decode(b.toString(), Base64.DEFAULT))));
                    i++;
                } catch (CertificateException e) { /* a kind this Android can't read, so do without it */ }
            }
            if (i == 0) throw new IOException("no certificates");
        } finally {
            pem.close();
        }
        TrustManagerFactory t = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        t.init(k);
        return t;
    }

    static String sha256(File f) throws Exception {
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        InputStream in = new java.io.FileInputStream(f);
        try {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) d.update(buf, 0, n);
        } finally {
            in.close();
        }
        StringBuilder s = new StringBuilder();
        for (byte b : d.digest()) s.append(String.format("%02x", b));
        return s.toString();
    }
}
