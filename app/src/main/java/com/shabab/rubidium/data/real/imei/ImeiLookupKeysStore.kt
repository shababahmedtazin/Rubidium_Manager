package com.shabab.rubidium.data.real.imei

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.imeiLookupKeysDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "rubidium_imei_lookup_keys"
)

/**
 * W10.3 — the user's OWN lookup-provider keys (IMEI.org API key +
 * service ID for the optional paid blacklist check).
 *
 * Stored encrypted with a Keystore AES-GCM key, in DataStore.
 * Keystore-only: unlike [com.shabab.rubidium.data.ImeiStore]
 * there is NO plaintext fallback key file — if the Keystore is
 * unavailable the save fails with an error instead of writing a
 * key that protects another key. No key is ever shipped in the
 * app, logged, or sent anywhere except to the provider the user
 * chose, in the user's own check.
 */
data class ImeiLookupKeys(
    val imeiOrgApiKey: String = "",
    val imeiOrgServiceId: String = ""
) {
    val hasBlacklistKey: Boolean get() = imeiOrgApiKey.isNotBlank() && imeiOrgServiceId.isNotBlank()
}

class ImeiLookupKeysStore(context: Context) {

    private val appContext = context.applicationContext

    private object Keys {
        val IMEI_ORG_API_KEY_ENC = stringPreferencesKey("imei_org_api_key_enc")
        val IMEI_ORG_SERVICE_ID_ENC = stringPreferencesKey("imei_org_service_id_enc")
    }

    val keysFlow: Flow<ImeiLookupKeys> = appContext.imeiLookupKeysDataStore.data
        .catch { err ->
            if (err is IOException) emit(emptyPreferences()) else throw err
        }
        .map { prefs ->
            ImeiLookupKeys(
                imeiOrgApiKey = decryptField(prefs[Keys.IMEI_ORG_API_KEY_ENC]),
                imeiOrgServiceId = decryptField(prefs[Keys.IMEI_ORG_SERVICE_ID_ENC])
            )
        }
        .flowOn(Dispatchers.IO)

    suspend fun readKeys(): ImeiLookupKeys = withContext(Dispatchers.IO) {
        keysFlow.first()
    }

    /** Saves (blank clears that field). Fails if the Keystore key is unavailable. */
    suspend fun saveKeys(apiKey: String, serviceId: String): Result<ImeiLookupKeys> = withContext(Dispatchers.IO) {
        runCatching {
            val encKey = apiKey.trim().takeIf { it.isNotEmpty() }?.let { encryptField(it) }
            val encService = serviceId.trim().takeIf { it.isNotEmpty() }?.let { encryptField(it) }
            appContext.imeiLookupKeysDataStore.edit { prefs ->
                if (encKey == null) prefs.remove(Keys.IMEI_ORG_API_KEY_ENC) else prefs[Keys.IMEI_ORG_API_KEY_ENC] = encKey
                if (encService == null) prefs.remove(Keys.IMEI_ORG_SERVICE_ID_ENC) else prefs[Keys.IMEI_ORG_SERVICE_ID_ENC] = encService
            }
            ImeiLookupKeys(imeiOrgApiKey = apiKey.trim(), imeiOrgServiceId = serviceId.trim())
        }
    }

    suspend fun clearKeys() = withContext(Dispatchers.IO) {
        appContext.imeiLookupKeysDataStore.edit { prefs ->
            prefs.remove(Keys.IMEI_ORG_API_KEY_ENC)
            prefs.remove(Keys.IMEI_ORG_SERVICE_ID_ENC)
        }
    }

    private fun encryptField(plainText: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, resolveSecretKey())
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val blob = ByteArray(1 + iv.size + cipherBytes.size)
        blob[0] = VAULT_VERSION
        System.arraycopy(iv, 0, blob, 1, iv.size)
        System.arraycopy(cipherBytes, 0, blob, 1 + iv.size, cipherBytes.size)
        return Base64.encodeToString(blob, Base64.NO_WRAP)
    }

    private fun decryptField(encoded: String?): String {
        if (encoded.isNullOrBlank()) return ""
        return runCatching {
            val blob = Base64.decode(encoded, Base64.NO_WRAP)
            if (blob.size <= 1 + GCM_IV_BYTES || blob[0] != VAULT_VERSION) return ""
            val iv = blob.copyOfRange(1, 1 + GCM_IV_BYTES)
            val cipherBytes = blob.copyOfRange(1 + GCM_IV_BYTES, blob.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, resolveSecretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.doFinal(cipherBytes).toString(Charsets.UTF_8)
        }.getOrDefault("")
    }

    /**
     * Keystore-only: no fallback file. Throws when the Keystore
     * cannot provide a key, so the caller reports the failure
     * instead of silently storing a key under a weaker key.
     */
    private fun resolveSecretKey(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE)
        ks.load(null)
        (ks.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "rubidium_imei_lookup_aes_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val VAULT_VERSION: Byte = 1
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
    }
}
