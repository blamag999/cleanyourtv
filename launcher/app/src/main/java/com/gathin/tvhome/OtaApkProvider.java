package com.gathin.tvhome;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Minimal, dependency-free provider that exposes only the single downloaded OTA APK in private cache
 * to the Android package installer via temporary URI permission grant.
 */
public final class OtaApkProvider extends ContentProvider {

    static final String MIME_APK = "application/vnd.android.package-archive";
    private static final String PATH_APK = "update.apk";

    static File apkFile(Context context) {
        return new File(new File(context.getCacheDir(), "ota"), PATH_APK);
    }

    static Uri uriFor(Context context) {
        return new Uri.Builder()
                .scheme("content")
                .authority(context.getPackageName() + ".ota")
                .appendPath(PATH_APK)
                .build();
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Nullable
    @Override
    public String getType(@NonNull Uri uri) {
        return isUpdateUri(uri) ? MIME_APK : null;
    }

    @Nullable
    @Override
    public Cursor query(@NonNull Uri uri, @Nullable String[] projection, @Nullable String selection,
                        @Nullable String[] selectionArgs, @Nullable String sortOrder) {
        if (!isUpdateUri(uri) || getContext() == null) return null;
        File file = apkFile(getContext());
        String[] cols = projection != null && projection.length > 0
                ? projection
                : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor cursor = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = PATH_APK;
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = file.isFile() ? file.length() : 0L;
        }
        cursor.addRow(row);
        return cursor;
    }

    @Nullable
    @Override
    public ParcelFileDescriptor openFile(@NonNull Uri uri, @NonNull String mode) throws FileNotFoundException {
        if (!isUpdateUri(uri) || !"r".equals(mode) || getContext() == null) {
            throw new FileNotFoundException("Unsupported OTA URI");
        }
        File file = apkFile(getContext());
        if (!file.isFile()) throw new FileNotFoundException("OTA APK not found");
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
    }

    private boolean isUpdateUri(Uri uri) {
        return uri != null && ("/" + PATH_APK).equals(uri.getPath());
    }

    @Nullable @Override public Uri insert(@NonNull Uri uri, @Nullable ContentValues values) { return null; }
    @Override public int delete(@NonNull Uri uri, @Nullable String selection, @Nullable String[] selectionArgs) { return 0; }
    @Override public int update(@NonNull Uri uri, @Nullable ContentValues values, @Nullable String selection, @Nullable String[] selectionArgs) { return 0; }
}
