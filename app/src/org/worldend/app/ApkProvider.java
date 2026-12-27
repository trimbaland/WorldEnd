package org.worldend.app;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/** Hands this app's own install file to the share sheet. It can serve nothing else, and only to the app that was picked. */
public final class ApkProvider extends ContentProvider {
    static final Uri FILE = Uri.parse("content://org.worldend.app.apk/WorldEnd.apk");

    private File apk() { return new File(getContext().getApplicationInfo().sourceDir); }

    @Override public boolean onCreate() { return true; }
    @Override public String getType(Uri u) { return "application/vnd.android.package-archive"; }

    @Override public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        if (!FILE.equals(u) || !"r".equals(mode)) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(apk(), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override public Cursor query(Uri u, String[] cols, String s, String[] a, String o) {
        if (cols == null) cols = new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        Object[] v = new Object[cols.length];
        for (int i = 0; i < cols.length; i++)
            v[i] = OpenableColumns.DISPLAY_NAME.equals(cols[i]) ? "WorldEnd.apk" : OpenableColumns.SIZE.equals(cols[i]) ? (Object) apk().length() : null;
        MatrixCursor c = new MatrixCursor(cols, 1);
        c.addRow(v);
        return c;
    }

    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
}
