package uk.tinker.dash;

import android.app.Application;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.os.Handler;
import dalvik.system.DexClassLoader;
import java.io.File;
import java.lang.reflect.Field;

/**
 * Runs first. If the Updater has put a newer version in private storage, everything else in the app is taken from there
 * instead of from the version Android installed, so an update needs no install screen. A version that keeps crashing as
 * it starts is dropped for the one before.
 *
 * This class always comes from the installed version. It mustn't touch any other class of the app directly, or the old
 * one gets loaded. Raise VERSION when a change needs a real install: the manifest, res, or the libraries in lib.
 */
public class Shell extends Application {
    static final int VERSION = 1;
    private static final int TRIES = 3, SETTLED_MS = 8000;

    static File folder(Context c) { return c.getDir("versions", 0); }

    static File file(Context c, int code) { return new File(folder(c), code + ".apk"); }

    static SharedPreferences notes(Context c) { return c.getSharedPreferences("shell", 0); }

    @Override protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        try {
            start(base);
        } catch (Exception e) {
            // Carry on with the installed version.
        } catch (LinkageError e) {
            // The same.
        }
    }

    private void start(Context base) throws Exception {
        final SharedPreferences notes = notes(base);
        if (notes.getBoolean("cannot", false)) return;
        int installed = base.getPackageManager().getPackageInfo(base.getPackageName(), 0).versionCode;
        int code = pick(folder(base).listFiles(), installed);
        if (code == 0) return;
        int tries = notes.getInt("tries" + code, 0);
        if (tries >= TRIES) {
            notes.edit().putInt("bad", Math.max(code, notes.getInt("bad", 0))).commit();
            if (file(base, code).delete()) start(base);
            return;
        }
        notes.edit().putInt("tries" + code, tries + 1).commit();
        final String settled = "tries" + code;
        new Handler().postDelayed(new Runnable() {
            @Override public void run() { notes.edit().remove(settled).apply(); }
        }, SETTLED_MS);
        try {
            use(base, file(base, code), code);
        } catch (Exception e) {
            // This phone can't do it this way, so the Updater goes back to Android's installer.
            notes.edit().putBoolean("cannot", true).commit();
            throw e;
        }
    }

    /** The newest downloaded version worth running, or 0 for the installed one. */
    static int pick(File[] files, int installed) {
        int best = 0;
        if (files == null) return 0;
        for (File f : files) {
            if (!f.getName().matches("[0-9]{1,8}\\.apk")) continue;
            int code = Integer.parseInt(f.getName().replace(".apk", ""));
            if (code <= installed) f.delete();
            else if (code > best) best = code;
        }
        return best;
    }

    private void use(Context base, File apk, int code) throws Exception {
        ClassLoader loader = open(base, apk);
        Class<?> running = loader.loadClass("uk.tinker.dash.Running");
        set(running, null, "apk", apk.getPath());
        set(running, null, "code", code);
        set(running, null, "shell", VERSION);
        // Android makes every screen and service of the app with this loader.
        Object loaded = field(base.getClass(), "mPackageInfo").get(base);
        set(loaded.getClass(), loaded, "mClassLoader", loader);
        Thread.currentThread().setContextClassLoader(loader);
    }

    /** Its parent is Android itself rather than this app, so nothing comes from the installed version by mistake. */
    protected ClassLoader open(Context c, File apk) { return loader(c, apk); }

    static ClassLoader loader(Context c, File apk) {
        ApplicationInfo i = c.getApplicationInfo();
        return new DexClassLoader(apk.getPath(), c.getDir("optimised", 0).getPath(), i.nativeLibraryDir, Context.class.getClassLoader());
    }

    private static Field field(Class<?> c, String name) throws NoSuchFieldException {
        Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static void set(Class<?> c, Object of, String name, Object value) throws Exception { field(c, name).set(of, value); }
}
