package com.shabab.rubidium.data.real.security

/**
 * W7.5 — CSV export for the sideload audit.
 *
 * Pure: unit-tested in SideloadCsvTest.
 *
 * Columns (from the W7.5 prompt):
 * package,label,version,installer,debuggable,sha256,hint
 * The hint column holds the mod-hint reasons joined with "; " (empty
 * when the app is clean).
 */
object SideloadCsv {

    const val HEADER = "package,label,version,installer,debuggable,sha256,hint"

    fun csvEscape(raw: String): String {
        val needsQuotes = raw.contains(',') || raw.contains('"') || raw.contains('\n') ||
            raw.contains('\r')
        val escaped = raw.replace("\"", "\"\"")
        return if (needsQuotes) "\"$escaped\"" else escaped
    }

    fun buildCsv(apps: List<AuditedInstalledApp>): String {
        return buildString {
            appendLine(HEADER)
            apps.forEach { app ->
                appendLine(
                    listOf(
                        csvEscape(app.packageName),
                        csvEscape(app.appName),
                        csvEscape(app.versionName),
                        csvEscape(app.installerLabel),
                        app.isDebuggable.toString(),
                        csvEscape(app.signatureSha256),
                        csvEscape(modHintReasons(app).joinToString("; "))
                    ).joinToString(",")
                )
            }
        }
    }

    /** Human-readable mod-hint reasons for one app (also drives the UI pills). */
    fun modHintReasons(app: AuditedInstalledApp): List<String> {
        val reasons = mutableListOf<String>()
        if (app.origin == InstallOriginCategory.INSTALLED_FROM_FILE) {
            reasons += "Installed from file"
        }
        if (app.origin == InstallOriginCategory.ADB_OR_UNKNOWN) {
            reasons += app.installerLabel
        }
        if (app.isDebuggable) reasons += "Debuggable"
        if (app.signatureChangedSinceLastScan && !app.signatureChangedIsRotation) {
            reasons += "Signature changed — possibly re-signed/modded"
        }
        if (app.signatureChangedSinceLastScan && app.signatureChangedIsRotation) {
            reasons += "Certificate rotated (in signing history)"
        }
        if (app.knownAppOutsideStore) {
            reasons += "Well-known app installed outside a store"
        }
        return reasons
    }
}
