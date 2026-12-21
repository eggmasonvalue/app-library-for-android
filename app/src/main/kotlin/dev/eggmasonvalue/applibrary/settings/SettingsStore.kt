package dev.eggmasonvalue.applibrary.settings

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

enum class Provider(
    val id: String,
    val label: String,
) {
    GEMINI_DECISION_2("gemini-decision-2", "Gemini Decision 2"),
    CLOUDFLARE_CLEF("clef", "Cloudflare Clef (27B)"),
    CLOUDFLARE_CLEF_FLASH("clef-flash", "Cloudflare Clef-Flash (9B)"),
}

// Settings written before the Decision 2 migration stored "gemini-decision-1".
internal fun parseProvider(storedId: String?): Provider =
    Provider.entries.find { it.id == storedId }
        ?: if (storedId == "gemini-decision-1") Provider.GEMINI_DECISION_2 else Provider.GEMINI_DECISION_2

data class Settings(
    val provider: Provider = Provider.GEMINI_DECISION_2,
    val geminiApiKey: String = "",
    val cloudflareAccountId: String = "",
    val cloudflareApiToken: String = "",
) {
    fun isConfigured(p: Provider = provider): Boolean =
        when (p) {
            Provider.GEMINI_DECISION_2 -> {
                geminiApiKey.isNotBlank()
            }

            Provider.CLOUDFLARE_CLEF, Provider.CLOUDFLARE_CLEF_FLASH -> {
                cloudflareAccountId.isNotBlank() && cloudflareApiToken.isNotBlank()
            }
        }

    override fun toString(): String = "Settings(provider=$provider, configured=${isConfigured()})"
}

class SettingsStore(
    context: Context,
) {
    private val file = File(context.filesDir, "settings.json")
    private val mutable = MutableStateFlow(load())
    val state: StateFlow<Settings> = mutable.asStateFlow()

    @Synchronized
    fun update(transform: (Settings) -> Settings) = save(transform(mutable.value))

    @Synchronized
    fun save(settings: Settings) {
        val json =
            JSONObject()
                .put("provider", settings.provider.id)
                .put("geminiApiKey", encrypt(settings.geminiApiKey))
                .put("cloudflareAccountId", settings.cloudflareAccountId)
                .put("cloudflareApiToken", encrypt(settings.cloudflareApiToken))
        val tmp = File(file.path + ".tmp")
        try {
            tmp.writeText(json.toString())
            if (!tmp.renameTo(file)) throw IOException("Could not replace settings.json")
        } finally {
            tmp.delete()
        }
        mutable.value = settings
    }

    private fun load(): Settings {
        if (!file.exists()) return Settings()
        return try {
            val json = JSONObject(file.readText())
            Settings(
                provider = parseProvider(json.optString("provider")),
                geminiApiKey = decrypt(json.optString("geminiApiKey")),
                cloudflareAccountId = json.optString("cloudflareAccountId"),
                cloudflareApiToken = decrypt(json.optString("cloudflareApiToken")),
            )
        } catch (_: Exception) {
            Log.w("AppLibrary", "Could not read settings; using defaults")
            Settings()
        }
    }

    private fun encrypt(secret: String): String {
        if (secret.isEmpty()) return ""
        val key = readKey() ?: generateKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val ciphertext = cipher.doFinal(secret.toByteArray(Charsets.UTF_8))
        return "v1:${encode(cipher.iv)}:${encode(ciphertext)}"
    }

    private fun decrypt(blob: String): String {
        if (blob.isEmpty()) return ""
        return try {
            val parts = blob.split(':')
            require(parts.size == 3 && parts[0] == "v1")
            val key = checkNotNull(readKey())
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, Base64.decode(parts[1], Base64.NO_WRAP)))
            cipher.doFinal(Base64.decode(parts[2], Base64.NO_WRAP)).toString(Charsets.UTF_8)
        } catch (_: Exception) {
            Log.w("AppLibrary", "Could not decrypt a saved credential; re-enter it in settings")
            ""
        }
    }

    private fun readKey(): SecretKey? =
        KeyStore
            .getInstance(KEYSTORE)
            .apply { load(null) }
            .getKey(KEY_ALIAS, null) as? SecretKey

    private fun generateKey(): SecretKey =
        KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
            .apply {
                init(
                    KeyGenParameterSpec
                        .Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setKeySize(256)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .build(),
                )
            }.generateKey()

    private fun encode(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "app_library_settings_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
