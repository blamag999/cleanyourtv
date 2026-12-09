package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Self-update over GitHub Releases for custom builds.
 * Checks {@code https://api.github.com/repos/<repo>/releases/latest}, selects an APK asset matching
 * this build's package variant, downloads over HTTPS from trusted GitHub hosts, verifies optional
 * SHA-256 + package name + signing certificate + non-downgrade versionCode, then hands the APK to
 * Android's system package installer for user confirmation.
 */
final class OtaUpdater {

    private static final String PREFS = "ota_updater";
    private static final String KEY_LAST_CHECK_MS = "last_check_ms";
    private static final String KEY_AVAILABLE_TAG = "available_tag";
    private static final long SILENT_CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L;
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_MS = 20_000;
    private static final int MAX_REDIRECTS = 5;
    private static final long MAX_APK_BYTES = 32L * 1024L * 1024L;
    private static final Pattern VERSION_NUMBERS = Pattern.compile("\\d+(?:\\.\\d+)+");
    private static final Pattern SHA256_HEX = Pattern.compile("\\b([0-9a-fA-F]{64})\\b");

    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "ota-updater");
        t.setDaemon(true);
        return t;
    });
    private static Handler mainHandler;

    private static Handler mainHandler() {
        if (mainHandler == null) mainHandler = new Handler(Looper.getMainLooper());
        return mainHandler;
    }

    static final class Release {
        final String tagName;
        final String title;
        final String notes;
        final String assetName;
        final String downloadUrl;
        final long assetSize;
        final String sha256Url;
        final String sha256Inline;

        Release(String tagName, String title, String notes, String assetName, String downloadUrl,
                long assetSize, String sha256Url, String sha256Inline) {
            this.tagName = tagName;
            this.title = title;
            this.notes = notes;
            this.assetName = assetName;
            this.downloadUrl = downloadUrl;
            this.assetSize = assetSize;
            this.sha256Url = sha256Url;
            this.sha256Inline = sha256Inline;
        }
    }

    private OtaUpdater() { }

    static String repo(Context context) {
        return context.getString(R.string.ota_github_repo).trim();
    }

    static boolean isEnabled(Context context) {
        String r = repo(context);
        return !r.isEmpty() && r.indexOf('/') > 0 && r.indexOf('/') < r.length() - 1;
    }

    static String currentVersionName(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return info.versionName != null ? info.versionName : "0.0";
        } catch (PackageManager.NameNotFoundException e) {
            return "0.0";
        }
    }

    @SuppressWarnings("deprecation")
    static long currentVersionCode(Context context) {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.P ? info.getLongVersionCode() : info.versionCode;
        } catch (PackageManager.NameNotFoundException e) {
            return 0L;
        }
    }

    /** Cached newer release tag from the last check, or null if up to date / unchecked. */
    static String cachedAvailableTag(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String tag = prefs.getString(KEY_AVAILABLE_TAG, "");
        if (tag.isEmpty()) return null;
        if (compareVersions(tag, currentVersionName(context)) <= 0) {
            prefs.edit().remove(KEY_AVAILABLE_TAG).apply();
            return null;
        }
        return tag;
    }

    /** Removes any leftover downloaded APK from private cache. */
    static void cleanupCachedApk(Context context) {
        File apk = OtaApkProvider.apkFile(context);
        if (apk.isFile()) apk.delete();
        File part = new File(apk.getParentFile(), apk.getName() + ".part");
        if (part.isFile()) part.delete();
    }

    /** Passive background check at most once every 24 hours; never interrupts or shows popups. */
    static void checkSilentlyIfDue(Context context) {
        if (!isEnabled(context)) return;
        final Context app = context.getApplicationContext();
        SharedPreferences prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        if (now - prefs.getLong(KEY_LAST_CHECK_MS, 0L) < SILENT_CHECK_INTERVAL_MS) return;
        prefs.edit().putLong(KEY_LAST_CHECK_MS, now).apply();
        final String repoName = repo(app);
        final String pkg = app.getPackageName();
        final String localVersion = currentVersionName(app);
        IO.execute(() -> {
            try {
                Release release = fetchLatestRelease(repoName, pkg);
                if (release != null && compareVersions(release.tagName, localVersion) > 0) {
                    prefs.edit().putString(KEY_AVAILABLE_TAG, release.tagName).apply();
                } else {
                    prefs.edit().remove(KEY_AVAILABLE_TAG).apply();
                }
            } catch (Exception ignored) {
                // Silent check: ignore offline or rate-limit errors.
            }
        });
    }

    /** Interactive OTA check triggered by the user from the launcher menu or settings. */
    static void checkInteractive(Activity activity) {
        if (!isEnabled(activity)) {
            Toast.makeText(activity, R.string.ota_not_configured, Toast.LENGTH_SHORT).show();
            return;
        }
        final String repoName = repo(activity);
        final String pkg = activity.getPackageName();
        final String localVersion = currentVersionName(activity);
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        AlertDialog checking = new AlertDialog.Builder(activity)
                .setTitle(R.string.ota_title)
                .setMessage(activity.getString(R.string.ota_checking, repoName))
                .setNegativeButton(android.R.string.cancel, (d, w) -> cancelled.set(true))
                .setOnCancelListener(d -> cancelled.set(true))
                .show();

        IO.execute(() -> {
            try {
                Release release = fetchLatestRelease(repoName, pkg);
                mainHandler().post(() -> {
                    if (cancelled.get() || activity.isFinishing() || activity.isDestroyed()) return;
                    checking.dismiss();
                    SharedPreferences prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                    prefs.edit().putLong(KEY_LAST_CHECK_MS, System.currentTimeMillis()).apply();
                    if (release == null) {
                        prefs.edit().remove(KEY_AVAILABLE_TAG).apply();
                        showInfo(activity, activity.getString(R.string.ota_no_apk, localVersion));
                        return;
                    }
                    if (compareVersions(release.tagName, localVersion) <= 0) {
                        prefs.edit().remove(KEY_AVAILABLE_TAG).apply();
                        showInfo(activity, activity.getString(R.string.ota_up_to_date, localVersion));
                        return;
                    }
                    prefs.edit().putString(KEY_AVAILABLE_TAG, release.tagName).apply();
                    showUpdateAvailableDialog(activity, release, localVersion);
                });
            } catch (Exception e) {
                final String detail = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                mainHandler().post(() -> {
                    if (cancelled.get() || activity.isFinishing() || activity.isDestroyed()) return;
                    checking.dismiss();
                    showInfo(activity, activity.getString(R.string.ota_check_failed, detail));
                });
            }
        });
    }

    private static void showUpdateAvailableDialog(Activity activity, Release release, String localVersion) {
        StringBuilder msg = new StringBuilder();
        msg.append(activity.getString(R.string.ota_available_header, localVersion, release.tagName));
        if (release.assetSize > 0) {
            msg.append("\n").append(activity.getString(R.string.ota_file_info,
                    release.assetName, formatSize(release.assetSize)));
        }
        if (!release.notes.isEmpty()) {
            String notes = release.notes.length() > 600
                    ? release.notes.substring(0, 600).trim() + "…"
                    : release.notes;
            msg.append("\n\n").append(notes);
        }
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(R.string.ota_available_title)
                .setMessage(msg.toString())
                .setPositiveButton(R.string.ota_install_now, (d, w) -> startDownloadAndInstall(activity, release))
                .setNegativeButton(R.string.ota_later, null)
                .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).requestFocus();
    }

    private static void startDownloadAndInstall(Activity activity, Release release) {
        if (!activity.getPackageManager().canRequestPackageInstalls()) {
            new AlertDialog.Builder(activity)
                    .setTitle(R.string.ota_permission_title)
                    .setMessage(R.string.ota_permission_message)
                    .setPositiveButton(R.string.settings, (d, w) -> openInstallPermissionSettings(activity))
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            return;
        }

        final AtomicBoolean cancelled = new AtomicBoolean(false);
        AlertDialog progress = new AlertDialog.Builder(activity)
                .setTitle(R.string.ota_downloading_title)
                .setMessage(activity.getString(R.string.ota_downloading_progress, 0, formatSize(release.assetSize)))
                .setNegativeButton(android.R.string.cancel, (d, w) -> cancelled.set(true))
                .setCancelable(false)
                .show();

        IO.execute(() -> {
            File target = OtaApkProvider.apkFile(activity);
            File dir = target.getParentFile();
            if (dir != null && !dir.isDirectory()) dir.mkdirs();
            File part = new File(dir, target.getName() + ".part");
            try {
                if (part.isFile()) part.delete();
                downloadFile(release.downloadUrl, part, release.assetSize, cancelled, (done, total) -> {
                    int pct = total > 0 ? (int) Math.min(100L, (done * 100L) / total) : 0;
                    String sizeLabel = total > 0
                            ? formatSize(done) + " / " + formatSize(total)
                            : formatSize(done);
                    mainHandler().post(() -> {
                        if (!cancelled.get() && progress.isShowing()) {
                            progress.setMessage(activity.getString(R.string.ota_downloading_progress, pct, sizeLabel));
                        }
                    });
                });
                if (cancelled.get()) {
                    part.delete();
                    return;
                }
                String expectedSha = release.sha256Inline;
                if (expectedSha == null && release.sha256Url != null) {
                    String shaText = fetchText(release.sha256Url);
                    expectedSha = extractSha256(shaText, release.assetName);
                }
                if (expectedSha != null) {
                    String actualSha = sha256OfFile(part);
                    if (!expectedSha.equalsIgnoreCase(actualSha)) {
                        part.delete();
                        throw new IOException(activity.getString(R.string.ota_sha_mismatch));
                    }
                }
                if (target.isFile()) target.delete();
                if (!part.renameTo(target)) {
                    part.delete();
                    throw new IOException("Could not stage downloaded APK");
                }
                String verifyError = verifyDownloadedApk(activity, target);
                if (verifyError != null) {
                    target.delete();
                    throw new IOException(verifyError);
                }
                mainHandler().post(() -> {
                    if (cancelled.get() || activity.isFinishing() || activity.isDestroyed()) return;
                    progress.dismiss();
                    launchInstaller(activity);
                });
            } catch (Exception e) {
                part.delete();
                final String detail = e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
                mainHandler().post(() -> {
                    if (cancelled.get() || activity.isFinishing() || activity.isDestroyed()) return;
                    progress.dismiss();
                    showInfo(activity, activity.getString(R.string.ota_download_failed, detail));
                });
            }
        });
    }

    private static void openInstallPermissionSettings(Activity activity) {
        Intent intent = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + activity.getPackageName()));
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            activity.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(activity, R.string.not_available, Toast.LENGTH_SHORT).show();
        }
    }

    private static void launchInstaller(Activity activity) {
        Uri uri = OtaApkProvider.uriFor(activity);
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, OtaApkProvider.MIME_APK);
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            activity.startActivity(intent);
        } catch (ActivityNotFoundException e) {
            showInfo(activity, activity.getString(R.string.ota_installer_unavailable));
        }
    }

    private static void showInfo(Activity activity, String message) {
        new AlertDialog.Builder(activity)
                .setTitle(R.string.ota_title)
                .setMessage(message)
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    // ---- verification ----------------------------------------------------------------------------

    @SuppressWarnings("deprecation")
    private static String verifyDownloadedApk(Context context, File apkFile) {
        PackageManager pm = context.getPackageManager();
        int flags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? PackageManager.GET_SIGNING_CERTIFICATES
                : PackageManager.GET_SIGNATURES;
        PackageInfo archive = pm.getPackageArchiveInfo(apkFile.getPath(), flags);
        if (archive == null || archive.packageName == null) {
            return context.getString(R.string.ota_invalid_apk);
        }
        if (!context.getPackageName().equals(archive.packageName)) {
            return context.getString(R.string.ota_package_mismatch, archive.packageName, context.getPackageName());
        }
        long archiveCode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                ? archive.getLongVersionCode()
                : archive.versionCode;
        long currentCode = currentVersionCode(context);
        if (archiveCode < currentCode) {
            return context.getString(R.string.ota_downgrade_blocked, archiveCode, currentCode);
        }
        if (!signaturesMatch(pm, context.getPackageName(), archive, flags)) {
            return context.getString(R.string.ota_signature_mismatch);
        }
        return null;
    }

    @SuppressWarnings("deprecation")
    private static boolean signaturesMatch(PackageManager pm, String pkg, PackageInfo archive, int flags) {
        try {
            PackageInfo installed = pm.getPackageInfo(pkg, flags);
            byte[][] installedCerts = extractCertBytes(installed);
            byte[][] archiveCerts = extractCertBytes(archive);
            if (installedCerts.length == 0 || archiveCerts.length == 0) return false;
            for (byte[] a : archiveCerts) {
                for (byte[] i : installedCerts) {
                    if (Arrays.equals(a, i)) return true;
                }
            }
            return false;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    @SuppressWarnings("deprecation")
    private static byte[][] extractCertBytes(PackageInfo info) {
        Signature[] sigs = null;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            SigningInfo si = info.signingInfo;
            if (si != null) {
                sigs = si.hasMultipleSigners() ? si.getApkContentsSigners() : si.getSigningCertificateHistory();
            }
        }
        if (sigs == null) sigs = info.signatures;
        if (sigs == null || sigs.length == 0) return new byte[0][];
        byte[][] out = new byte[sigs.length][];
        for (int i = 0; i < sigs.length; i++) out[i] = sigs[i].toByteArray();
        return out;
    }

    // ---- network ---------------------------------------------------------------------------------

    private static Release fetchLatestRelease(String repo, String packageName) throws IOException, JSONException {
        String apiUrl = "https://api.github.com/repos/" + repo + "/releases/latest";
        String body = fetchText(apiUrl);
        return parseRelease(body, packageName);
    }

    private static String fetchText(String url) throws IOException {
        HttpURLConnection conn = openTrustedGet(url);
        try {
            int code = conn.getResponseCode();
            if (code == 404) throw new IOException("No GitHub Release found (HTTP 404)");
            if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
            try (InputStream in = new BufferedInputStream(conn.getInputStream())) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                int total = 0;
                while ((n = in.read(buf)) >= 0) {
                    total += n;
                    if (total > 512 * 1024) throw new IOException("Response too large");
                    out.write(buf, 0, n);
                }
                return out.toString(StandardCharsets.UTF_8.name());
            }
        } finally {
            conn.disconnect();
        }
    }

    private interface ProgressCallback {
        void onProgress(long downloadedBytes, long totalBytes);
    }

    private static void downloadFile(String url, File destination, long expectedSize,
                                     AtomicBoolean cancelled, ProgressCallback callback) throws IOException {
        HttpURLConnection conn = openTrustedGet(url);
        try {
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) throw new IOException("HTTP " + code);
            long contentLength = conn.getContentLengthLong();
            long total = contentLength > 0 ? contentLength : expectedSize;
            if (total > MAX_APK_BYTES) throw new IOException("APK exceeds 32 MB safety limit");
            try (InputStream in = new BufferedInputStream(conn.getInputStream());
                 FileOutputStream out = new FileOutputStream(destination)) {
                byte[] buf = new byte[16384];
                long done = 0L;
                long lastReport = 0L;
                int n;
                while ((n = in.read(buf)) >= 0) {
                    if (cancelled.get()) return;
                    done += n;
                    if (done > MAX_APK_BYTES) throw new IOException("APK exceeds 32 MB safety limit");
                    out.write(buf, 0, n);
                    long now = System.currentTimeMillis();
                    if (now - lastReport >= 150L || (total > 0 && done >= total)) {
                        lastReport = now;
                        callback.onProgress(done, total);
                    }
                }
                out.flush();
            }
        } finally {
            conn.disconnect();
        }
    }

    private static HttpURLConnection openTrustedGet(String rawUrl) throws IOException {
        String current = rawUrl;
        for (int hop = 0; hop <= MAX_REDIRECTS; hop++) {
            if (!isTrustedUrl(current)) throw new IOException("Untrusted download host");
            HttpURLConnection conn = (HttpURLConnection) new URL(current).openConnection();
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("User-Agent", "CleanYourTV-Launcher-OTA");
            int code = conn.getResponseCode();
            if (code == HttpURLConnection.HTTP_MOVED_PERM || code == HttpURLConnection.HTTP_MOVED_TEMP
                    || code == HttpURLConnection.HTTP_SEE_OTHER || code == 307 || code == 308) {
                String loc = conn.getHeaderField("Location");
                conn.disconnect();
                if (loc == null || loc.isEmpty()) throw new IOException("Redirect without Location");
                current = URI.create(current).resolve(loc).toString();
                continue;
            }
            return conn;
        }
        throw new IOException("Too many redirects");
    }

    // ---- pure helpers (unit tested) --------------------------------------------------------------

    static boolean isTrustedUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isEmpty()) return false;
        try {
            URI uri = URI.create(rawUrl);
            if (!"https".equalsIgnoreCase(uri.getScheme())) return false;
            String host = uri.getHost();
            if (host == null) return false;
            String lower = host.toLowerCase(Locale.US);
            return "api.github.com".equals(lower)
                    || "github.com".equals(lower)
                    || lower.endsWith(".githubusercontent.com");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    static Release parseRelease(String jsonText, String packageName) throws JSONException {
        JSONObject root = new JSONObject(jsonText);
        if (root.optBoolean("draft", false)) return null;
        String tag = root.optString("tag_name", "").trim();
        if (tag.isEmpty()) return null;
        String title = root.optString("name", tag).trim();
        String notes = root.optString("body", "").trim();
        JSONArray assets = root.optJSONArray("assets");
        if (assets == null || assets.length() == 0) return null;

        boolean wantPreview = packageName != null && packageName.endsWith(".preview");
        JSONObject exact = null, variant = null, fallback = null;
        List<JSONObject> shaAssets = new ArrayList<>();

        for (int i = 0; i < assets.length(); i++) {
            JSONObject a = assets.optJSONObject(i);
            if (a == null) continue;
            String name = a.optString("name", "");
            String url = a.optString("browser_download_url", "");
            if (!isTrustedUrl(url)) continue;
            String lower = name.toLowerCase(Locale.US);
            if (lower.endsWith(".sha256") || lower.endsWith(".sha256.txt")) {
                shaAssets.add(a);
                continue;
            }
            if (!lower.endsWith(".apk")) continue;
            if (packageName != null && lower.contains(packageName.toLowerCase(Locale.US))) {
                exact = a;
            } else if (wantPreview && lower.contains("preview")) {
                if (variant == null) variant = a;
            } else if (!wantPreview && !lower.contains("preview")) {
                if (variant == null) variant = a;
            }
            if (fallback == null) fallback = a;
        }
        JSONObject chosen = exact != null ? exact : (variant != null ? variant : fallback);
        if (chosen == null) return null;

        String assetName = chosen.optString("name", "update.apk");
        String downloadUrl = chosen.optString("browser_download_url", "");
        long size = chosen.optLong("size", 0L);

        String shaUrl = null;
        for (JSONObject sha : shaAssets) {
            String n = sha.optString("name", "");
            if (n.equalsIgnoreCase(assetName + ".sha256")
                    || n.equalsIgnoreCase(assetName + ".sha256.txt")
                    || shaUrl == null) {
                shaUrl = sha.optString("browser_download_url", null);
            }
        }
        String inlineSha = extractSha256(notes, assetName);
        return new Release(tag, title, notes, assetName, downloadUrl, size, shaUrl, inlineSha);
    }

    /** Compares semantic version numbers found in tags like "v3.7", "launcher-v3.6.1" vs "3.6". */
    static int compareVersions(String a, String b) {
        int[] pa = parseVersionParts(a);
        int[] pb = parseVersionParts(b);
        int len = Math.max(pa.length, pb.length);
        for (int i = 0; i < len; i++) {
            int va = i < pa.length ? pa[i] : 0;
            int vb = i < pb.length ? pb[i] : 0;
            if (va != vb) return Integer.compare(va, vb);
        }
        return 0;
    }

    private static int[] parseVersionParts(String raw) {
        if (raw == null) return new int[]{0};
        Matcher m = VERSION_NUMBERS.matcher(raw);
        if (!m.find()) return new int[]{0};
        String[] parts = m.group().split("\\.");
        int[] nums = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            try {
                nums[i] = Integer.parseInt(parts[i]);
            } catch (NumberFormatException ignored) {
                nums[i] = 0;
            }
        }
        return nums;
    }

    static String extractSha256(String text, String assetName) {
        if (text == null || text.isEmpty()) return null;
        String[] lines = text.split("\\r?\\n");
        if (assetName != null && !assetName.isEmpty()) {
            for (String line : lines) {
                if (line.contains(assetName)) {
                    Matcher m = SHA256_HEX.matcher(line);
                    if (m.find()) return m.group(1).toLowerCase(Locale.US);
                }
            }
        }
        if (lines.length <= 3) {
            Matcher m = SHA256_HEX.matcher(text);
            if (m.find()) return m.group(1).toLowerCase(Locale.US);
        }
        return null;
    }

    private static String sha256OfFile(File file) throws IOException {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            try (InputStream in = new FileInputStream(file)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) >= 0) md.update(buf, 0, n);
            }
            byte[] digest = md.digest();
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) hex.append(String.format(Locale.US, "%02x", b & 0xFF));
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    static String formatSize(long bytes) {
        if (bytes <= 0) return "";
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.0f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0));
    }
}
