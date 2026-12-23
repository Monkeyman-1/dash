package uk.tinker.dash;

import static org.junit.Assert.*;
import android.app.Application;
import android.content.Context;
import java.io.File;
import java.net.*;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.util.ReflectionHelpers;

/** Checks Shell against the real Android 4.4 classes. Only the loading of a phone's own code format is stood in for. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 19, manifest = Config.NONE)
public class ShellTest {
    private final Context base = ((Application) RuntimeEnvironment.application).getBaseContext();

    /** Loads the app's classes afresh, as a downloaded version would be. */
    private static final class Fresh extends ClassLoader {
        Fresh() { super(Context.class.getClassLoader()); }

        @Override protected Class<?> loadClass(String n, boolean r) throws ClassNotFoundException {
            if (!n.startsWith("uk.tinker.dash.")) return super.loadClass(n, r);
            Class<?> c = findLoadedClass(n);
            if (c != null) return c;
            try (java.io.InputStream in = getResourceAsStream(n.replace('.', '/') + ".class")) {
                java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
                for (int x; (x = in.read()) >= 0; ) b.write(x);
                return defineClass(n, b.toByteArray(), 0, b.size());
            } catch (java.io.IOException e) {
                throw new ClassNotFoundException(n);
            }
        }
    }

    private static class Trial extends Shell {
        final List<String> opened = new ArrayList<String>();
        ClassLoader fresh = new Fresh();

        @Override protected ClassLoader open(Context c, File apk) {
            opened.add(apk.getName());
            return fresh;
        }
    }

    private Trial boot() {
        Trial t = new Trial();
        t.attachBaseContext(base);
        return t;
    }

    private void put(int code) throws Exception { Shell.file(base, code).createNewFile(); }

    @Test public void startsTheDownloadedVersion() throws Exception {
        Object loaded = ReflectionHelpers.getField(base, "mPackageInfo");
        ClassLoader old = ReflectionHelpers.getField(loaded, "mClassLoader");
        assertTrue(boot().opened.isEmpty());
        put(50);
        put(60);
        Trial t = boot();
        assertEquals("[60.apk]", t.opened.toString());
        // Android 4.4 uses this one whenever it is set. The test library replaces the method that reads it.
        ClassLoader now = ReflectionHelpers.getField(loaded, "mClassLoader");
        assertSame(t.fresh, now);
        Class<?> running = now.loadClass("uk.tinker.dash.Running");
        assertNotSame(Running.class, running);
        assertEquals(60, ((Integer) ReflectionHelpers.getStaticField(running, "code")).intValue());
        assertTrue(((String) ReflectionHelpers.getStaticField(running, "apk")).endsWith("60.apk"));
        assertNull(Running.apk);
        ReflectionHelpers.setField(loaded, "mClassLoader", old);
    }

    @Test public void carriesOnWhenItCannotLoad() throws Exception {
        put(60);
        Trial t = new Trial();
        t.fresh = ClassLoader.getSystemClassLoader().getParent();
        t.attachBaseContext(base);
        assertTrue(Shell.notes(base).getBoolean("cannot", false));
        assertTrue(boot().opened.isEmpty());
    }

    @Test public void goesBackAfterThreeCrashes() throws Exception {
        put(50);
        put(60);
        for (int i = 0; i < 3; i++) assertEquals("[60.apk]", boot().opened.toString());
        assertEquals("[50.apk]", boot().opened.toString());
        assertEquals(60, Shell.notes(base).getInt("bad", 0));
        assertFalse(Shell.file(base, 60).exists());
        for (int i = 0; i < 2; i++) assertEquals("[50.apk]", boot().opened.toString());
        assertTrue("nothing left, so the installed one runs", boot().opened.isEmpty());
        assertEquals(60, Shell.notes(base).getInt("bad", 0));
    }

    @Test public void settlingClearsTheCount() throws Exception {
        put(60);
        for (int i = 0; i < 8; i++) {
            assertEquals("[60.apk]", boot().opened.toString());
            ShadowLooper.runUiThreadTasksIncludingDelayedTasks();
        }
    }

    @Test public void ignoresOldAndOddFiles() throws Exception {
        for (int n : new int[]{3, 9, 12}) put(n);
        new File(Shell.folder(base), "13.apk.part").createNewFile();
        assertEquals(12, Shell.pick(Shell.folder(base).listFiles(), 9));
        assertFalse(Shell.file(base, 3).exists());
        assertFalse(Shell.file(base, 9).exists());
    }
}
