package uk.tinker.dash;

import static org.junit.Assert.*;
import java.io.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;

public class ClipTest {
    @Rule public TemporaryFolder t = new TemporaryFolder();

    private void file(String n) throws IOException {
        FileOutputStream o = new FileOutputStream(new File(t.getRoot(), n));
        o.write(new byte[100]);
        o.close();
    }

    @Test public void deletesOldestAndSparesKept() throws IOException {
        for (String n : new String[]{"clip_1.mp4", "clip_2.mp4", "clip_3.mp4", "kept_0.mp4"}) file(n);
        assertTrue(DashCam.makeRoom(t.getRoot(), 0, 200));
        assertFalse(new File(t.getRoot(), "clip_1.mp4").exists());
        assertTrue(new File(t.getRoot(), "clip_2.mp4").exists());
        assertTrue(new File(t.getRoot(), "kept_0.mp4").exists());
        assertFalse(DashCam.makeRoom(t.getRoot(), Long.MAX_VALUE, 200));
        assertTrue(new File(t.getRoot(), "kept_0.mp4").exists());
    }
}
