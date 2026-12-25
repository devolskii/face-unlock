package faceunlock;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.*;
import local.faceunlock.R;

/** A ring of ticks that fills with progress. It can hold a drawn face that blinks, or a check mark. */
public final class RingView extends View {
    private static final int TICKS = 60;
    static final android.view.animation.Interpolator EASE = new PathInterpolator(0.2f, 0, 0, 1);
    private final Paint tick = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final int accent, idle, error, soft, onSoft;
    private float progress, lid = 1, check, wrong;
    private boolean face;
    private ValueAnimator pa, ca;

    public RingView(Context c, AttributeSet a) {
        super(c, a);
        accent = c.getColor(R.color.accent); idle = c.getColor(R.color.idle); error = c.getColor(R.color.error);
        soft = c.getColor(R.color.soft); onSoft = c.getColor(R.color.on_soft);
        tick.setStrokeCap(Paint.Cap.ROUND);
    }
    void face(boolean on) { face = on; invalidate(); }

    void progress(float to, long ms) {
        if (pa != null) pa.cancel();
        pa = ValueAnimator.ofFloat(progress, to); pa.setDuration(ms); pa.setInterpolator(EASE);
        pa.addUpdateListener(v -> { progress = (float) v.getAnimatedValue(); invalidate(); }); pa.start();
    }
    void blink() {
        ValueAnimator a = ValueAnimator.ofFloat(1, 0.08f, 0.08f, 1); a.setDuration(420); a.setInterpolator(new AccelerateDecelerateInterpolator());
        a.addUpdateListener(v -> { lid = (float) v.getAnimatedValue(); invalidate(); }); a.start();
    }
    void check(boolean on) {
        if (ca != null) ca.cancel();
        ca = ValueAnimator.ofFloat(check, on ? 1 : 0); ca.setDuration(on ? 450 : 200); ca.setInterpolator(EASE);
        ca.addUpdateListener(v -> { check = (float) v.getAnimatedValue(); invalidate(); }); ca.start();
    }
    void reject() {
        ValueAnimator a = ValueAnimator.ofFloat(1, 1, 0); a.setDuration(1400);
        a.addUpdateListener(v -> { wrong = (float) v.getAnimatedValue(); invalidate(); }); a.start();
    }

    @Override protected void onDraw(Canvas c) {
        float d = getResources().getDisplayMetrics().density, cx = getWidth() / 2f, cy = getHeight() / 2f, r = Math.min(cx, cy);
        tick.setStrokeWidth(3 * d);
        for (int i = 0; i < TICKS; i++) {
            float on = Math.max(0, Math.min(1, progress * TICKS - i));
            float len = (7 + 7 * on) * d;
            tick.setColor(mix(mix(idle, accent, on), error, wrong));
            double a = 2 * Math.PI * i / TICKS - Math.PI / 2; float x = (float) Math.cos(a), y = (float) Math.sin(a), out = r - 3 * d;
            c.drawLine(cx + x * (out - len), cy + y * (out - len), cx + x * out, cy + y * out, tick);
        }
        if (face) {
            float q = r - 28 * d; fill.setStyle(Paint.Style.FILL); fill.setColor(soft); c.drawCircle(cx, cy, q, fill);
            fill.setColor(onSoft);
            float ex = q * 0.34f, ey = cy - q * 0.1f, ew = q * 0.105f, eh = Math.max(ew * 0.3f, q * 0.17f * lid);
            for (int s = -1; s <= 1; s += 2) c.drawRoundRect(cx + s * ex - ew, ey - eh, cx + s * ex + ew, ey + eh, ew, Math.min(ew, eh), fill);
            fill.setStyle(Paint.Style.STROKE); fill.setStrokeCap(Paint.Cap.ROUND); fill.setStrokeWidth(q * 0.09f);
            c.drawArc(cx - q * 0.36f, cy - q * 0.2f, cx + q * 0.36f, cy + q * 0.5f, 35, 110, false, fill);
        }
        if (check > 0) {
            float q = (r - 30 * d) * (0.9f + 0.1f * check); fill.setStyle(Paint.Style.FILL); fill.setColor(soft); fill.setAlpha((int) (255 * check)); c.drawCircle(cx, cy, q, fill);
            fill.setColor(onSoft); fill.setStyle(Paint.Style.STROKE); fill.setStrokeCap(Paint.Cap.ROUND); fill.setStrokeJoin(Paint.Join.ROUND); fill.setStrokeWidth(q * 0.1f);
            path.reset(); float s = q * 0.36f, k = Math.max(0, check * 1.4f - 0.4f), k1 = Math.min(1, k * 3), k2 = Math.max(0, (k - 1 / 3f) * 1.5f);
            path.moveTo(cx - s, cy + s * 0.05f); path.lineTo(cx - s + s * 0.7f * k1, cy + s * 0.05f + s * 0.65f * k1);
            if (k2 > 0) path.lineTo(cx - s * 0.3f + s * 1.35f * k2, cy + s * 0.7f - s * 1.35f * k2);
            if (k > 0) c.drawPath(path, fill);
        }
    }
    private static int mix(int a, int b, float t) {
        return Color.rgb((int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t), (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t), (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }
}
