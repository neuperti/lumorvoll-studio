package de.neuperti.studiostats.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts small secrets. The blob is IV (12 bytes) followed by the AES/GCM ciphertext. Injectable so JVM tests need no AndroidKeyStore. */
interface SecretCipher {
    fun encrypt(plain: ByteArray): ByteArray
    fun decrypt(blob: ByteArray): ByteArray
}

private const val IV_LEN = 12
private const val TAG_BITS = 128

class AesGcmCipher(private val key: () -> SecretKey) : SecretCipher {
    override fun encrypt(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        return c.iv + c.doFinal(plain)
    }

    override fun decrypt(blob: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(TAG_BITS, blob, 0, IV_LEN))
        return c.doFinal(blob, IV_LEN, blob.size - IV_LEN)
    }
}

const val KEY_ALIAS = "studio_api_key"

/** The real thing: a non-exportable AES-256 key in AndroidKeyStore, created on first use. */
fun androidKeyStoreCipher(alias: String = KEY_ALIAS): SecretCipher = AesGcmCipher {
    val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    (ks.getKey(alias, null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
        init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build())
        generateKey()
    }
}

const val DEFAULT_SERVER = "https://lumorvoll-studio.luca.science"
private val SERVER_KEY = stringPreferencesKey("api_server_url")
private val KEY_ENC = stringPreferencesKey("api_key_enc")

/** Server URL (plain) and API key (AES/GCM, base64 of IV+ciphertext) in DataStore. The key is never logged or exposed as a flow of text. */
class ApiSettings(private val store: DataStore<Preferences>, private val cipher: SecretCipher) {
    /** Bumped after every save so models know to reload. */
    val version = MutableStateFlow(0)

    val serverUrl: Flow<String> = store.data.map { it[SERVER_KEY] ?: DEFAULT_SERVER }
    val hasKey: Flow<Boolean> = store.data.map { it[KEY_ENC] != null }

    /** Null if none is stored or it cannot be decrypted (e.g. the keystore key is gone after a restore). */
    suspend fun apiKey(): String? =
        store.data.first()[KEY_ENC]?.let { runCatching { String(cipher.decrypt(Base64.getDecoder().decode(it)), Charsets.UTF_8) }.getOrNull() }?.takeIf { it.isNotBlank() }

    suspend fun config() = ApiConfig(store.data.first()[SERVER_KEY] ?: DEFAULT_SERVER, apiKey())

    /** [key] null or blank keeps the stored key. */
    suspend fun save(serverUrl: String, key: String?) {
        val enc = key?.trim()?.takeIf { it.isNotEmpty() }?.let { Base64.getEncoder().encodeToString(cipher.encrypt(it.toByteArray(Charsets.UTF_8))) }
        store.edit {
            val u = serverUrl.trim().trimEnd('/')
            if (u.isEmpty() || u == DEFAULT_SERVER) it.remove(SERVER_KEY) else it[SERVER_KEY] = u
            if (enc != null) it[KEY_ENC] = enc
        }
        version.value++
    }

    suspend fun clearKey() {
        store.edit { it.remove(KEY_ENC) }
        version.value++
    }
}
