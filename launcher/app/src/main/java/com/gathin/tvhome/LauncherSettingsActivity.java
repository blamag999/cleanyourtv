package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.List;

/** Clean, Apple TV-inspired settings owned by the CleanYourTV launcher. */
public final class LauncherSettingsActivity extends Activity {
    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LauncherLocale.wrap(base));
    }

    static final String EXTRA_REORDER = "com.gathin.tvhome.extra.REORDER_FROM_SETTINGS";
    private static final String KATNISS_PACKAGE = "com.google.android.katniss";
    private static final String[] CLOCK_FORMATS = {"system", "12", "24"};

    private SharedPreferences choices;
    private final TextView[] clockChoices = new TextView[CLOCK_FORMATS.length];
    private TextView wallpaperChoice;
    private TextView statsChoice;
    private TextView lunarChoice;
    private TextView voiceAssistantChoice;
    private String clockFormat;
    private boolean showStats;
    private boolean lunarDate;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_launcher_settings);
        choices = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        Config config = Config.load(this);

        TextView version = findViewById(R.id.settingsVersion);
        version.setText("v" + OtaUpdater.currentVersionName(this));

        View reorderChoice = findViewById(R.id.reorderChoice);
        reorderChoice.setVisibility(config.launcherSettingsButton ? View.VISIBLE : View.GONE);
        reorderChoice.setOnClickListener(v -> {
            setResult(RESULT_OK, new Intent().putExtra(EXTRA_REORDER, true));
            finish();
        });

        clockFormat = config.clockFormat;
        showStats = config.showStats;
        lunarDate = config.lunarDate;

        int[] clockIds = {R.id.clockSystem, R.id.clock12, R.id.clock24};
        for (int i = 0; i < clockIds.length; i++) {
            final String value = CLOCK_FORMATS[i];
            clockChoices[i] = findViewById(clockIds[i]);
            clockChoices[i].setOnClickListener(v -> {
                if (value.equals(clockFormat)) return;
                clockFormat = value;
                choices.edit().putString(Config.CLOCK_FORMAT_KEY, value).apply();
                changed();
                refresh();
            });
        }

        if (getResources().getBoolean(R.bool.rtl_menu_bar)) {
            findViewById(android.R.id.content).setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        }
        if (getResources().getBoolean(R.bool.rtl_app_grid)) {
            LinearLayout row = findViewById(R.id.clockRow);
            row.removeAllViews();
            for (int i = clockChoices.length - 1; i >= 0; i--) row.addView(clockChoices[i]);
        }

        wallpaperChoice = findViewById(R.id.wallpaperChoice);
        wallpaperChoice.setOnClickListener(v -> showWallpaperPicker());

        statsChoice = findViewById(R.id.statsChoice);
        statsChoice.setOnClickListener(v -> {
            showStats = !showStats;
            choices.edit().putBoolean(Config.SHOW_STATS_KEY, showStats).apply();
            changed();
            refresh();
        });

        lunarChoice = findViewById(R.id.lunarChoice);
        lunarChoice.setOnClickListener(v -> {
            lunarDate = !lunarDate;
            choices.edit().putBoolean(Config.LUNAR_DATE_KEY, lunarDate).apply();
            changed();
            refresh();
        });

        findViewById(R.id.defaultHomeChoice).setOnClickListener(v ->
                open(new Intent(this, HomeSettingsActivity.class)));

        voiceAssistantChoice = findViewById(R.id.voiceAssistantChoice);
        Intent katnissInfo = SystemSettings.appInfo(this, KATNISS_PACKAGE);
        if (katnissInfo != null && isPackageInstalled(KATNISS_PACKAGE)) {
            voiceAssistantChoice.setVisibility(View.VISIBLE);
            voiceAssistantChoice.setOnClickListener(v -> open(katnissInfo));
        }

        TextView otaUpdateChoice = findViewById(R.id.otaUpdateChoice);
        if (OtaUpdater.isEnabled(this)) {
            String ver = OtaUpdater.currentVersionName(this);
            String avail = OtaUpdater.cachedAvailableTag(this);
            otaUpdateChoice.setText(avail != null
                    ? getString(R.string.ota_menu_row_available, avail, ver)
                    : getString(R.string.ota_menu_row, ver));
            otaUpdateChoice.setOnClickListener(v -> OtaUpdater.checkInteractive(this));
        } else {
            otaUpdateChoice.setVisibility(View.GONE);
        }

        refresh();
        if (config.launcherSettingsButton) reorderChoice.requestFocus();
        else wallpaperChoice.requestFocus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshVoiceAssistant();
    }

    private void showWallpaperPicker() {
        List<File> scenes = BundledScenes.list(this);
        if (scenes.isEmpty()) return;
        String[] names = BundledScenes.displayNames(this, scenes);
        String current = choices.getString(Config.WALLPAPER_CHOICE_KEY, scenes.get(0).getName());
        int checked = 0;
        for (int i = 0; i < scenes.size(); i++) {
            if (scenes.get(i).getName().equals(current)) {
                checked = i;
                break;
            }
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.wallpaper_label)
                .setSingleChoiceItems(names, checked, (dialog, which) -> {
                    dialog.dismiss();
                    choices.edit().putString(Config.WALLPAPER_CHOICE_KEY, scenes.get(which).getName()).apply();
                    changed();
                    refresh();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void refresh() {
        for (int i = 0; i < clockChoices.length; i++) {
            clockChoices[i].setSelected(CLOCK_FORMATS[i].equals(clockFormat));
        }
        wallpaperChoice.setText(getString(R.string.wallpaper_label) + "  ·  " + currentWallpaperLabel());
        statsChoice.setText(getString(R.string.show_stats_label) + "  ·  "
                + getString(showStats ? R.string.state_on : R.string.state_off));
        lunarChoice.setText(getString(R.string.lunar_date_label) + "  ·  "
                + getString(lunarDate ? R.string.state_on : R.string.state_off));
        refreshVoiceAssistant();
    }

    private void refreshVoiceAssistant() {
        if (voiceAssistantChoice == null || voiceAssistantChoice.getVisibility() != View.VISIBLE) return;
        boolean enabled = isPackageEnabled(KATNISS_PACKAGE);
        voiceAssistantChoice.setText(getString(R.string.voice_assistant_label) + "  ·  "
                + getString(enabled ? R.string.state_on : R.string.state_off));
    }

    private boolean isPackageInstalled(String pkg) {
        try {
            getPackageManager().getApplicationInfo(pkg, 0);
            return true;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private boolean isPackageEnabled(String pkg) {
        try {
            return getPackageManager().getApplicationInfo(pkg, 0).enabled;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    private String currentWallpaperLabel() {
        List<File> scenes = BundledScenes.list(this);
        if (scenes.isEmpty()) return "";
        String[] names = BundledScenes.displayNames(this, scenes);
        String current = choices.getString(Config.WALLPAPER_CHOICE_KEY, scenes.get(0).getName());
        for (int i = 0; i < scenes.size(); i++) {
            if (scenes.get(i).getName().equals(current)) return names[i];
        }
        return names[0];
    }

    private void changed() {
        setResult(RESULT_OK);
    }

    private void open(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, R.string.cant_open, Toast.LENGTH_SHORT).show();
        }
    }
}
