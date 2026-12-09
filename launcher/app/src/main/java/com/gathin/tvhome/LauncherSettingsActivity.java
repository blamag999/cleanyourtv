package com.gathin.tvhome;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Clean, Apple TV (tvOS)-inspired 2-column settings owned by the CleanYourTV launcher. */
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
    private View wallpaperChoice;
    private TextView wallpaperValue;
    private TextView statsValue;
    private TextView lunarValue;
    private View voiceAssistantChoice;
    private TextView voiceAssistantValue;
    private String clockFormat;
    private boolean showStats;
    private boolean lunarDate;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_launcher_settings);
        choices = getSharedPreferences(Config.SETTINGS_NAME, MODE_PRIVATE);
        Config config = Config.load(this);

        String ver = OtaUpdater.currentVersionName(this);
        ((TextView) findViewById(R.id.settingsVersion)).setText("v" + ver);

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
        wallpaperValue = findViewById(R.id.wallpaperValue);
        wallpaperChoice.setOnClickListener(v -> showWallpaperPicker());

        statsValue = findViewById(R.id.statsValue);
        findViewById(R.id.statsChoice).setOnClickListener(v -> {
            showStats = !showStats;
            choices.edit().putBoolean(Config.SHOW_STATS_KEY, showStats).apply();
            changed();
            refresh();
        });

        lunarValue = findViewById(R.id.lunarValue);
        findViewById(R.id.lunarChoice).setOnClickListener(v -> {
            lunarDate = !lunarDate;
            choices.edit().putBoolean(Config.LUNAR_DATE_KEY, lunarDate).apply();
            changed();
            refresh();
        });

        findViewById(R.id.defaultHomeChoice).setOnClickListener(v ->
                open(new Intent(this, HomeSettingsActivity.class)));

        voiceAssistantChoice = findViewById(R.id.voiceAssistantChoice);
        voiceAssistantValue = findViewById(R.id.voiceAssistantValue);
        Intent katnissInfo = SystemSettings.appInfo(this, KATNISS_PACKAGE);
        if (katnissInfo != null && isPackageInstalled(KATNISS_PACKAGE)) {
            voiceAssistantChoice.setVisibility(View.VISIBLE);
            voiceAssistantChoice.setOnClickListener(v -> open(katnissInfo));
        }

        View otaUpdateChoice = findViewById(R.id.otaUpdateChoice);
        TextView otaUpdateValue = findViewById(R.id.otaUpdateValue);
        if (OtaUpdater.isEnabled(this)) {
            otaUpdateValue.setText("v" + ver + "  ›");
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
        List<TvDialog.Row> rows = new ArrayList<>(scenes.size());
        for (int i = 0; i < scenes.size(); i++) {
            boolean selected = scenes.get(i).getName().equals(current);
            if (selected) checked = i;
            rows.add(new TvDialog.Row(names[i], selected ? "✓" : null));
        }
        TvDialog.showList(this,
                getText(R.string.wallpaper_label),
                null,
                rows,
                checked,
                (dialog, which) -> {
                    dialog.dismiss();
                    choices.edit().putString(Config.WALLPAPER_CHOICE_KEY, scenes.get(which).getName()).apply();
                    changed();
                    refresh();
                },
                getText(android.R.string.cancel),
                null);
    }

    private void refresh() {
        for (int i = 0; i < clockChoices.length; i++) {
            clockChoices[i].setSelected(CLOCK_FORMATS[i].equals(clockFormat));
        }
        wallpaperValue.setText(currentWallpaperLabel() + "  ›");
        statsValue.setText(getString(showStats ? R.string.state_on : R.string.state_off));
        lunarValue.setText(getString(lunarDate ? R.string.state_on : R.string.state_off));
        refreshVoiceAssistant();
    }

    private void refreshVoiceAssistant() {
        if (voiceAssistantChoice == null || voiceAssistantChoice.getVisibility() != View.VISIBLE) return;
        boolean enabled = isPackageEnabled(KATNISS_PACKAGE);
        voiceAssistantValue.setText(getString(enabled ? R.string.state_on : R.string.state_off) + "  ›");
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
