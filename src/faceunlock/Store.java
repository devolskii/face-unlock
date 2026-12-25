package faceunlock;

import android.content.Context;
import java.io.*;
import java.util.*;

/** Learned face vectors, in the app's private folder. No pictures are stored. */
final class Store {
    static final float MATCH = 0.60f;
    private static File file(Context c) { return new File(c.getFilesDir(), "face.bin"); }

    static List<float[]> load(Context c) {
        List<float[]> l = new ArrayList<>();
        try (DataInputStream i = new DataInputStream(new BufferedInputStream(new FileInputStream(file(c))))) {
            int n = i.readInt(); if (n < 3 || n > 100) return List.of();
            for (int k = 0; k < n; k++) { float[] v = new float[512]; for (int j = 0; j < 512; j++) v[j] = i.readFloat(); l.add(v); }
            return l;
        } catch (IOException e) { return List.of(); }
    }
    static void save(Context c, List<float[]> l) throws IOException {
        File t = new File(c.getFilesDir(), "face.tmp");
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(t)))) {
            o.writeInt(l.size()); for (float[] v : l) for (float x : v) o.writeFloat(x);
        }
        if (!t.renameTo(file(c))) throw new IOException("rename failed");
    }
    static void clear(Context c) { file(c).delete(); }
    static boolean on(Context c) { return c.getSharedPreferences("s", 0).getBoolean("on", true); }
    static void on(Context c, boolean b) { c.getSharedPreferences("s", 0).edit().putBoolean("on", b).apply(); }

    /** Mean of the three closest learned samples. */
    static float similarity(float[] e, List<float[]> faces) {
        float[] s = new float[faces.size()];
        for (int i = 0; i < s.length; i++) s[i] = Models.dot(e, faces.get(i));
        Arrays.sort(s);
        return (s[s.length - 1] + s[s.length - 2] + s[s.length - 3]) / 3;
    }
}
