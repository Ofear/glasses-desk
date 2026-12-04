package org.smallview.ray;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.view.SurfaceControl;
import java.util.UUID;

/** Exchanges session-specific display surfaces with the paired Android shell. */
public final class BlackoutProvider extends ContentProvider {
    static final Uri URI = Uri.parse("content://org.smallview.ray.blackout");
    private static UUID current;
    private static SurfaceControl buffer;
    private static SurfaceControl.Transaction pending;

    static synchronized SurfaceControl.Transaction take(java.util.UUID session) {
        if (!session.equals(current) || pending == null) throw new IllegalStateException("Shade ended");
        SurfaceControl.Transaction flags = pending;
        pending = null;
        return flags;
    }

    static synchronized UUID begin(SurfaceControl layer) {
        current = UUID.randomUUID();
        buffer = layer;
        return current;
    }

    static synchronized void end(UUID session) {
        if (session != null && session.equals(current)) {
            current = null;
            buffer = null;
            if (pending != null) { pending.close(); pending = null; }
        }
    }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        if (Binder.getCallingUid() != 2000) throw new SecurityException();
        if (method.startsWith("content.")) return ContentPane.exchange(method,arg,extras);
        synchronized (BlackoutProvider.class) {
            if (current == null || !current.toString().equals(arg)) return null;
            if ("flags".equals(method) && extras != null && buffer == null && pending == null) {
                pending = extras.getParcelable("flags", SurfaceControl.Transaction.class);
                return pending == null ? null : new Bundle();
            }
            if (!"buffer".equals(method) || buffer == null) return null;
            Bundle result = new Bundle();
            result.putParcelable("layer", buffer);
            buffer = null;
            return result;
        }
    }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri u, String s, String[] a) { throw new UnsupportedOperationException(); }
}
