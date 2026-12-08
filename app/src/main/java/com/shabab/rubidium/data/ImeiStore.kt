package com.shabab.rubidium.data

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
import com.shabab.rubidium.domain.extractImeiDigits
import com.shabab.rubidium.domain.isValidLuhnImei
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

private val Context.imeiDataStore: DataStore<Preferences> by preferencesDataStore(name = "rubidium_imei_store")

data class ImeiData(
    val imei1: String = "",
    val imei2: String = ""
) {
    val hasAny: Boolean get() = imei1.isNotEmpty() || imei2.isNotEmpty()

    val maskedImei1: String get() = maskImei(imei1)
    val maskedImei2: String get() = maskImei(imei2)

    companion object {
        fun maskImei(raw: String): String {
            if (raw.isEmpty()) return ""
            val tail = raw.takeLast(4).padStart(4, '*')
            return "•••••••••••$tail"
        }

        /**
         * W10.4 — report format: last 3 digits, spaced groups
         * (`•••• •••• •••• 123`). Used by the Buyer's report and the
         * Condition report when the user has NOT opted in to the full
         * IMEI. Distinct from [maskImei] (last 4, unspaced), which
         * the IMEI UI rows keep using.
         */
        fun maskImeiShort(raw: String): String {
            val digits = raw.filter { it.isDigit() }
            if (digits.isEmpty()) return "Not saved"
            return "•••• •••• •••• ${digits.takeLast(3)}"
        }
    }
}

class ImeiStore(
    context: Context
) {
    private val appContext = context.applicationContext
    private val vaultDir = File(appContext.filesDir, "rubidium_vault")
    private val fallbackKeyFile = File(vaultDir, "imei_vault.key")

    private object Keys {
        val IMEI_1_ENC = stringPreferencesKey("imei_1_enc")
        val IMEI_2_ENC = stringPreferencesKey("imei_2_enc")
    }

    val imeiFlow: Flow<ImeiData> = appContext.imeiDataStore.data
        .catch { err ->
            if (err is IOException) emit(emptyPreferences()) else throw err
        }
        .map { prefs ->
            ImeiData(
                imei1 = decryptField(prefs[Keys.IMEI_1_ENC]),
                imei2 = decryptField(prefs[Keys.IMEI_2_ENC])
            )
        }
        .flowOn(Dispatchers.IO)

    suspend fun readImeis(): ImeiData = withContext(Dispatchers.IO) {
        imeiFlow.first()
    }

    suspend fun saveImeis(imei1Raw: String, imei2Raw: String): Result<ImeiData> = withContext(Dispatchers.IO) {
        val d1 = extractImeiDigits(imei1Raw)
        val d2 = extractImeiDigits(imei2Raw)

        if (d1.isNotEmpty() && !isValidLuhnImei(d1)) {
            return@withContext Result.failure(IllegalArgumentException("IMEI 1 must be 15 valid digits"))
        }
        if (d2.isNotEmpty() && !isValidLuhnImei(d2)) {
            return@withContext Result.failure(IllegalArgumentException("IMEI 2 must be 15 valid digits"))
        }

        val enc1 = if (d1.isEmpty()) null else encryptField(d1)
        val enc2 = if (d2.isEmpty()) null else encryptField(d2)

        appContext.imeiDataStore.edit { prefs ->
            if (enc1 == null) prefs.remove(Keys.IMEI_1_ENC) else prefs[Keys.IMEI_1_ENC] = enc1
            if (enc2 == null) prefs.remove(Keys.IMEI_2_ENC) else prefs[Keys.IMEI_2_ENC] = enc2
        }

        Result.success(ImeiData(imei1 = d1, imei2 = d2))
    }

    suspend fun clearImeis() = withContext(Dispatchers.IO) {
        appContext.imeiDataStore.edit { prefs ->
            prefs.remove(Keys.IMEI_1_ENC)
            prefs.remove(Keys.IMEI_2_ENC)
        }
    }

    fun hasEncryptedPayload(): Boolean {
        val dsFile = File(appContext.filesDir, "datastore/rubidium_imei_store.preferences_pb")
        return dsFile.exists() && dsFile.length() > 0L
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

    private fun resolveSecretKey(): SecretKey {
        val keystoreKey = runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE)
            ks.load(null)
            (ks.getKey(KEY_ALIAS, null) as? SecretKey) ?: run {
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
                gen.generateKey()
            }
        }.getOrNull()
        if (keystoreKey != null) return keystoreKey

        if (!vaultDir.exists()) vaultDir.mkdirs()
        val keyBytes = if (fallbackKeyFile.exists() && fallbackKeyFile.length() == 32L) {
            fallbackKeyFile.readBytes()
        } else {
            ByteArray(32).also {
                SecureRandom().nextBytes(it)
                fallbackKeyFile.writeBytes(it)
            }
        }
        return SecretKeySpec(keyBytes, "AES")
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "rubidium_imei_aes_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val VAULT_VERSION: Byte = 1
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
    }
}
