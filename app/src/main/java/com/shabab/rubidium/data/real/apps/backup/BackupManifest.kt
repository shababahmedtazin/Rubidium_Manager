package com.shabab.rubidium.data.real.apps.backup

import org.json.JSONArray
import org.json.JSONObject

/**
 * W10.2 — the per-app backup manifest (`manifest.json`, spec §2).
 *
 * Written LAST in a backup folder (after every APK is copied and its
 * hash verified), so a folder with a manifest is a complete backup and
 * a folder without one is a partial/cancelled run. The Restore tab's
 * re-scan trusts exactly this file to recover backups after a
 * reinstall (Room is gone then).
 *
 * `signerSha256` is plain lower-case hex (no colons) — the manifest is
 * compared with [BackupMath.signersEqual], which normalises both
 * spellings. `sizeBytes` is the sum of the APK files only (not the
 * manifest itself). `hashes` maps file name → SHA-256 hex of the file
 * as written; restore refuses when a staged file's hash differs.
 * `createdAt` is epoch millis (local clock); `appVersion` is the
 * `versionName` repeated for readers that expect it under that key.
 * Unknown keys are ignored on parse, so a future field never breaks
 * an old backup.
 */
data class BackupManifest(
    val packageName: String,
    val label: String,
    val versionName: String,
    val versionCode: Int,
    val minSdk: Int,
    val targetSdk: Int,
    /** Plain lower-case hex SHA-256 of the first signer certificate. */
    val signerSha256: String,
    val sizeBytes: Long,
    val createdAtMs: Long,
    val splitNames: List<String>,
    val installerAtBackup: String,
    val abiList: List<String>,
    val hashes: Map<String, String>
) {
    val appVersion: String get() = versionName
    val hasSplits: Boolean get() = splitNames.isNotEmpty()

    fun toJson(): String {
        val obj = JSONObject()
        obj.put("package", packageName)
        obj.put("label", label)
        obj.put("versionName", versionName)
        obj.put("versionCode", versionCode)
        obj.put("minSdk", minSdk)
        obj.put("targetSdk", targetSdk)
        obj.put("signerSha256", signerSha256)
        obj.put("sizeBytes", sizeBytes)
        obj.put("createdAt", createdAtMs)
        obj.put("splitNames", JSONArray(splitNames))
        obj.put("installerAtBackup", installerAtBackup)
        obj.put("abiList", JSONArray(abiList))
        obj.put("appVersion", appVersion)
        val hashesObj = JSONObject()
        for ((name, hash) in hashes) hashesObj.put(name, hash)
        obj.put("hashes", hashesObj)
        return obj.toString(2)
    }

    companion object {
        fun parse(json: String): BackupManifest? = runCatching {
            val obj = JSONObject(json)
            val packageName = obj.optString("package", "")
            if (packageName.isBlank()) return null
            val hashes = mutableMapOf<String, String>()
            val hashesObj = obj.optJSONObject("hashes")
            if (hashesObj != null) {
                val keys = hashesObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    hashes[key] = hashesObj.optString(key, "")
                }
            }
            fun stringList(key: String): List<String> {
                val arr = obj.optJSONArray(key) ?: return emptyList()
                val out = mutableListOf<String>()
                for (i in 0 until arr.length()) out += arr.optString(i, "")
                return out.filter { it.isNotBlank() }
            }
            BackupManifest(
                packageName = packageName,
                label = obj.optString("label", packageName),
                versionName = obj.optString("versionName", ""),
                versionCode = obj.optInt("versionCode", 0),
                minSdk = obj.optInt("minSdk", 0),
                targetSdk = obj.optInt("targetSdk", 0),
                signerSha256 = obj.optString("signerSha256", ""),
                sizeBytes = obj.optLong("sizeBytes", 0L),
                createdAtMs = obj.optLong("createdAt", 0L),
                splitNames = stringList("splitNames"),
                installerAtBackup = obj.optString("installerAtBackup", ""),
                abiList = stringList("abiList"),
                hashes = hashes
            )
        }.getOrNull()
    }
}
