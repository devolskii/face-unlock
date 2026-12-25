package faceunlock;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;
import local.faceunlock.R;

/** Learn a face, or try the learned one. Not exported: learning is only reached after the PIN check. */
public class CameraActivity extends Activity implements Engine.Listener, TextureView.SurfaceTextureListener {
    private static final int SAMPLES = 12, PER_POSE = 3;
    private static final String[] POSES = {"Look straight ahead", "Turn slightly left", "Turn slightly right", "Tilt your head up a little"};
    private TextureView preview; private RingView ring; private TextView head, sub; private Button action;
    private Engine engine; private Surface surface; private boolean resumed, asked;
    private String shown = "";
    private final Handler ui = new Handler(Looper.getMainLooper());
    // models thread
    private boolean learning; private List<float[]> known = List.of(); private final List<float[]> fresh = new ArrayList<>(); private long next, holdUntil;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); setContentView(R.layout.camera); MainActivity.edges(findViewById(R.id.root));
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        learning = getIntent().getBooleanExtra("learn", false);
        preview = findViewById(R.id.preview); ring = findViewById(R.id.ring); head = findViewById(R.id.head); sub = findViewById(R.id.sub); action = findViewById(R.id.action);
        ((TextView) findViewById(R.id.title)).setText(learning ? "Set up your face" : "Try Face Unlock");
        View circle = findViewById(R.id.circle); circle.setClipToOutline(true);
        circle.setOutlineProvider(new ViewOutlineProvider() { @Override public void getOutline(View v, Outline o) { o.setOval(0, 0, v.getWidth(), v.getHeight()); } });
        findViewById(R.id.back).setOnClickListener(v -> finish()); action.setOnClickListener(v -> finish());
        if (!learning) action.setText(R.string.done);
        preview.setSurfaceTextureListener(this);
        say(learning ? POSES[0] : "Hold the phone at eye level", learning ? "Keep your face inside the circle" : "Then blink once");
    }
    @Override protected void onResume() {
        super.onResume(); resumed = true;
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) { begin(); return; }
        if (!asked) { asked = true; requestPermissions(new String[]{Manifest.permission.CAMERA}, 1); return; }
        blocked();
    }
    void blocked() {
        say("Allow camera access", "Face Unlock needs the camera to see your face");
        action.setText("Open settings");
        action.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null))));
    }
    @Override protected void onPause() {
        resumed = false; end(); preview.setAlpha(0);
        if (learning) { Engine.INFER.post(fresh::clear); ring.progress(0, 0); }
        super.onPause();
    }
    private void end() { if (engine != null) engine.stop(); engine = null; }

    private void begin() {
        if (!resumed || engine != null || !preview.isAvailable() || checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) return;
        action.setText(learning ? R.string.cancel : R.string.done); action.setOnClickListener(v -> finish());
        if (!learning) known = Store.load(this);
        SurfaceTexture t = preview.getSurfaceTexture(); t.setDefaultBufferSize(640, 480);
        if (surface == null) surface = new Surface(t);
        engine = new Engine(this, this); engine.preview = surface; engine.start();
    }
    @Override public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h) { begin(); }
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) {}
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s) { end(); surface = null; return true; }
    @Override public void onSurfaceTextureUpdated(SurfaceTexture s) { if (preview.getAlpha() == 0 && engine != null) preview.animate().alpha(1).setDuration(250); }

    @Override public void onFrame(Bitmap b, Models.Face f, boolean blink, Models m) throws Exception {
        long now = SystemClock.elapsedRealtime();
        boolean near = f != null && f.size >= b.getWidth() * 0.25f;
        if (learning) {
            int n = fresh.size();
            if (n >= SAMPLES) return;
            if (!near) { show(f == null ? "Move your face into the circle" : "Move closer", ""); return; }
            show(POSES[n / PER_POSE], "Keep your face inside the circle");
            if (n == 0 && next == 0) next = now + 900;
            if (now < next) return;
            fresh.add(m.embed(b, f)); n++;
            next = SystemClock.elapsedRealtime() + (n % PER_POSE == 0 ? 1300 : 350);      // time to turn between poses
            float p = n / (float) SAMPLES; boolean last = n == SAMPLES;
            if (last) Store.save(this, new ArrayList<>(fresh));
            ui.post(() -> { ring.progress(p, 500); if (last) learned(); });
            return;
        }
        if (now < holdUntil) return;
        if (!near) { show(f == null ? "Move your face into the circle" : "Move closer", ""); return; }
        if (!blink) { show("Blink once", "Hold your head still"); return; }
        boolean ok = Store.similarity(m.embed(b, f), known) >= Store.MATCH;
        holdUntil = SystemClock.elapsedRealtime() + 2200;
        ui.post(() -> result(ok));
    }
    void result(boolean ok) {
        if (!ok) { ring.reject(); ring.performHapticFeedback(HapticFeedbackConstants.REJECT); say("Not recognized", "Try better light, or set up your face again"); return; }
        ring.progress(1, 500); ring.performHapticFeedback(HapticFeedbackConstants.CONFIRM); say("It's you", "This would unlock your phone");
        ui.postDelayed(() -> ring.progress(0, 500), 1900);
    }
    void learned() {
        end(); ring.check(true); ring.performHapticFeedback(HapticFeedbackConstants.CONFIRM);
        if (Agent.live != null) Agent.live.arm();
        say("Face added", "To unlock, look at your phone and blink");
        action.setBackgroundResource(R.drawable.filled); action.setTextColor(getColor(R.color.on_accent)); action.setText(R.string.done);
    }
    @Override public void onError(String why) { ui.post(() -> { if (resumed) say("The camera isn't available", "Close other apps that use the camera, then try again"); }); }

    private void show(String a, String b) { ui.post(() -> { if (engine != null) say(a, b); }); }
    void say(String a, String b) {
        if (shown.equals(a + b)) return;
        shown = a + b;
        for (TextView t : new TextView[]{head, sub}) {
            String s = t == head ? a : b; if (s.contentEquals(t.getText())) continue;
            t.animate().cancel(); t.setText(s); t.setAlpha(0); t.animate().alpha(1).setDuration(180);
        }
    }
    void ring(float p) { ring.progress(p, 500); }
}
