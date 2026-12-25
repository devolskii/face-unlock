package faceunlock;

import java.util.Arrays;

/** Finds an open - closed - open eye movement on one continuously tracked face. No Android dependencies. */
final class Blink {
    static final float CLOSED = 0.72f, OPEN = 0.84f, TURN = 0.085f, SHIFT = 0.30f;
    static final long GAP_MS = 350, MAX_CLOSED_MS = 1500, MIN_CLOSED_MS = 30;
    private static final int N = 12;

    private final float[][] hist = new float[2][N];
    private int count; private long last, closedAt; private float cx, cy, size;
    private float[] before; private float bx, by, bs;     // head angle and place on the last open frame

    int moves, lost, closes; float lowest = 9;      // for the log

    void reset() { count = 0; closedAt = 0; before = null; }

    /** Feed one frame. r = Models.eyes(). Returns true on the frame where the eyes have opened again. */
    boolean add(long t, float x, float y, float s, float[] r) {
        if (count > 0 && (t - last > GAP_MS || Math.hypot(x - cx, y - cy) > 0.35 * size || s > size * 1.35f || s < size / 1.35f)) { lost++; reset(); }
        last = t; cx = x; cy = y; size = s;
        if (count < 5) { push(r); return false; }
        float a = r[0] / level(0), b = r[1] / level(1); lowest = Math.min(lowest, Math.max(a, b));
        // Both must drop: tilting a flat photo changes one far more than the other.
        // A real blink happens on a head that holds still. A photo has to be tilted to look like one.
        if ((a < CLOSED && b < CLOSED || closedAt != 0) && moved(r, x, y, s)) { moves++; reset(); return false; }
        if (a < CLOSED && b < CLOSED) { if (closedAt == 0) { closedAt = t; closes++; } if (t - closedAt > MAX_CLOSED_MS) reset(); return false; }
        if (closedAt != 0) {
            if (t - closedAt > MAX_CLOSED_MS) { reset(); return false; }
            if (a > OPEN && b > OPEN) { boolean ok = t - closedAt >= MIN_CLOSED_MS; closedAt = 0; push(r); keep(r, x, y, s); return ok; }
            return false;
        }
        push(r);
        if (a > OPEN && b > OPEN) keep(r, x, y, s);
        return false;
    }

    private void keep(float[] r, float x, float y, float s) { before = r; bx = x; by = y; bs = s; }
    private boolean moved(float[] r, float x, float y, float s) {
        if (before == null || Math.hypot(x - bx, y - by) > SHIFT * bs || Math.abs(s / bs - 1) > SHIFT) return true;
        for (int i = 2; i < r.length; i++) if (Math.abs(r[i] - before[i]) > TURN) return true;
        return false;
    }

    private void push(float[] r) { hist[0][count % N] = r[0]; hist[1][count % N] = r[1]; count++; }
    private float level(int k) { int n = Math.min(count, N); float[] c = Arrays.copyOf(hist[k], n); Arrays.sort(c); return c[n / 2]; }
}
