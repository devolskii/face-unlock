package android.service.trust;
public class TrustAgentService extends android.app.Service {
    public void onDeviceLocked() {}
    public void onDeviceUnlocked() {}
    public final void grantTrust(CharSequence m, long ms, int flags, java.util.function.Consumer<GrantTrustResult> c) {}
    public final void revokeTrust() {}
    public final void setManagingTrust(boolean b) {}
    public final android.os.IBinder onBind(android.content.Intent i) { return null; }
}
