package com.shabab.rubidium.data.real.imei

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shabab.rubidium.domain.extractImeiDigits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.MessageDigest

private val Context.imeiCheckerResultsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_imei_checker_results"
)

/**
 * W10.3 — per-IMEI official-checker results (manual NEIR chips +
 * paid blacklist check status).
 *
 * The app cannot read the NEIR SMS reply, so the result chips are
 * user-set; the paid check's parsed status is written here too.
 * Only the status + date are stored — never the raw provider
 * response, never the IMEI itself: the DataStore key is the
 * SHA-256 hex of the IMEI digits plus the checker id, so the IMEI
 * cannot be recovered from the stored data.
 */
enum class StoredCheckerResult(val label: String) {
    VERIFIED("Verified"),
    NOT_REGISTERED("Not registered"),
    BLOCKED("Blocked"),
    UNKNOWN("Unknown");

    companion object {
        fun fromName(name: String?): StoredCheckerResult? =
            entries.firstOrNull { it.name == name }
    }
}

data class CheckerResultRecord(
    val result: StoredCheckerResult,
    val checkedAtEpochMs: Long,
    val checkerId: String
)

class OfficialCheckerResultsStore(context: Context) {

    private val appContext = context.applicationContext

    /** Keyed by SHA-256(imeiDigits) + ":" + checkerId. Value: "RESULT|epochMs". */
    private fun keyFor(imeiDigits: String, checkerId: String): Preferences.Key<String> {
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(imeiDigits.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        return stringPreferencesKey("$hash:$checkerId")
    }

    fun observeResult(rawImei: String, checkerId: String): Flow<CheckerResultRecord?> {
        val digits = extractImeiDigits(rawImei)
        if (digits.isEmpty()) {
            return kotlinx.coroutines.flow.flowOf(null)
        }
        val key = keyFor(digits, checkerId)
        return appContext.imeiCheckerResultsDataStore.data
            .catch { err ->
                if (err is IOException) emit(emptyPreferences()) else throw err
            }
            .map { prefs -> prefs[key]?.let { parseRecord(it, checkerId) } }
            .flowOn(Dispatchers.IO)
    }

    suspend fun readResult(rawImei: String, checkerId: String): CheckerResultRecord? = withContext(Dispatchers.IO) {
        val digits = extractImeiDigits(rawImei)
        if (digits.isEmpty()) return@withContext null
        val prefs = appContext.imeiCheckerResultsDataStore.data.first()
        prefs[keyFor(digits, checkerId)]?.let { parseRecord(it, checkerId) }
    }

    suspend fun saveResult(rawImei: String, checkerId: String, result: StoredCheckerResult) =
        withContext(Dispatchers.IO) {
            val digits = extractImeiDigits(rawImei)
            if (digits.isEmpty()) return@withContext
            val value = "${result.name}|${System.currentTimeMillis()}"
            appContext.imeiCheckerResultsDataStore.edit { prefs ->
                prefs[keyFor(digits, checkerId)] = value
            }
        }

    suspend fun clearResult(rawImei: String, checkerId: String) = withContext(Dispatchers.IO) {
        val digits = extractImeiDigits(rawImei)
        if (digits.isEmpty()) return@withContext
        appContext.imeiCheckerResultsDataStore.edit { prefs ->
            prefs.remove(keyFor(digits, checkerId))
        }
    }

    internal fun parseRecord(value: String, checkerId: String): CheckerResultRecord? {
        val parts = value.split('|')
        if (parts.size != 2) return null
        val result = StoredCheckerResult.fromName(parts[0]) ?: return null
        val at = parts[1].toLongOrNull() ?: return null
        return CheckerResultRecord(result = result, checkedAtEpochMs = at, checkerId = checkerId)
    }
}
