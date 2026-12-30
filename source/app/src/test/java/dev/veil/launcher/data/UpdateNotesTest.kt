package dev.veil.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The TV's "What's new" text, from a release body shaped like the release workflow writes it. */
class UpdateNotesTest {
    @Test fun keepsOnlyTheNotes() {
        val body = "Ad blocking always comes back after a pause.\r\nSign-ins no longer get lost.\r\n\r\n" +
            "Install or update: https://example.org/\r\n\r\nSHA-256 of veil-9.9.9.apk: `abc123`\r\n"
        assertEquals("Ad blocking always comes back after a pause.\nSign-ins no longer get lost.", UpdateCheck.notesOf(body))
    }

    @Test fun listItemsBecomeBulletLines() {
        val body = "- Weather can show **Fahrenheit**.\n- Covers follow `Spotify`.\n\nInstall or update: https://example.org/\n"
        assertEquals("• Weather can show Fahrenheit.\n• Covers follow Spotify.", UpdateCheck.notesOf(body))
    }

    @Test fun birdyNoticeOnlyShowsNewerStablePatchesForTheKnownBuild() {
        val known = 732300320L
        assertEquals("v2.11.0", UpdateCheck.birdyPatchAvailable("v2.11.0", known))
        assertNull(UpdateCheck.birdyPatchAvailable("v2.9.9", known))
        assertNull(UpdateCheck.birdyPatchAvailable("v2.10.0", known))
        assertNull(UpdateCheck.birdyPatchAvailable("v2.11.0-beta", known))
        assertNull(UpdateCheck.birdyPatchAvailable("v2.11.0", known + 1))
    }

    @Test fun releaseVersionCodesMatchTheAndroidVersionAndRejectInvalidTags() {
        assertEquals(30402, UpdateCheck.codeOf("v3.4.2"))
        assertEquals(30500, UpdateCheck.codeOf("3.5.0"))
        assertNull(UpdateCheck.codeOf("v3.4.102"))
        assertNull(UpdateCheck.codeOf("v3.100.0"))
        assertNull(UpdateCheck.codeOf("v999999999.4.2"))
        assertNull(UpdateCheck.codeOf("v3.4.2-preview"))
    }

    @Test fun validatesReleaseManifestAndBuildsTheDownloadUrl() {
        val checksum = "ab".repeat(32)
        val update = UpdateCheck.fromReleaseManifest("v3.4.9", checksum, "- Correção", 1234L)
        requireNotNull(update)
        assertEquals(30409, update.code)
        assertEquals(checksum, update.sha256)
        assertEquals("https://github.com/${UpdateCheck.REPO}/releases/download/v3.4.9/veil-3.4.9.apk", update.apk)
        assertEquals("• Correção", update.notes)
        assertNull(UpdateCheck.fromReleaseManifest("v3.4.9", "bad", "", 0L))
        assertNull(UpdateCheck.fromReleaseManifest("../v3.4.9", checksum, "", 0L))
    }

    @Test fun emptyAndLong() {
        assertEquals("", UpdateCheck.notesOf(null))
        val long = UpdateCheck.notesOf("word ".repeat(300))
        assertTrue(long.length <= 601 && long.endsWith("…"))
    }
}
