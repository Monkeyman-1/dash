package uk.tinker.dash;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.util.Base64;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.KeyStore;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManagerFactory;
import org.conscrypt.Conscrypt;

/** Web access. Android 4.4's own encryption and trusted certificates are too old for many sites, so the app carries newer ones. */
final class Net {
    private static SSLSocketFactory tls;

    private Net() {}

    /** Any connection counts: Wi-Fi, a phone's hotspot, Bluetooth or a SIM card. */
    static boolean online(Context c) {
        NetworkInfo n = ((ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE)).getActiveNetworkInfo();
        return n != null && n.isConnected();
    }

    /** Opens an address, following redirects, including those between http and https that Java won't follow itself. */
    static HttpURLConnection open(Context c, String address) throws Exception {
        URL u = new URL(address);
        for (int i = 0; i < 6; i++) {
            if (!u.getProtocol().equals("http") && !u.getProtocol().equals("https")) throw new IOException("not a web address");
            HttpURLConnection h = (HttpURLConnection) u.openConnection();
            if (h instanceof HttpsURLConnection) ((HttpsURLConnection) h).setSSLSocketFactory(tls(c));
            h.setInstanceFollowRedirects(false);
            h.setConnectTimeout(15000);
            h.setReadTimeout(30000);
            h.setUseCaches(false);
            h.setRequestProperty("User-Agent", "dash/0.7");
            int code = h.getResponseCode();
            if (code < 300 || code > 399) return h;
            String to = h.getHeaderField("Location");
            h.disconnect();
            if (to == null) throw new IOException("lost redirect");
            u = new URL(u, to);
        }
        throw new IOException("too many redirects");
    }

    /** False when nothing is there. */
    static boolean copy(Context c, String address, OutputStream to, int max) throws Exception {
        HttpURLConnection h = open(c, address);
        try {
            if (h.getResponseCode() == 404) return false;
            if (h.getResponseCode() != 200) throw new IOException("status " + h.getResponseCode());
            InputStream in = h.getInputStream();
            byte[] buf = new byte[16384];
            int n, total = 0;
            while ((n = in.read(buf)) > 0) {
                total += n;
                if (total > max) throw new IOException("too big");
                to.write(buf, 0, n);
            }
            return true;
        } finally {
            h.disconnect();
        }
    }

    /** Null when nothing is there. */
    static String text(Context c, String address, int max) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        return copy(c, address, b, max) ? b.toString("UTF-8") : null;
    }

    private static synchronized SSLSocketFactory tls(Context c) throws Exception {
        if (tls != null) return tls;
        SSLContext s = SSLContext.getInstance("TLS", Conscrypt.newProvider());
        s.init(null, trust(c.getAssets().open("roots.pem")).getTrustManagers(), null);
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
}
