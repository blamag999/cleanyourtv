package com.gathin.tvhome;

import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.UserManager;
import android.view.KeyEvent;

import java.text.Collator;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Editable shortcuts for the supported Mi Box and onn. remotes. */
final class RemoteButtonSettings {
    private static final String SETTINGS = "remote_button_settings";
    private static final String UNASSIGNED = "ignore";
    static final String VOICE = "voice";
    static final String SYSTEM = "system";

    private enum Button {
        YOUTUBE(R.string.remote_button_youtube, KeyEvent.KEYCODE_BUTTON_3, 425, "com.google.android.youtube.tv"),
        PRIME(R.string.remote_button_prime, KeyEvent.KEYCODE_BUTTON_7, 207, "com.apple.atve.androidtv.appletv"),
        APPS(R.string.remote_button_apps, KeyEvent.KEYCODE_ALL_APPS, 216, "library"),
        XIAOMI(R.string.remote_button_xiaomi, KeyEvent.KEYCODE_BUTTON_5, 150, "com.oxootv.spagreen"),
        MIC(R.string.remote_button_mic, KeyEvent.KEYCODE_ASSIST, 582, "search"),
        ONN_YOUTUBE(R.string.remote_button_youtube, KeyEvent.KEYCODE_BUTTON_3, -1, "com.google.android.youtube.tv"),
        ONN_PROFILE(R.string.remote_button_profile, KeyEvent.keyCodeFromString("KEYCODE_PROFILE_SWITCH"), -1, "library"),
        ONN_TV(R.string.remote_button_tv_guide, KeyEvent.KEYCODE_GUIDE, -1, SYSTEM),
        ONN_DISNEY(R.string.remote_button_disney, KeyEvent.KEYCODE_BUTTON_9, -1, SYSTEM),
        ONN_PARAMOUNT(R.string.remote_button_paramount, KeyEvent.KEYCODE_BUTTON_10, -1, SYSTEM),
        ONN_SETTINGS(R.string.settings, KeyEvent.KEYCODE_NOTIFICATION, -1, "settings");

        final int title;
        final int code;
        final int scan;
        final String defaultTarget;

        Button(int title, int code, int scan, String defaultTarget) {
            this.title = title;
            this.code = code;
            this.scan = scan;
            this.defaultTarget = defaultTarget;
        }

        String target(SharedPreferences preferences) {
            return preferences.getString(name(), defaultTarget);
        }
    }

    private static final Button[] MI_BOX_BUTTONS = {Button.YOUTUBE, Button.PRIME, Button.APPS, Button.XIAOMI, Button.MIC};
    private static final Button[] ONN_BUTTONS = {Button.ONN_PROFILE, Button.ONN_TV, Button.ONN_DISNEY,
            Button.ONN_PARAMOUNT, Button.ONN_YOUTUBE, Button.ONN_SETTINGS};
    private static final int MACRO_1 = KeyEvent.keyCodeFromString("KEYCODE_MACRO_1");
    private static final Button[] BUTTONS = deviceButtons();

    private RemoteButtonSettings() {}

    static boolean supported() {
        return BUTTONS.length != 0;
    }

    private static Button[] deviceButtons() {
        if ("YOC".equalsIgnoreCase(Build.DEVICE) && "onn_4k_gtv".equalsIgnoreCase(Build.PRODUCT)) {
            return ONN_BUTTONS;
        }
        if ("twilight".equalsIgnoreCase(Build.DEVICE)
                && "MiTV-AFMU0".equalsIgnoreCase(Build.MODEL.replace('_', '-'))) {
            return MI_BOX_BUTTONS;
        }
        return new Button[0];
    }

    static String target(Context context, KeyEvent event) {
        if (!supported()) return null;
        Button match = null;
        for (Button button : BUTTONS) {
            if (button.scan >= 0 && event.getScanCode() == button.scan) {
                match = button;
                break;
            }
            if ((button.code != KeyEvent.KEYCODE_UNKNOWN && event.getKeyCode() == button.code)
                    || (button == Button.ONN_TV && MACRO_1 != KeyEvent.KEYCODE_UNKNOWN && event.getKeyCode() == MACRO_1)
                    || (button == Button.MIC && event.getKeyCode() == KeyEvent.KEYCODE_VOICE_ASSIST)) match = button;
        }
        if (match == null || !context.getSystemService(UserManager.class).isUserUnlocked()) return null;
        return match.target(context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE));
    }

    static void show(Context context) {
        SharedPreferences preferences = context.getSharedPreferences(SETTINGS, Context.MODE_PRIVATE);
        Button[] buttons = BUTTONS;
        Map<String, CharSequence> destinations = destinations(context);
        List<TvDialog.Row> rows = new ArrayList<>(buttons.length);
        for (Button button : buttons) {
            String target = button.target(preferences);
            CharSequence targetLabel = VOICE.equals(target)
                    ? context.getText(R.string.remote_button_voice)
                    : destinations.containsKey(target) ? destinations.get(target) : target;
            rows.add(new TvDialog.Row(context.getString(button.title), targetLabel + "  ›"));
        }
        TvDialog.showList(context,
                context.getText(R.string.remote_button_settings),
                null,
                rows,
                0,
                (dialog, index) -> {
                    dialog.dismiss();
                    choose(context, preferences, buttons[index], destinations);
                },
                context.getText(android.R.string.cancel),
                null);
    }

    private static void choose(Context context, SharedPreferences preferences, Button button,
                               Map<String, CharSequence> destinations) {
        if (button == Button.MIC) {
            Map<String, CharSequence> micTargets = new LinkedHashMap<>();
            micTargets.put(VOICE, context.getText(R.string.remote_button_voice));
            micTargets.putAll(destinations);
            destinations = micTargets;
        }
        List<String> targets = new ArrayList<>(destinations.keySet());
        String current = button.target(preferences);
        int selectedIndex = Math.max(0, targets.indexOf(current));
        List<TvDialog.Row> rows = new ArrayList<>(targets.size());
        for (int i = 0; i < targets.size(); i++) {
            String key = targets.get(i);
            rows.add(new TvDialog.Row(destinations.get(key), key.equals(current) ? "✓" : null));
        }
        TvDialog.showList(context,
                context.getText(button.title),
                null,
                rows,
                selectedIndex,
                (dialog, index) -> {
                    preferences.edit().putString(button.name(), targets.get(index)).apply();
                    dialog.dismiss();
                    show(context);
                },
                context.getText(android.R.string.cancel),
                () -> show(context));
    }

    private static Map<String, CharSequence> destinations(Context context) {
        Map<String, CharSequence> targets = new LinkedHashMap<>();
        targets.put(SYSTEM, context.getText(R.string.remote_button_system));
        targets.put(UNASSIGNED, context.getText(R.string.remote_button_unassigned));
        targets.put("search", context.getText(R.string.remote_button_search));
        targets.put("library", context.getText(R.string.app_library));
        targets.put("wifi", context.getText(R.string.wifi));
        targets.put("settings", context.getText(R.string.settings));
        targets.put("screensaver", context.getText(R.string.remote_screensaver));
        PackageManager packages = context.getPackageManager();
        Map<String, CharSequence> apps = new LinkedHashMap<>();
        for (String category : new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER}) {
            for (ResolveInfo activity : packages.queryIntentActivities(new Intent(Intent.ACTION_MAIN)
                    .addCategory(category), 0)) {
                String name = activity.activityInfo.packageName;
                if (!name.equals(context.getPackageName())) apps.putIfAbsent(name, activity.loadLabel(packages));
            }
        }
        List<Map.Entry<String, CharSequence>> ordered = new ArrayList<>(apps.entrySet());
        Collator collator = Collator.getInstance(context.getResources().getConfiguration().getLocales().get(0));
        ordered.sort((a, b) -> collator.compare(a.getValue().toString(), b.getValue().toString()));
        for (Map.Entry<String, CharSequence> app : ordered) targets.put(app.getKey(), app.getValue());
        return targets;
    }
}
