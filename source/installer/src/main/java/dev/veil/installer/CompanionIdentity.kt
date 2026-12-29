package dev.veil.installer

internal const val COMPANION_LEGACY = "?"

internal fun matchesCompanionTv(expectedId: String?, reportedId: String?): Boolean =
    reportedId != null && (expectedId == null || reportedId == expectedId)

private val installedVersion = Regex("""^\s*versionName=([^\r\n]*)""", RegexOption.MULTILINE)
private val releaseVersion = Regex("""\d+\.\d+\.\d+""")

internal fun keepInstalledVeil(packageInfo: String): Boolean =
    installedVersion.find(packageInfo)?.groupValues?.get(1)?.trim()?.matches(releaseVersion) != true
