package com.gathin.tvhome;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.List;

/** Makes the bundled theme available to the launcher's file-based wallpaper player. */
final class BundledScenes {
    private static final String SOURCE = "preview-scenes";

    static synchronized List<File> list(Context context) {
        File directory = new File(context.getFilesDir(), SOURCE);
        if (!directory.isDirectory() && !directory.mkdirs()) return Collections.emptyList();
        try {
            for (String asset : context.getAssets().list(SOURCE)) {
                File photo = new File(directory, asset);
                if (photo.isFile() && photo.length() > 0) continue;
                File staging = new File(directory, asset + ".tmp");
                try (InputStream in = context.getAssets().open(SOURCE + "/" + asset);
                     FileOutputStream out = new FileOutputStream(staging)) {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                }
                if (!staging.renameTo(photo)) staging.delete();
            }
        } catch (IOException ignored) {
            // The existing completed files still work if storage is full.
        }
        return WallpaperRotation.images(directory);
    }

    private BundledScenes() {}
}
