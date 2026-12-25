package faceunlock;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.os.*;
import android.util.Log;
import java.util.List;

/** One short look with the front camera after the screen turns on. */
public final class ScanService extends Service implements Engine.Listener {
    static final long LIMIT_MS = 10000;
    private static ScanService live;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Engine engine; private List<float[]> known; private volatile boolean over; private volatile boolean wrong;

    static void start(Context c) {
        try { c.startForegroundService(new Intent(c, ScanService.class)); }
        catch (RuntimeException e) { Log.e(Engine.TAG, "cannot start scan", e); }
    }
    static void stop(Context c) { if (live != null) live.finish(false, false); }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int f, int id) {
        try {
            getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("scan", "Looking for your face", NotificationManager.IMPORTANCE_MIN));
            startForeground(1, new Notification.Builder(this, "scan").setSmallIcon(local.faceunlock.R.drawable.ic_face)
                    .setContentTitle("Looking for your face").build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA);
        } catch (RuntimeException e) { Log.e(Engine.TAG, "cannot go foreground", e); stopSelf(); return START_NOT_STICKY; }
        if (engine == null) {
            live = this; known = Store.load(this);
            if (known.isEmpty()) { finish(false, false); return START_NOT_STICKY; }
            engine = new Engine(this, this); engine.start();
            ui.postDelayed(() -> finish(false, true), LIMIT_MS);
        }
        return START_NOT_STICKY;
    }

    @Override public void onFrame(Bitmap b, Models.Face face, boolean blink, Models m) {
        if (over || face == null || !blink) return;
        // Recognise the very frame on which the blink ended, so the blinking face and the known face are the same one.
        float s = Store.similarity(m.embed(b, face), known);
        Log.i(Engine.TAG, "blink, match=" + s);
        if (s >= Store.MATCH) ui.post(() -> finish(true, true)); else wrong = true;
    }
    @Override public void onError(String why) { Log.w(Engine.TAG, "scan: " + why); ui.post(() -> finish(false, false)); }

    private void finish(boolean ok, boolean report) {
        if (over) return;
        over = true; if (live == this) live = null;
        ui.removeCallbacksAndMessages(null);
        if (engine != null) engine.stop();
        if ((report || wrong) && Agent.live != null) Agent.live.result(ok, wrong);
        stopForeground(STOP_FOREGROUND_REMOVE); stopSelf();
    }
    @Override public void onDestroy() { finish(false, false); super.onDestroy(); }
}
