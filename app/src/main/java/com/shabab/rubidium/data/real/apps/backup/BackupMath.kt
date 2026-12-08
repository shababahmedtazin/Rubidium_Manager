package com.shabab.rubidium.data.real.apps.backup

import java.io.InputStream
import java.security.MessageDigest

/**
 * W10.2 — pure backup math + restore pre-check decisions.
 *
 * Everything here is a pure function of its inputs (no Android APIs
 * except [InputStream], which the unit tests feed from a byte array),
 * so the whole file is unit-testable on the JVM without a device.
 * The engine ([RealBackupRepository]) only translates these decisions
 * into filesystem / PackageManager work.
 *
 * Honesty rules enforced here, not in the UI:
 * - the "N apps safe" success copy counts ONLY apps whose copy AND
 *   hash verification passed ([successCopyText] takes the verified
 *   count, never the requested count);
 * - a restore pre-check failure is a refusal with a plain-language
 *   reason, never a silent skip — Android would refuse the install
 *   anyway (downgrade, signer mismatch), so refusing upfront with the
 *   reason is the honest behaviour;
 * - an empty ABI list means "no native code" and is compatible with
 *   every device; only a non-empty list with zero overlap refuses.
 */
object BackupMath {

    /** Copy buffer size (spec: 256 KB, same as ApkInstaller / W7.4 share). */
    const val COPY_BUFFER_BYTES: Int = 256 * 1024

    /** SHA-256 of bytes, lower-case hex, no separators. */
    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    /** SHA-256 of a stream, read in [COPY_BUFFER_BYTES] chunks. */
    fun sha256Hex(stream: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(COPY_BUFFER_BYTES)
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            digest.update(buffer, 0, read)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * One path segment safe for a folder/file name on every filesystem
     * Rubidium can write to (SAF tree, plain path, FileProvider cache):
     * letters, digits, dot, dash, underscore; anything else becomes
     * "_". Runs of "_" collapse, leading/trailing "_" and "." are
     * trimmed, the result is capped at 64 chars, and an empty result
     * falls back to "app". (Same rules as W7.4 [ApkShareName.sanitize],
     * duplicated here so this pure file does not depend on it — the two
     * are pinned equal by [BackupMathTest.sanitizerMatchesApkShareName].)
     */
    fun sanitize(segment: String): String {
        val cleaned = segment
            .map { ch ->
                if (ch.isLetterOrDigit() || ch == '.' || ch == '-' || ch == '_') ch else '_'
            }
            .joinToString("")
            .replace(Regex("_+"), "_")
            .trim('_', '.')
        return cleaned.take(64).trimEnd('_', '.').ifEmpty { "app" }
    }

    /**
     * Per-app backup folder name (spec §2):
     * `<label>_<pkg>_<versionName>(<versionCode>)`, fully sanitized so
     * a versionName like "1.0/beta" can never escape the folder.
     */
    fun backupFolderName(
        label: String,
        packageName: String,
        versionName: String,
        versionCode: Int
    ): String {
        val raw = "${sanitize(label)}_${sanitize(packageName)}_" +
            "${sanitize(versionName)}($versionCode)"
        return raw
    }

    /**
     * Collision rule (spec §2): the first free name wins; an existing
     * folder with the same name gets a "_2", "_3" suffix. [exists] is
     * the caller's lookup (DocumentFile.findFile / File.exists) so
     * this stays pure.
     */
    fun uniqueFolderName(base: String, exists: (String) -> Boolean): String {
        if (!exists(base)) return base
        var n = 2
        while (true) {
            val candidate = "${base}_$n"
            if (!exists(candidate)) return candidate
            n++
        }
    }

    /** "12 apps safe" — counts ONLY verified apps; singular handled. */
    fun successCopyText(succeeded: Int): String =
        if (succeeded == 1) "1 app safe" else "$succeeded apps safe"

    /** Stable Restore-tab record id: "bk_<pkg>_<versionCode>". */
    fun backupRecordId(packageName: String, versionCode: Int): String =
        "bk_${packageName}_$versionCode"

    /** "bk_<pkg>_<versionCode>" → (pkg, versionCode), or null. */
    fun parseBackupId(backupId: String): Pair<String, Int>? {
        if (!backupId.startsWith("bk_")) return null
        val rest = backupId.removePrefix("bk_")
        val split = rest.lastIndexOf('_')
        if (split <= 0) return null
        val versionCode = rest.substring(split + 1).toIntOrNull() ?: return null
        val pkg = rest.substring(0, split)
        if (pkg.isBlank()) return null
        return pkg to versionCode
    }

    /** Auto-backup notification summary (spec §6). */
    fun autoBackupSummaryText(backedUp: Int): String =
        if (backedUp == 1) "1 app backed up" else "$backedUp apps backed up"

    /**
     * Free-space precheck (spec §3): true when the free space is
     * unknown (null — e.g. a SAF tree whose volume cannot be resolved,
     * so the check is skipped rather than blocking the backup) or when
     * it covers the bytes to copy. Never blocks on an unreadable
     * volume; the copy itself still fails honestly if the disk fills.
     */
    fun hasEnoughFreeSpace(freeBytes: Long?, requiredBytes: Long): Boolean =
        freeBytes == null || freeBytes >= requiredBytes

    // -- Restore pre-checks (spec §5) ----------------------------------------

    /** What the engine knows about the currently installed version. */
    data class InstalledAppInfo(
        val versionCode: Int,
        /** Colon-separated upper-case SHA-256 (CertificateInfo format). */
        val signerSha256: String
    )

    enum class RestoreBlockKind {
        NOT_INSTALLED_SIGNER_UNKNOWN,
        SIGNER_MISMATCH,
        DOWNGRADE,
        ABI_INCOMPATIBLE,
        UNKNOWN_SOURCES,
        INTEGRITY
    }

    sealed interface RestoreDecision {
        /** All pre-checks pass; the engine may stage + install. */
        data object Ready : RestoreDecision

        /** Refuse with a plain-language reason shown to the user. */
        data class Blocked(val kind: RestoreBlockKind, val reason: String) : RestoreDecision
    }

    /**
     * Pure restore decision table (unit-tested). Order matters: the
     * cheapest, most certain refusals come first so the reason the
     * user sees is the one that actually blocks the install.
     *
     * - Unknown sources: Android cannot even show the install UI.
     * - Signer mismatch (installed version exists, different cert):
     *   Android refuses with INSTALL_FAILED_UPDATE_INCOMPATIBLE — the
     *   only fix is uninstalling the current version first.
     * - Downgrade (backup versionCode < installed): Android refuses
     *   with INSTALL_FAILED_VERSION_DOWNGRADE. This is a refusal, not
     *   a warning dialog: a warning followed by a guaranteed-failing
     *   install would be worse UX, and the reason text says so.
     * - ABI: a non-empty manifest abiList with zero overlap with the
     *   device ABIs cannot run; an empty list means no native code.
     * - Integrity is checked by the engine (hash the staged files
     *   against the manifest) and is NOT part of this table — it needs
     *   file IO. [INTEGRITY_MISMATCH_REASON] is the shared wording.
     */
    const val INTEGRITY_MISMATCH_REASON: String =
        "Backup file failed its integrity check — the backup may be " +
            "corrupt. Restore refused."

    fun decideRestorePrecheck(
        manifest: BackupManifest,
        installed: InstalledAppInfo?,
        canRequestInstalls: Boolean,
        deviceAbis: List<String>
    ): RestoreDecision {
        if (!canRequestInstalls) {
            return RestoreDecision.Blocked(
                RestoreBlockKind.UNKNOWN_SOURCES,
                "Allow installs from Rubidium first (Settings → Apps → " +
                    "Rubidium → Install unknown apps), then try again."
            )
        }
        if (installed != null) {
            val manifestSigner = manifest.signerSha256
            if (manifestSigner.isNotBlank() &&
                installed.signerSha256.isNotBlank() &&
                !signersEqual(manifestSigner, installed.signerSha256)
            ) {
                return RestoreDecision.Blocked(
                    RestoreBlockKind.SIGNER_MISMATCH,
                    "This backup was signed by a different key than the " +
                        "installed ${manifest.label}. Uninstall the current " +
                        "version first, then restore."
                )
            }
            if (manifest.versionCode < installed.versionCode) {
                return RestoreDecision.Blocked(
                    RestoreBlockKind.DOWNGRADE,
                    "This backup (v${manifest.versionName}) is older than the " +
                        "installed version. Android blocks downgrades, so " +
                        "restore it only after uninstalling the current version."
                )
            }
        }
        if (manifest.abiList.isNotEmpty() &&
            manifest.abiList.none { it in deviceAbis }
        ) {
            return RestoreDecision.Blocked(
                RestoreBlockKind.ABI_INCOMPATIBLE,
                "This backup needs ${manifest.abiList.joinToString(", ")} " +
                    "but this phone runs ${deviceAbis.joinToString(", ")}."
            )
        }
        return RestoreDecision.Ready
    }

    /**
     * Signer comparison, tolerant of the two fingerprint spellings in
     * the codebase: CertificateInfo's colon-separated upper-case
     * ("AB:12:…") and the manifest's plain lower-case hex. Both sides
     * are normalised (colons/whitespace stripped, lower-cased) before
     * comparing; a blank on either side means "unknown", not "equal".
     */
    fun signersEqual(a: String, b: String): Boolean {
        val normA = a.filter { it.isLetterOrDigit() }.lowercase()
        val normB = b.filter { it.isLetterOrDigit() }.lowercase()
        if (normA.isEmpty() || normB.isEmpty()) return false
        return normA == normB
    }

    // -- Auto-backup change detection + pruning (spec §6) --------------------

    /**
     * True when the app needs a fresh auto-backup: no backup yet, the
     * versionCode changed, or the app was updated after the last
     * backup (lastUpdateTime is the PackageInfo timestamp, so a
     * re-install of the same versionCode still re-backs-up — the APK
     * bytes may differ even when the version did not).
     */
    fun needsAutoBackup(
        lastBackupVersionCode: Int?,
        lastBackedUpMs: Long?,
        lastUpdateTimeMs: Long,
        currentVersionCode: Int
    ): Boolean {
        if (lastBackupVersionCode == null || lastBackedUpMs == null) return true
        if (currentVersionCode != lastBackupVersionCode) return true
        return lastUpdateTimeMs > lastBackedUpMs
    }

    /**
     * Pruning policy (spec §6): keep the newest [keepLastN] backups of
     * one package, return the older ones (newest first in, oldest
     * first out). [keepLastN] is coerced to ≥ 1 — keeping zero versions
     * would delete the only backup.
     */
    fun pruneKeepNewest(
        backupsNewestFirst: List<BackupIndexRow>,
        keepLastN: Int
    ): List<BackupIndexRow> {
        val keep = keepLastN.coerceAtLeast(1)
        if (backupsNewestFirst.size <= keep) return emptyList()
        return backupsNewestFirst.drop(keep)
    }

    /**
     * Restore-tab dedupe (spec §4): Room rows and re-scanned manifest
     * rows for the same package+versionCode are one backup. The row
     * whose folder still exists wins; on a tie the Room row wins (it
     * carries the hasSplits flag the manifest also has, but the Room
     * row is the one the UI already references by id). Result is
     * newest-first by createdAt.
     */
    fun dedupeBackups(rows: List<BackupIndexRow>): List<BackupIndexRow> {
        val byKey = linkedMapOf<String, BackupIndexRow>()
        for (row in rows.sortedByDescending { it.createdAtMs }) {
            val key = "${row.packageName}|${row.versionCode}"
            val existing = byKey[key]
            if (existing == null) {
                byKey[key] = row
            } else if (!existing.folderExists && row.folderExists) {
                byKey[key] = row
            }
        }
        return byKey.values.sortedByDescending { it.createdAtMs }
    }

    /**
     * One merged Restore-tab row. [folderExists] is what the rescan
     * (or a plain-path File.exists) reported; a Room row whose folder
     * is gone is kept out of the list by the repository, not by this
     * dedupe — see [RealBackupRepository.observeBackups].
     */
    data class BackupIndexRow(
        val id: String,
        val packageName: String,
        val label: String,
        val versionName: String,
        val versionCode: Int,
        val sizeBytes: Long,
        val createdAtMs: Long,
        val folderUri: String,
        val folderName: String,
        val hasSplits: Boolean,
        val folderExists: Boolean
    )
}
