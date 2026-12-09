package com.gathin.tvhome;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class OtaUpdaterTest {

    @Test
    public void compareVersionsHandlesTagsAndMinorUpdates() {
        assertTrue(OtaUpdater.compareVersions("v3.7", "3.6") > 0);
        assertTrue(OtaUpdater.compareVersions("3.6.1", "3.6") > 0);
        assertTrue(OtaUpdater.compareVersions("launcher-v3.10", "3.9") > 0);
        assertEquals(0, OtaUpdater.compareVersions("v3.6", "3.6"));
        assertEquals(0, OtaUpdater.compareVersions("v3.6.0", "3.6"));
        assertTrue(OtaUpdater.compareVersions("v3.5", "3.6") < 0);
    }

    @Test
    public void trustedUrlAllowsOnlyHttpsGitHubHosts() {
        assertTrue(OtaUpdater.isTrustedUrl("https://api.github.com/repos/blamag999/cleanyourtv/releases/latest"));
        assertTrue(OtaUpdater.isTrustedUrl("https://github.com/blamag999/cleanyourtv/releases/download/v3.7/app.apk"));
        assertTrue(OtaUpdater.isTrustedUrl("https://objects.githubusercontent.com/github-production-release-asset-123/app.apk"));
        assertFalse(OtaUpdater.isTrustedUrl("http://github.com/blamag999/cleanyourtv/releases/download/v3.7/app.apk"));
        assertFalse(OtaUpdater.isTrustedUrl("https://github.com.evil.example/app.apk"));
        assertFalse(OtaUpdater.isTrustedUrl("https://example.com/app.apk"));
        assertFalse(OtaUpdater.isTrustedUrl(""));
        assertFalse(OtaUpdater.isTrustedUrl(null));
    }

    @Test
    public void extractSha256MatchesAssetLineOrShortFile() {
        String h1 = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
        String h2 = "fedcba9876543210fedcba9876543210fedcba9876543210fedcba9876543210";
        String multi = h1 + "  launcher-standard.apk\n" + h2 + "  launcher-preview.apk\n";
        assertEquals(h2, OtaUpdater.extractSha256(multi, "launcher-preview.apk"));
        assertEquals(h1, OtaUpdater.extractSha256(h1 + "\n", "other.apk"));
        assertNull(OtaUpdater.extractSha256("no hash here", "app.apk"));
    }

    @Test
    public void formatSizeProducesReadableUnits() {
        assertEquals("512 B", OtaUpdater.formatSize(512));
        assertEquals("480 KB", OtaUpdater.formatSize(480 * 1024));
        assertEquals("1.50 MB", OtaUpdater.formatSize(1536 * 1024));
    }
}
