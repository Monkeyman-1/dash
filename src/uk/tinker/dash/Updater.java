package uk.tinker.dash;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Calendar;
import javax.net.ssl.SSLException;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Fetches new versions of this app from GitHub over any connection. Android asks before installing,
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
        if (ready == null && (checkedAt == 0 || now - checkedAt > EVERY_MS) && Net.online(app)) check();
    }

    /** A connection just came up, so look now unless a check has only just run. */
    void connected(long now) {
        if (ready == null && (checkedAt == 0 || now - checkedAt > 60000 || !state.equals("Up to date"))) check();
    }

    synchronized void check() {
        if (worker != null && worker.isAlive()) return;
        checkedAt = Car.now();
        if (!Net.online(app)) {
            state = "Not online";
            return;
        }
        state = "Checking";
        worker = new Thread("update") {
            @Override public void run() { state = fetch(); }
        };
        worker.setPriority(Thread.MIN_PRIORITY);
        worker.start();
    }

    /** Which version is waiting to go on, such as "dash-0.7.apk". */
    String waiting() { return ready == null ? "" : ready.getName(); }

    /** Opens Android's own installer on the downloaded version. */
    Intent install() {
        return new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(ready), "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    String fetch() {
        try {
            PackageInfo mine = app.getPackageManager().getPackageInfo(app.getPackageName(), PackageManager.GET_SIGNATURES);
            String json = Net.text(app, site + "version.json", 1 << 16);
            if (json == null) return "None published";
            Release r = parse(json);
            File dir = app.getExternalFilesDir("update");
            if (dir == null) return "No storage";
            clean(dir, r.code > mine.versionCode ? r.file : "");
            if (r.code <= mine.versionCode) return "Up to date";
            File f = new File(dir, r.file);
            if (!f.exists() || !r.sha256.equals(sha256(f))) {
                state = "Downloading";
                File part = new File(dir, "part");
                OutputStream o = new FileOutputStream(part);
                try {
                    if (!Net.copy(app, site + r.file, o, MAX_BYTES)) return "Not there yet";
                } finally {
                    o.close();
                }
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
