package faceunlock;

import android.app.*;
import android.content.Intent;
import android.graphics.Insets;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import local.faceunlock.R;

/** The settings page: turn face unlock on or off, try it, set it up again or delete the face. */
public final class MainActivity extends Activity {
    private static final int PIN = 7;
    private RingView ring; private Switch use; private View bar, rows, setup;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b); setContentView(R.layout.home); edges(findViewById(R.id.root));
        ring = findViewById(R.id.ring); ring.face(true); use = findViewById(R.id.use); bar = findViewById(R.id.bar); rows = findViewById(R.id.rows); setup = findViewById(R.id.setup);
        use.setChecked(Store.on(this));
        use.setOnCheckedChangeListener((v, on) -> { bar.setActivated(on); Store.on(this, on); rearm(); });
        setup.setOnClickListener(v -> learn()); findViewById(R.id.redo).setOnClickListener(v -> learn());
        findViewById(R.id.try_it).setOnClickListener(v -> startActivity(new Intent(this, CameraActivity.class)));
        findViewById(R.id.delete).setOnClickListener(v -> new AlertDialog.Builder(this).setTitle(R.string.delete_ask).setMessage(R.string.delete_body)
                .setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.delete, (d, w) -> { Store.clear(this); rearm(); refresh(); }).show());
        if (b == null) ring.postDelayed(ring::blink, 900);     // shows what to do
    }
    @Override protected void onResume() { super.onResume(); refresh(); }

    private void refresh() {
        boolean has = !Store.load(this).isEmpty();
        setup.setVisibility(has ? View.GONE : View.VISIBLE); bar.setVisibility(has ? View.VISIBLE : View.GONE); rows.setVisibility(has ? View.VISIBLE : View.GONE);
        bar.setActivated(use.isChecked()); ring.progress(has ? 1 : 0, 900);
        View warn = findViewById(R.id.warn);
        if (!has || Agent.live != null) warn.setVisibility(View.GONE);
        else warn.postDelayed(() -> warn.setVisibility(Agent.live == null && !Store.load(this).isEmpty() ? View.VISIBLE : View.GONE), 3000);   // it may still be starting
    }
    private void rearm() { if (Agent.live != null) Agent.live.arm(); }

    /** Changing the learned face needs the PIN, so nobody can add theirs to an unlocked phone. */
    @SuppressWarnings("deprecation") private void learn() {
        Intent i = getSystemService(KeyguardManager.class).createConfirmDeviceCredentialIntent(getString(R.string.app), getString(R.string.pin_reason));
        if (i == null) Toast.makeText(this, R.string.need_pin, Toast.LENGTH_LONG).show(); else startActivityForResult(i, PIN);
    }
    @Override protected void onActivityResult(int q, int r, Intent d) {
        if (q == PIN && r == RESULT_OK) startActivity(new Intent(this, CameraActivity.class).putExtra("learn", true));
    }

    static void edges(View root) {
        root.setOnApplyWindowInsetsListener((v, i) -> {
            Insets s = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            v.setPadding(s.left, s.top, s.right, s.bottom); return WindowInsets.CONSUMED; });
    }
}
