package com.noyorin.balanceisland.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface CredentialVault {
    val credentialsFlow: StateFlow<List<CredentialSummary>>
    fun credentials(): List<ApiCredential>
    fun summaries(): List<CredentialSummary>
    fun addCredential(provider: Provider, label: String, apiKey: String): ApiCredential
    fun addOrUpdateOAuthCredential(
        provider: Provider,
        subjectKey: String?,
        label: String,
        secretJson: String,
        keySuffix: String
    ): ApiCredential
    fun addOrUpdateCustomJsonCredential(
        label: String,
        configJson: String,
        urlKey: String,
        hostSuffix: String
    ): ApiCredential
    fun updateCredentialSecret(id: String, newSecret: String): Boolean
    fun removeCredential(id: String)
}

/** Stores API keys and OAuth tokens encrypted with a non-exportable key in Android Keystore. */
class SecureKeyStore(context: Context) : CredentialVault {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()

    private val _credentialsFlow by lazy {
        MutableStateFlow(readSummaries())
    }

    override val credentialsFlow: StateFlow<List<CredentialSummary>>
        get() = _credentialsFlow.asStateFlow()

    override fun credentials(): List<ApiCredential> = synchronized(lock) {
        migrateLegacyCredentials()
        readIndexEntries().mapNotNull { entry ->
            when (val decrypted = decrypt(keyName(entry.id))) {
                is DecryptResult.Ok -> ApiCredential(
                    id = entry.id,
                    provider = entry.provider,
                    label = entry.label,
                    apiKey = decrypted.plaintext,
                    keySuffix = entry.keySuffix.ifBlank {
                        if (entry.authType == AuthType.API_KEY) suffixOf(decrypted.plaintext) else ""
                    },
                    authType = entry.authType
                )
                DecryptResult.Missing, is DecryptResult.Failed -> null
            }
        }
    }

    override fun summaries(): List<CredentialSummary> = synchronized(lock) {
        readSummaries()
    }

    override fun addCredential(provider: Provider, label: String, apiKey: String): ApiCredential =
        synchronized(lock) {
            migrateLegacyCredentials()
            val cleanedKey = apiKey.trim()
            require(cleanedKey.isNotBlank()) { "API key cannot be blank" }

            val entries = readIndexEntries().toMutableList()
            val cleanLabel = label.trim().take(MAX_LABEL_LENGTH)

            val existingIdx = entries.indexOfFirst { entry ->
                entry.provider == provider &&
                    entry.authType == AuthType.API_KEY &&
                    (decrypt(keyName(entry.id)) as? DecryptResult.Ok)?.plaintext == cleanedKey
            }

            val updatedEntry = if (existingIdx >= 0) {
                entries[existingIdx].copy(
                    label = cleanLabel,
                    keySuffix = suffixOf(cleanedKey)
                ).also { entries[existingIdx] = it }
            } else {
                IndexEntry(
                    id = UUID.randomUUID().toString().replace("-", ""),
                    provider = provider,
                    label = cleanLabel,
                    keySuffix = suffixOf(cleanedKey),
                    authType = AuthType.API_KEY,
                    subjectHash = null
                ).also { entries.add(it) }
            }

            putEncrypted(keyName(updatedEntry.id), cleanedKey)
            saveIndex(entries)
            _credentialsFlow.value = buildSummaries(entries)

            ApiCredential(
                id = updatedEntry.id,
                provider = updatedEntry.provider,
                label = updatedEntry.label,
                apiKey = cleanedKey,
                keySuffix = updatedEntry.keySuffix,
                authType = updatedEntry.authType
            )
        }

    override fun addOrUpdateOAuthCredential(
        provider: Provider,
        subjectKey: String?,
        label: String,
        secretJson: String,
        keySuffix: String
    ): ApiCredential = synchronized(lock) {
        migrateLegacyCredentials()
        require(secretJson.isNotBlank()) { "OAuth secret cannot be blank" }

        val entries = readIndexEntries().toMutableList()
        val cleanLabel = label.trim().take(MAX_LABEL_LENGTH)
        val cleanSuffix = keySuffix.trim().take(8)
        val subjectHash = subjectKey?.takeIf { it.isNotBlank() }?.let(::sha256Prefix)

        val existingIdx = if (subjectHash != null) {
            entries.indexOfFirst {
                it.provider == provider &&
                    it.authType == AuthType.OAUTH_OPENAI &&
                    it.subjectHash == subjectHash
            }
        } else {
            -1
        }

        val updatedEntry = if (existingIdx >= 0) {
            val existing = entries[existingIdx]
            existing.copy(
                label = cleanLabel.ifBlank { existing.label },
                keySuffix = cleanSuffix.ifBlank { existing.keySuffix },
                subjectHash = subjectHash ?: existing.subjectHash
            ).also { entries[existingIdx] = it }
        } else {
            IndexEntry(
                id = UUID.randomUUID().toString().replace("-", ""),
                provider = provider,
                label = cleanLabel,
                keySuffix = cleanSuffix,
                authType = AuthType.OAUTH_OPENAI,
                subjectHash = subjectHash
            ).also { entries.add(it) }
        }

        putEncrypted(keyName(updatedEntry.id), secretJson)
        saveIndex(entries)
        _credentialsFlow.value = buildSummaries(entries)

        ApiCredential(
            id = updatedEntry.id,
            provider = updatedEntry.provider,
            label = updatedEntry.label,
            apiKey = secretJson,
            keySuffix = updatedEntry.keySuffix,
            authType = updatedEntry.authType
        )
    }

    override fun addOrUpdateCustomJsonCredential(
        label: String,
        configJson: String,
        urlKey: String,
        hostSuffix: String
    ): ApiCredential = synchronized(lock) {
        migrateLegacyCredentials()
        require(configJson.isNotBlank()) { "Custom JSON config cannot be blank" }
        require(urlKey.isNotBlank()) { "Custom JSON URL cannot be blank" }

        val entries = readIndexEntries().toMutableList()
        val cleanLabel = label.trim().take(MAX_LABEL_LENGTH)
        val cleanSuffix = hostSuffix.trim().take(24)
        val subjectHash = sha256Prefix(urlKey)

        val existingIdx = entries.indexOfFirst {
            it.provider == Provider.CUSTOM_JSON &&
                it.authType == AuthType.CUSTOM_JSON &&
                it.subjectHash == subjectHash
        }

        val updatedEntry = if (existingIdx >= 0) {
            val existing = entries[existingIdx]
            existing.copy(
                label = cleanLabel.ifBlank { existing.label },
                keySuffix = cleanSuffix.ifBlank { existing.keySuffix },
                subjectHash = subjectHash
            ).also { entries[existingIdx] = it }
        } else {
            IndexEntry(
                id = UUID.randomUUID().toString().replace("-", ""),
                provider = Provider.CUSTOM_JSON,
                label = cleanLabel,
                keySuffix = cleanSuffix,
                authType = AuthType.CUSTOM_JSON,
                subjectHash = subjectHash
            ).also { entries.add(it) }
        }

        putEncrypted(keyName(updatedEntry.id), configJson)
        saveIndex(entries)
        _credentialsFlow.value = buildSummaries(entries)

        ApiCredential(
            id = updatedEntry.id,
            provider = updatedEntry.provider,
            label = updatedEntry.label,
            apiKey = configJson,
            keySuffix = updatedEntry.keySuffix,
            authType = updatedEntry.authType
        )
    }

    override fun updateCredentialSecret(id: String, newSecret: String): Boolean = synchronized(lock) {
        if (newSecret.isBlank()) return false
        val entries = readIndexEntries()
        if (entries.none { it.id == id }) return false
        putEncrypted(keyName(id), newSecret)
        _credentialsFlow.value = buildSummaries(entries)
        true
    }

    override fun removeCredential(id: String) = synchronized(lock) {
        migrateLegacyCredentials()
        val remaining = readIndexEntries().filterNot { it.id == id }
        prefs.edit { remove(keyName(id)) }
        saveIndex(remaining)
        _credentialsFlow.value = buildSummaries(remaining)
    }

    private fun readSummaries(): List<CredentialSummary> {
        migrateLegacyCredentials()
        return buildSummaries(readIndexEntries())
    }

    private fun buildSummaries(entries: List<IndexEntry>): List<CredentialSummary> =
        entries.map { entry ->
            val decryptOk = decrypt(keyName(entry.id)) is DecryptResult.Ok
            CredentialSummary(
                id = entry.id,
                provider = entry.provider,
                label = entry.label,
                keySuffix = entry.keySuffix,
                authType = entry.authType,
                needsReauth = !decryptOk
            )
        }

    private fun readIndexEntries(): List<IndexEntry> {
        val index = prefs.getString(KEY_CREDENTIAL_INDEX, "[]") ?: "[]"
        return runCatching {
            val array = JSONArray(index)
            (0 until array.length()).mapNotNull { position ->
                val item = array.optJSONObject(position) ?: return@mapNotNull null
                val id = item.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val provider = runCatching {
                    Provider.valueOf(item.getString("provider"))
                }.getOrNull() ?: return@mapNotNull null
                val authType = runCatching {
                    val rawAuth = item.optString("authType", "")
                    if (rawAuth.isBlank()) provider.authType else AuthType.valueOf(rawAuth)
                }.getOrDefault(provider.authType)
                IndexEntry(
                    id = id,
                    provider = provider,
                    label = item.optString("label").trim().take(MAX_LABEL_LENGTH),
                    keySuffix = item.optString("keySuffix"),
                    authType = authType,
                    subjectHash = item.optString("subjectHash").takeIf { it.isNotBlank() }
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun migrateLegacyCredentials() {
        if (prefs.contains(KEY_CREDENTIAL_INDEX)) return
        val migrated = buildList {
            (decrypt(KEY_DEEPSEEK) as? DecryptResult.Ok)?.plaintext?.let { apiKey ->
                add(
                    IndexEntry(
                        id = LEGACY_DEEPSEEK_ID,
                        provider = Provider.DEEPSEEK,
                        label = "",
                        keySuffix = suffixOf(apiKey),
                        authType = AuthType.API_KEY,
                        subjectHash = null
                    ) to apiKey
                )
            }
            (decrypt(KEY_OPENAI_ADMIN) as? DecryptResult.Ok)?.plaintext?.let { apiKey ->
                add(
                    IndexEntry(
                        id = LEGACY_OPENAI_ID,
                        provider = Provider.OPENAI,
                        label = "",
                        keySuffix = suffixOf(apiKey),
                        authType = AuthType.API_KEY,
                        subjectHash = null
                    ) to apiKey
                )
            }
        }
        migrated.forEach { (entry, secret) -> putEncrypted(keyName(entry.id), secret) }
        saveIndex(migrated.map { it.first })
    }

    private fun saveIndex(entries: List<IndexEntry>) {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("provider", entry.provider.name)
                    .put("label", entry.label)
                    .put("keySuffix", entry.keySuffix)
                    .put("authType", entry.authType.name)
                    .apply {
                        if (!entry.subjectHash.isNullOrBlank()) {
                            put("subjectHash", entry.subjectHash)
                        }
                    }
            )
        }
        prefs.edit { putString(KEY_CREDENTIAL_INDEX, array.toString()) }
    }

    private fun suffixOf(apiKey: String): String = apiKey.takeLast(KEY_SUFFIX_LENGTH)
    private fun keyName(id: String) = "credential_key_$id"

    private fun sha256Prefix(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    private fun putEncrypted(name: String, plaintext: String) {
        if (plaintext.isBlank()) {
            prefs.edit { remove(name) }
            return
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        val encrypted = cipher.doFinal(plaintext.trim().toByteArray(Charsets.UTF_8))
        val packed = ByteBuffer.allocate(4 + cipher.iv.size + encrypted.size)
            .putInt(cipher.iv.size)
            .put(cipher.iv)
            .put(encrypted)
            .array()
        prefs.edit { putString(name, Base64.encodeToString(packed, Base64.NO_WRAP)) }
    }

    private fun decrypt(name: String): DecryptResult {
        val encoded = prefs.getString(name, null) ?: return DecryptResult.Missing
        return runCatching {
            val packed = ByteBuffer.wrap(Base64.decode(encoded, Base64.NO_WRAP))
            val ivLength = packed.int
            require(ivLength in 12..32)
            val iv = ByteArray(ivLength).also(packed::get)
            val encrypted = ByteArray(packed.remaining()).also(packed::get)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                getOrCreateSecretKey(),
                GCMParameterSpec(128, iv)
            )
            val plaintext = cipher.doFinal(encrypted).toString(Charsets.UTF_8)
            if (plaintext.isBlank()) DecryptResult.Missing else DecryptResult.Ok(plaintext)
        }.getOrElse { error ->
            DecryptResult.Failed(error)
        }
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            .apply {
                init(
                    KeyGenParameterSpec.Builder(
                        KEY_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                    )
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setRandomizedEncryptionRequired(true)
                        .build()
                )
            }
            .generateKey()
    }

    private data class IndexEntry(
        val id: String,
        val provider: Provider,
        val label: String,
        val keySuffix: String,
        val authType: AuthType,
        val subjectHash: String?
    )

    private sealed interface DecryptResult {
        data class Ok(val plaintext: String) : DecryptResult
        data object Missing : DecryptResult
        data class Failed(val cause: Throwable) : DecryptResult
    }

    companion object {
        private const val PREFS_NAME = "secure_credentials"
        private const val KEY_ALIAS = "balance_island_aes_key_v1"
        private const val KEY_DEEPSEEK = "deepseek_key"
        private const val KEY_OPENAI_ADMIN = "openai_admin_key"
        private const val KEY_CREDENTIAL_INDEX = "credential_index_v2"
        private const val LEGACY_DEEPSEEK_ID = "legacy_deepseek"
        private const val LEGACY_OPENAI_ID = "legacy_openai"
        private const val KEY_SUFFIX_LENGTH = 4
        private const val MAX_LABEL_LENGTH = 12
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
