package faceunlock;

import android.app.KeyguardManager;
import android.content.*;
import android.os.*;
import android.service.trust.TrustAgentService;
import android.util.Log;

/**
 * Renews, but never starts, trust. While the phone is unlocked we ask for "temporary and renewable" trust. Android takes
 * it away itself when the screen goes off or the lock screen shows, and lets us renew it only for a limited time after a PIN unlock.
 */
public final class Agent extends TrustAgentService {
    private static final int INITIATED_BY_USER = 1, DISMISS_KEYGUARD = 2, TEMPORARY_AND_RENEWABLE = 4;
    static final int MAX_FAILS = 5;
    static Agent live;                     // main thread only

    private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean armed; private int fails;
    private final BroadcastReceiver screen = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) maybeScan(); else ScanService.stop(Agent.this);
        }
    };

    @Override public void onCreate() {
        super.onCreate(); live = this;
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON); f.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(screen, f);
        setManagingTrust(true);
        ui.postDelayed(() -> { if (!locked()) arm(); }, 1000);
    }
    @Override public void onDestroy() { live = null; unregisterReceiver(screen); ScanService.stop(this); super.onDestroy(); }

    @Override public void onDeviceUnlocked() { ui.post(() -> { ScanService.stop(this); fails = 0; arm(); }); }
    @Override public void onDeviceLocked() { ui.post(this::maybeScan); }

    private boolean locked() {
        KeyguardManager k = getSystemService(KeyguardManager.class); return k.isDeviceLocked() || k.isKeyguardLocked();
    }

    /** Called when settings change, and after each unlock. */
    void arm() {
        boolean want = Store.on(this) && !Store.load(this).isEmpty();
        if (!want) { armed = false; revokeTrust(); return; }
        if (locked()) return;
        armed = true;
        grantTrust("Face Unlock", 0, TEMPORARY_AND_RENEWABLE, r -> {});
        Log.i(Engine.TAG, "armed");
    }

    private void maybeScan() {
        boolean on = getSystemService(PowerManager.class).isInteractive();
        boolean dl = getSystemService(KeyguardManager.class).isDeviceLocked();
        if (!on || !dl) return;
        if (!armed || fails >= MAX_FAILS) { Log.i(Engine.TAG, "not scanning: armed=" + armed + " fails=" + fails); return; }
        ScanService.start(this);
    }

    /** Main thread. */
    void result(boolean ok, boolean wrongFace) {
        if (!ok) { if (wrongFace) fails++; Log.i(Engine.TAG, "scan ended without a match, fails=" + fails); return; }
        if (!armed || !getSystemService(PowerManager.class).isInteractive()) return;
        Log.i(Engine.TAG, "face accepted, renewing trust");
        grantTrust("Face Unlock", 0, TEMPORARY_AND_RENEWABLE | DISMISS_KEYGUARD | INITIATED_BY_USER, r -> Log.i(Engine.TAG, "grant result " + r.getStatus()));
    }
}
