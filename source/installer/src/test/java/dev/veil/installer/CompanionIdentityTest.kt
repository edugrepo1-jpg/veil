package dev.veil.installer

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionIdentityTest {
    @Test fun remembersTheVeilForkWhenItsAddressChanges() {
        assertTrue(matchesCompanionTv("tv-do-quarto", "tv-do-quarto"))
        assertFalse(matchesCompanionTv("tv-do-quarto", "tv-da-sala"))
        assertFalse(matchesCompanionTv("tv-do-quarto", COMPANION_LEGACY))
        assertFalse(matchesCompanionTv("tv-do-quarto", null))
    }

    @Test fun unpairedPhoneStillAcceptsVeilAndLegacyVeil() {
        assertTrue(matchesCompanionTv(null, "tv-do-quarto"))
        assertTrue(matchesCompanionTv(null, COMPANION_LEGACY))
        assertFalse(matchesCompanionTv(null, null))
    }

    @Test fun installerKeepsSourceBuildsAndUnknownVersions() {
        assertTrue(keepInstalledVeil("    versionCode=3 minSdk=28\n    versionName=2.1-source\n"))
        assertTrue(keepInstalledVeil("    versionName=3.5.0-local\n"))
        assertTrue(keepInstalledVeil("    versionName=\n"))
        assertTrue(keepInstalledVeil(""))
        assertFalse(keepInstalledVeil("    versionName=3.4.1\n"))
    }
}
