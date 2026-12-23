package uk.tinker.dash;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.res.AssetManager;
import java.io.IOException;

/** Which version is running. Shell fills this in when it isn't the installed one. */
final class Running {
    /** The file it came from, or null for the installed version. */
    static String apk;
    static int code;
    /** The installed version's Shell.VERSION, which may be older than this code's. */
    static int shell = Shell.VERSION;
    private static AssetManager assets;

    private Running() {}

    static int code(Context c) { return apk == null ? info(c).versionCode : code; }

    static String name(Context c) {
        String n = info(c).versionName;
        return n == null ? "" : n;
    }

    private static PackageInfo info(Context c) {
        PackageManager p = c.getPackageManager();
        PackageInfo i = null;
        try {
            i = apk == null ? p.getPackageInfo(c.getPackageName(), 0) : p.getPackageArchiveInfo(apk, 0);
        } catch (PackageManager.NameNotFoundException e) { /* handled below */ }
        return i == null ? new PackageInfo() : i;
    }

    /** The fonts and certificates that belong to the running version. */
    static synchronized AssetManager assets(Context c) throws IOException {
        if (apk == null) return c.getAssets();
        if (assets != null) return assets;
        try {
            AssetManager a = AssetManager.class.newInstance();
            AssetManager.class.getMethod("addAssetPath", String.class).invoke(a, apk);
            return assets = a;
        } catch (Exception e) {
            throw new IOException("no assets");
        }
    }
}
