// Detection, recognition and anti-spoof logic adapted from AxionAOSP AxFaceUnlock
// (Copyright (C) 2025 AxionOS, Apache-2.0). Changes: Java port, letterboxed detector input,
// eye alignment, eyelid measurement with MediaPipe's face_landmark model (Apache-2.0).
package faceunlock;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.*;
import org.tensorflow.lite.Interpreter;
import java.io.FileInputStream;
import java.nio.*;
import java.nio.channels.FileChannel;
import java.util.*;

final class Models implements AutoCloseable {
    static final class Face { float cx, cy, size, score, angle; }

    private final Interpreter det, rec, mesh;
    private int points, flag;

    Models(Context c) throws Exception {
        det = load(c, "blaze_face_short_range.tflite", 1);
        rec = load(c, "facenet_512.tflite", 4);
        mesh = load(c, "face_landmark.tflite", 2);
        for (int i = 0; i < mesh.getOutputTensorCount(); i++) if (mesh.getOutputTensor(i).numElements() == 1404) points = i; else flag = i;
    }

    private static Interpreter load(Context c, String name, int threads) throws Exception {
        try (AssetFileDescriptor f = c.getAssets().openFd(name); FileInputStream in = new FileInputStream(f.getFileDescriptor())) {
            ByteBuffer b = in.getChannel().map(FileChannel.MapMode.READ_ONLY, f.getStartOffset(), f.getLength());
            return new Interpreter(b, new Interpreter.Options().setNumThreads(threads));
        }
    }

    /** Largest face in the picture, or null. */
    Face detect(Bitmap src) {
        final int n = 128;
        int side = Math.max(src.getWidth(), src.getHeight());
        float ox = (side - src.getWidth()) / 2f, oy = (side - src.getHeight()) / 2f, k = side / (float) n;
        Bitmap in = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        Matrix m = new Matrix(); m.setTranslate(ox, oy); m.postScale(1 / k, 1 / k);
        Canvas cv = new Canvas(in); cv.drawColor(Color.BLACK);
        cv.drawBitmap(src, m, new Paint(Paint.FILTER_BITMAP_FLAG));
        float[][][] reg = new float[1][896][16], cls = new float[1][896][1];
        Map<Integer, Object> out = new HashMap<>(); out.put(0, reg); out.put(1, cls);
        det.runForMultipleInputsOutputs(new Object[]{pixels(in, 127.5f, 127.5f)}, out);
        Face best = null;
        for (int i = 0; i < 896; i++) {
            float s = (float) (1 / (1 + Math.exp(-cls[0][i][0])));
            if (s < 0.6f) continue;
            // 16x16 grid with 2 anchors per cell, then 8x8 with 6
            int g = i < 512 ? 16 : 8, cell = i < 512 ? i / 2 : (i - 512) / 6;
            float ax = (cell % g + 0.5f) / g * n, ay = (cell / g + 0.5f) / g * n;
            float[] r = reg[0][i];
            float size = Math.max(r[2], r[3]) * k;
            if (best != null && size * s <= best.size * best.score) continue;
            best = new Face();
            best.score = s; best.size = size;
            best.cx = (r[0] + ax) * k - ox; best.cy = (r[1] + ay) * k - oy;
            best.angle = (float) Math.toDegrees(Math.atan2(r[7] - r[5], r[6] - r[4]));
        }
        return best;
    }

    static Bitmap crop(Bitmap src, Face f, float margin, int n, boolean align) {
        Bitmap o = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        Matrix m = new Matrix();
        m.setTranslate(-f.cx, -f.cy);
        if (align) m.postRotate(-f.angle);
        float s = n / (f.size * margin);
        m.postScale(s, s); m.postTranslate(n / 2f, n / 2f);
        new Canvas(o).drawBitmap(src, m, new Paint(Paint.FILTER_BITMAP_FLAG));
        return o;
    }

    float[] embed(Bitmap src, Face f) {
        float[][] out = new float[1][512];
        rec.run(pixels(crop(src, f, 1.3f, 160, true), 127.5f, 127.5f), out);
        double l = 0; for (float v : out[0]) l += v * v;
        l = Math.sqrt(l);
        for (int i = 0; i < 512; i++) out[0][i] /= l;
        return out[0];
    }

    private static final int[][] EYES = {{33, 133, 159, 145, 158, 153, 160, 144}, {263, 362, 386, 374, 385, 380, 387, 373}};

    /** {eye opening / eye width, eye opening / face height, then three head-angle measures}, or null when the face is unclear. */
    float[] eyes(Bitmap src, Face f) {
        ByteBuffer pts = ByteBuffer.allocateDirect(1404 * 4).order(ByteOrder.nativeOrder());
        ByteBuffer ok = ByteBuffer.allocateDirect(mesh.getOutputTensor(flag).numBytes()).order(ByteOrder.nativeOrder());
        Map<Integer, Object> out = new HashMap<>(); out.put(points, pts); out.put(flag, ok);
        mesh.runForMultipleInputsOutputs(new Object[]{pixels(crop(src, f, 1.5f, 192, true), 0, 255)}, out);
        if (ok.getFloat(0) < 0.5f) return null;
        float gap = 0, width = 0;
        for (int[] e : EYES) {
            width += dist(pts, e[0], e[1]);
            gap += (dist(pts, e[2], e[3]) + dist(pts, e[4], e[5]) + dist(pts, e[6], e[7])) / 3;
        }
        float h = dist(pts, 10, 152), w = dist(pts, 234, 454), left = dist(pts, 234, 1), right = dist(pts, 454, 1);
        return new float[]{gap / width, gap / 2 / h, h / w, dist(pts, 168, 1) / h * 2, 1 + (left - right) / w};
    }
    private static float dist(ByteBuffer b, int i, int j) {   // in the image plane
        return (float) Math.hypot(b.getFloat(i * 12) - b.getFloat(j * 12), b.getFloat(i * 12 + 4) - b.getFloat(j * 12 + 4));
    }

    static float dot(float[] a, float[] b) { float s = 0; for (int i = 0; i < a.length; i++) s += a[i] * b[i]; return s; }

    private static ByteBuffer pixels(Bitmap b, float mean, float std) {
        int n = b.getWidth() * b.getHeight();
        int[] px = new int[n]; b.getPixels(px, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
        ByteBuffer o = ByteBuffer.allocateDirect(n * 12).order(ByteOrder.nativeOrder());
        for (int p : px) for (int sh = 16; sh >= 0; sh -= 8) o.putFloat(((p >> sh & 255) - mean) / std);
        o.rewind(); return o;
    }

    @Override public void close() { det.close(); rec.close(); mesh.close(); }
}
