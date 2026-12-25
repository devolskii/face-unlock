package faceunlock;

import android.app.Activity;
import android.graphics.*;
import android.os.*;
import android.util.Log;
import java.io.*;
import java.util.*;

/** Not in the real app. Moves, turns, tilts and blurs still photos and counts blinks that are not there. */
public final class BenchActivity extends Activity {
    @Override protected void onCreate(Bundle b) { super.onCreate(b); Engine.WORK.post(this::run); }
    void run() {
        try (Models m = new Models(this); PrintWriter w = new PrintWriter(new File(getExternalFilesDir(null), "out.csv"))) {
            File[] fs = getExternalFilesDir("bench").listFiles(); Arrays.sort(fs); int skip = getIntent().getIntExtra("skip", 0); float amp; int no = skip; Random r = new Random(1 + skip);
            fs = Arrays.copyOfRange(fs, Math.min(skip, fs.length), fs.length);
            long end = SystemClock.elapsedRealtime() + 50000;
            for (File file : fs) {
                if (SystemClock.elapsedRealtime() > end) break;
                BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true; BitmapFactory.decodeFile(file.getPath(), o);
                o.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(1, Math.max(o.outWidth, o.outHeight) / 640))); o.inJustDecodeBounds = false;
                Bitmap src = BitmapFactory.decodeFile(file.getPath(), o); if (src == null) continue;
                Models.Face f0 = m.detect(src); if (f0 == null) continue;
                amp = new float[]{1, .5f, .25f, .12f}[no++ % 4]; Blink bl = new Blink(); int n = 0, seen = 0; long ms = 0; float lo = 9, hi = 0;
                double p1 = r.nextDouble() * 6, p2 = r.nextDouble() * 6, p3 = r.nextDouble() * 6;
                for (int k = 0; k < 60; k++) {
                    double t = k / 25.0;
                    Camera c = new Camera(); c.setLocation(0, 0, -12);
                    c.rotateX((float) (45 * amp * Math.sin(t * 7 + p1))); c.rotateY((float) (30 * amp * Math.sin(t * 5 + p2)));
                    Matrix x = new Matrix(); c.getMatrix(x); x.preTranslate(-f0.cx, -f0.cy);
                    float s = 200 / f0.size; Matrix z = new Matrix(); z.setScale(s, s); z.postRotate((float) (12 * Math.sin(t * 4 + p3)));
                    x.postConcat(z); x.postTranslate(240 + r.nextInt(9), 320 + r.nextInt(9));
                    Bitmap fr = Bitmap.createBitmap(480, 640, Bitmap.Config.ARGB_8888); new Canvas(fr).drawBitmap(src, x, new Paint(3));
                    if (k % 9 == 4) { Bitmap q = Bitmap.createScaledBitmap(fr, 90, 120, true); fr = Bitmap.createScaledBitmap(q, 480, 640, true); }
                    long t0 = SystemClock.elapsedRealtimeNanos();
                    Models.Face f = m.detect(fr); float[] e = f == null ? null : m.eyes(fr, f);
                    ms += SystemClock.elapsedRealtimeNanos() - t0;
                    if (e == null) { bl.reset(); continue; }
                    w.println("F," + file.getName() + "," + amp + "," + k * 40 + "," + f.cx + "," + f.cy + "," + f.size + "," + Arrays.toString(e).replaceAll("[\\[\\] ]", ""));
                    seen++; lo = Math.min(lo, e[0]); hi = Math.max(hi, e[0]);
                    if (bl.add(k * 40L, f.cx, f.cy, f.size, e)) n++;
                }
                w.println(file.getName() + "," + seen + "," + n + "," + lo + "," + hi + "," + ms / 40 / 1000000); w.flush();
            }
            w.println("DONE");
        } catch (Exception e) { Log.e(Engine.TAG, "bench", e); }
        runOnUiThread(this::finish);
    }
}
