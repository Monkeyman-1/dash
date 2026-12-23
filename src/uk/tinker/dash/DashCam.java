package uk.tinker.dash;

import android.content.Context;
import android.hardware.Camera;
import android.media.CamcorderProfile;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.HandlerThread;
import android.view.SurfaceHolder;
import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

/** Records two minute clips in a loop, deleting the oldest. A clip with a hard knock in it is kept. */
@SuppressWarnings("deprecation")
final class DashCam implements SurfaceHolder.Callback, MediaRecorder.OnInfoListener, MediaRecorder.OnErrorListener {
    private static final int CLIP_MS = 120000;
    private static final long MB = 1 << 20, KEEP_FREE = 300 * MB, MAX_CLIPS = 2000 * MB;
    private final Context app;
    private final HandlerThread thread = new HandlerThread("cam");
    private final Handler h;
    // Everything below is touched only on the camera thread, apart from the volatile fields.
    private Camera camera;
    private MediaRecorder recorder;
    private File clip;
    private SurfaceHolder holder;
    private boolean wantPreview, wantRecord, sound, bumped;
    private int rotation;
    volatile boolean open, recording;
    volatile String state = "";

    DashCam(Context c) {
        app = c.getApplicationContext();
        thread.start();
        h = new Handler(thread.getLooper());
    }

    void set(final boolean preview, final boolean record, final boolean withSound, final int degrees) {
        h.post(new Runnable() {
            @Override public void run() {
                boolean turned = degrees != rotation;
                wantPreview = preview;
                wantRecord = record;
                sound = withSound;
                rotation = degrees;
                if (turned) close();
                update();
            }
        });
    }

    void bump() {
        h.post(new Runnable() {
            @Override public void run() { bumped = recorder != null; }
        });
    }

    void end() {
        h.post(new Runnable() {
            @Override public void run() {
                close();
                thread.quit();
            }
        });
    }

    @Override public void surfaceCreated(SurfaceHolder s) { }

    @Override public void surfaceChanged(final SurfaceHolder s, int f, int w, int ht) {
        h.post(new Runnable() {
            @Override public void run() {
                if (holder != null) return;
                holder = s;
                update();
            }
        });
    }

    @Override public void surfaceDestroyed(SurfaceHolder s) {
        // The surface must not be used after this returns, so wait for the camera to let go.
        final Object done = new Object();
        final boolean[] ok = {false};
        synchronized (done) {
            if (!h.post(new Runnable() {
                @Override public void run() {
                    try {
                        holder = null;
                        close();
                    } finally {
                        synchronized (done) {
                            ok[0] = true;
                            done.notify();
                        }
                    }
                }
            })) return;
            long end = System.currentTimeMillis() + 3000;
            while (!ok[0] && System.currentTimeMillis() < end) {
                try { done.wait(500); } catch (InterruptedException e) { return; }
            }
        }
    }

    private void update() {
        if (holder == null || !(wantPreview || wantRecord)) {
            close();
            return;
        }
        try {
            if (camera == null) {
                camera = Camera.open(0);
                Camera.CameraInfo i = new Camera.CameraInfo();
                Camera.getCameraInfo(0, i);
                camera.setDisplayOrientation((i.orientation - rotation + 360) % 360);
                Camera.Parameters q = camera.getParameters();
                for (Camera.Size z : q.getSupportedPreviewSizes()) {
                    if (z.width != 640 || z.height != 480) continue;
                    q.setPreviewSize(640, 480);
                    camera.setParameters(q);
                    break;
                }
                camera.setPreviewDisplay(holder);
                camera.startPreview();
                open = true;
                if (!wantRecord) state = "Ready to record";
            }
            if (wantRecord && recorder == null) startClip();
            else if (!wantRecord && recorder != null) {
                stopClip();
                state = "Saved";
            }
        } catch (IOException e) {
            fail("Camera problem");
        } catch (RuntimeException e) {
            fail("Camera is busy or not working");
        }
    }

    private void fail(String s) {
        wantRecord = false;
        close();
        state = s;
    }

    private File dir() {
        File best = null;
        // The last folder listed is on the memory card, when there is one.
        for (File f : app.getExternalFilesDirs("clips")) if (f != null) best = f;
        return best;
    }

    /** Deletes old clips until there is room. False when there still isn't enough. */
    static boolean makeRoom(File dir, long keepFree, long maxClips) {
        File[] all = dir.listFiles();
        if (all == null) return false;
        Arrays.sort(all);
        long used = 0;
        for (File f : all) if (f.getName().startsWith("clip_")) used += f.length();
        for (File f : all) {
            if (used <= maxClips && dir.getUsableSpace() >= keepFree) break;
            if (!f.getName().startsWith("clip_")) continue;
            long n = f.length();
            if (f.delete()) used -= n;
        }
        return dir.getUsableSpace() >= keepFree;
    }

    private void startClip() throws IOException {
        File d = dir();
        if (d == null || !makeRoom(d, KEEP_FREE, MAX_CLIPS)) {
            wantRecord = false;
            state = "Not enough space. Add a memory card";
            return;
        }
        clip = new File(d, "clip_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.UK).format(new Date()) + ".mp4");
        bumped = false;
        recorder = new MediaRecorder();
        camera.unlock();
        recorder.setCamera(camera);
        if (sound) recorder.setAudioSource(MediaRecorder.AudioSource.CAMCORDER);
        recorder.setVideoSource(MediaRecorder.VideoSource.CAMERA);
        CamcorderProfile q = CamcorderProfile.get(0, CamcorderProfile.QUALITY_HIGH);
        if (sound) recorder.setProfile(q);
        else {
            recorder.setOutputFormat(q.fileFormat);
            recorder.setVideoFrameRate(q.videoFrameRate);
            recorder.setVideoSize(q.videoFrameWidth, q.videoFrameHeight);
            recorder.setVideoEncodingBitRate(q.videoBitRate);
            recorder.setVideoEncoder(q.videoCodec);
        }
        Camera.CameraInfo i = new Camera.CameraInfo();
        Camera.getCameraInfo(0, i);
        recorder.setOrientationHint((i.orientation - rotation + 360) % 360);
        recorder.setPreviewDisplay(holder.getSurface());
        recorder.setMaxDuration(CLIP_MS);
        recorder.setOnInfoListener(this);
        recorder.setOnErrorListener(this);
        recorder.setOutputFile(clip.getPath());
        recorder.prepare();
        recorder.start();
        recording = true;
        state = "Recording " + q.videoFrameWidth + "x" + q.videoFrameHeight;
    }

    private void stopClip() {
        if (recorder == null) return;
        boolean good = recording;
        try {
            if (recording) recorder.stop();
        } catch (RuntimeException e) {
            good = false;  // stopped before a single frame was saved
        }
        recorder.release();
        recorder = null;
        recording = false;
        if (camera != null) try { camera.lock(); } catch (RuntimeException e) { /* camera already gone */ }
        if (clip != null) {
            if (!good) clip.delete();
            else if (bumped) clip.renameTo(new File(clip.getParentFile(), clip.getName().replace("clip_", "kept_")));
        }
        clip = null;
    }

    private void close() {
        stopClip();
        if (camera != null) {
            camera.stopPreview();
            camera.release();
            camera = null;
        }
        open = false;
    }

    @Override public void onInfo(final MediaRecorder r, int what, int extra) {
        if (what != MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) return;
        h.post(new Runnable() {
            @Override public void run() {
                if (r != recorder) return;
                stopClip();
                update();
            }
        });
    }

    @Override public void onError(MediaRecorder r, int what, int extra) {
        h.post(new Runnable() {
            @Override public void run() { fail("Recording stopped with an error"); }
        });
    }
}
