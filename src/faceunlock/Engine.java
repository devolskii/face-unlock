package faceunlock;

import android.content.Context;
import android.graphics.*;
import android.hardware.camera2.*;
import android.hardware.camera2.params.*;
import android.media.*;
import android.os.*;
import android.util.*;
import android.view.Surface;
import java.nio.ByteBuffer;
import java.util.*;

/** Front camera plus models on one worker thread. The app and the lock screen use the same path. */
final class Engine {
    interface Listener {
        /** INFER thread. face is null when none was found; blink is true on the frame where a blink has just ended. */
        void onFrame(Bitmap frame, Models.Face face, boolean blink, Models m) throws Exception;
        void onError(String why);
    }
    static final String TAG = "FaceUnlock";
    private static final HandlerThread T = new HandlerThread("face-engine");
    private static final HandlerThread T2 = new HandlerThread("face-models");
    /** WORK: camera and picture conversion. INFER: models and listener callbacks. */
    static final Handler WORK, INFER;
    static { T.start(); T2.start(); WORK = new Handler(T.getLooper()); INFER = new Handler(T2.getLooper()); }
    private static final java.util.concurrent.ExecutorService POOL = java.util.concurrent.Executors.newSingleThreadExecutor();
    private static volatile Models models;     // kept loaded so that unlocking is quick

    private final Context ctx; private final Listener out; private final Blink blink = new Blink();
    private CameraDevice cam; private ImageReader reader; private volatile boolean stopped;
    private int rotation, frames; private long begun, ready;
    private int[] argb; private volatile boolean busy; private Models.Face prev;
    private long msConvert, msModels; private int inferred, none, far, unclear; private float sizes;
    /** Optional: the camera also draws here directly, so the picture stays smooth while the models work. Set before start(). */
    Surface preview;

    Engine(Context c, Listener l) { ctx = c.getApplicationContext(); out = l; }

    void start() { begun = SystemClock.elapsedRealtime(); WORK.post(this::open); }
    void stop() {
        stopped = true;
        WORK.post(() -> {
            if (cam != null) cam.close(); if (reader != null) reader.close(); cam = null; reader = null;
            if (frames > 0) Log.i(TAG, "camera closed, " + frames + " frames, first after " + (ready - begun) + " ms, "
                    + inferred * 1000L / Math.max(1, SystemClock.elapsedRealtime() - ready) + " fps, convert "
                    + msConvert / frames + " ms, models " + msModels / Math.max(1, inferred) + " ms; no face " + none + ", too far " + far + ", unclear " + unclear
                    + ", mean size " + sizes / Math.max(1, inferred - none) + "; eyes closed " + blink.closes + ", rejected for movement " + blink.moves
                    + ", face jumped " + blink.lost + ", lowest " + blink.lowest);
        });
    }

    private void open() {
        if (stopped) return;
        try {
            CameraManager cm = ctx.getSystemService(CameraManager.class);
            String id = null; CameraCharacteristics cc = null;
            for (String i : cm.getCameraIdList()) {
                cc = cm.getCameraCharacteristics(i);
                if (cc.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT) { id = i; break; }
            }
            if (id == null) { out.onError("no front camera"); return; }
            rotation = cc.get(CameraCharacteristics.SENSOR_ORIENTATION);
            Range<Integer> best = null;
            for (Range<Integer> r : cc.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES))
                if (best == null || r.getUpper() > best.getUpper() || r.getUpper().equals(best.getUpper()) && r.getLower() < best.getLower()) best = r;
            Range<Integer> fps = best;
            reader = ImageReader.newInstance(640, 480, ImageFormat.YUV_420_888, 3);
            reader.setOnImageAvailableListener(this::image, WORK);
            cm.openCamera(id, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice c) {
                    if (stopped) { c.close(); return; }
                    cam = c;
                    try {
                        List<OutputConfiguration> outputs = new ArrayList<>(); outputs.add(new OutputConfiguration(reader.getSurface()));
                        if (preview != null) outputs.add(new OutputConfiguration(preview));
                        c.createCaptureSession(new SessionConfiguration(SessionConfiguration.SESSION_REGULAR,
                                outputs, WORK::post, new CameraCaptureSession.StateCallback() {
                            @Override public void onConfigured(CameraCaptureSession s) {
                                if (stopped) return;
                                try {
                                    CaptureRequest.Builder r = c.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                                    r.addTarget(reader.getSurface()); if (preview != null) r.addTarget(preview); r.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, fps);
                                    s.setRepeatingRequest(r.build(), null, WORK);
                                } catch (Exception e) { fail(e); }
                            }
                            @Override public void onConfigureFailed(CameraCaptureSession s) { out.onError("camera setup failed"); }
                        }));
                    } catch (Exception e) { fail(e); }
                }
                @Override public void onDisconnected(CameraDevice c) { c.close(); cam = null; if (!stopped) out.onError("camera taken away"); }
                @Override public void onError(CameraDevice c, int e) { c.close(); cam = null; if (!stopped) out.onError("camera error " + e); }
            }, WORK);
            if (models == null) models = new Models(ctx);
        } catch (Exception e) { fail(e); }
    }
    private void fail(Exception e) { Log.e(TAG, "engine", e); if (!stopped) out.onError(String.valueOf(e.getMessage())); }

    private void image(ImageReader r) {
        try (Image im = stopped ? null : r.acquireLatestImage()) {
            if (im == null || models == null) return;
            if (frames++ == 0) ready = SystemClock.elapsedRealtime();
            long t = im.getTimestamp() / 1000000;
            if (busy) return;
            long t0 = SystemClock.elapsedRealtime();
            Bitmap b = upright(im); msConvert += SystemClock.elapsedRealtime() - t0;
            busy = true; INFER.post(() -> infer(b, t));
        } catch (Exception e) { fail(e); }
    }

    private void infer(Bitmap b, long t) {
        busy = false;                       // the next picture may be converted while this one is examined
        if (stopped) return;
        try {
            long t0 = SystemClock.elapsedRealtime(); Models m = models;
            boolean done = false; float[] e = null; Models.Face p = prev, f;
            if (p == null) { f = m.detect(b); if (big(f, b)) e = m.eyes(b, f); }
            else {                          // the last position is good enough to crop the eyes, so do both at once
                java.util.concurrent.Future<Models.Face> d = POOL.submit(() -> m.detect(b));
                e = m.eyes(b, p); f = d.get();
            }
            prev = big(f, b) ? f : null;
            if (f == null) none++; else { sizes += f.size / b.getWidth(); if (prev == null) far++; else if (e == null) unclear++; }
            msModels += SystemClock.elapsedRealtime() - t0; inferred++;
            if (prev == null || e == null) blink.reset(); else done = blink.add(t, f.cx, f.cy, f.size, e);
            if (!stopped) out.onFrame(b, f, done, m);
        } catch (Exception e) { fail(e); }
    }

    private static boolean big(Models.Face f, Bitmap b) { return f != null && f.size >= b.getWidth() * 0.25f; }

    /** YUV to an upright bitmap. */
    private Bitmap upright(Image im) {
        int w = im.getWidth(), h = im.getHeight();
        Image.Plane[] p = im.getPlanes();
        byte[] y = bytes(p[0]), u = bytes(p[1]), v = bytes(p[2]);
        int ys = p[0].getRowStride(), cs = p[1].getRowStride(), cp = p[1].getPixelStride();
        boolean side = rotation % 180 != 0; int ow = side ? h : w, oh = side ? w : h;
        if (argb == null) argb = new int[w * h];
        for (int j = 0; j < h; j++) {
            int o, step;
            switch (rotation) {
                case 90 -> { o = h - 1 - j; step = ow; }
                case 180 -> { o = (h - 1 - j) * w + w - 1; step = -1; }
                case 270 -> { o = (w - 1) * ow + j; step = -ow; }
                default -> { o = j * w; step = 1; }
            }
            int yr = j * ys, cr = (j >> 1) * cs;
            for (int i = 0; i < w; i++, o += step) {
                int c = (y[yr + i] & 255) << 10, k = cr + (i >> 1) * cp, uu = (u[k] & 255) - 128, vv = (v[k] & 255) - 128;
                int R = c + 1436 * vv >> 10, G = c - 352 * uu - 731 * vv >> 10, B = c + 1815 * uu >> 10;
                argb[o] = 0xff000000 | (R < 0 ? 0 : R > 255 ? 255 : R) << 16 | (G < 0 ? 0 : G > 255 ? 255 : G) << 8 | (B < 0 ? 0 : B > 255 ? 255 : B);
            }
        }
        return Bitmap.createBitmap(argb, ow, oh, Bitmap.Config.ARGB_8888);
    }
    private static byte[] bytes(Image.Plane p) { ByteBuffer b = p.getBuffer(); byte[] a = new byte[b.remaining()]; b.get(a); return a; }
}
