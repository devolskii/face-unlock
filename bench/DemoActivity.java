package faceunlock;

import android.os.*;
import java.util.*;

/** Not in the real app: shows each camera screen state without a camera. --es state pose|ok|bad|done|blocked */
public final class DemoActivity extends CameraActivity {
    @Override protected void onResume() {
        super.onResume();
        String s = String.valueOf(getIntent().getStringExtra("state"));
        new Handler(Looper.getMainLooper()).postDelayed(() -> { switch (s) {
            case "pose" -> { say("Turn slightly left", "Keep your face inside the circle"); ring(5 / 12f); }
            case "ok" -> result(true); case "bad" -> result(false);
            case "done" -> { ring(1); learned(); } case "blocked" -> blocked();
            case "face" -> { try { List<float[]> l = new ArrayList<>(); for (int i = 0; i < 12; i++) l.add(new float[512]); Store.save(this, l); } catch (Exception e) {} finish(); }
        } }, 600);
    }
}
