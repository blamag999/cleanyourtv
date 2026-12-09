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

    static String[] displayNames(Context context, List<File> scenes) {
        java.util.Locale locale = context.getResources().getConfiguration().getLocales().get(0);
        boolean vi = "vi".equals(locale.getLanguage());
        String[] vietnamese = {"Núi lúc chạng vạng", "Bờ biển vàng", "Hồ dưới trăng", "Cực quang",
                "Đồi cát", "Trên tầng mây", "Hồ gương", "Đồi chè", "Ánh hồng trên núi", "Phố lên đèn",
                "Khinh khí cầu lúc bình minh", "Mùa mưa", "Bờ biển và hải đăng", "Thung lũng mùa thu"};
        String[] names = new String[scenes.size()];
        for (int i = 0; i < scenes.size(); i++) {
            String name = scenes.get(i).getName();
            if (vi && i < vietnamese.length) {
                names[i] = vietnamese[i];
            } else if (name.length() > 7) {
                names[i] = name.substring(3, name.length() - 4).replace('-', ' ');
            } else {
                names[i] = name;
            }
        }
        return names;
    }

    private BundledScenes() {}
}
