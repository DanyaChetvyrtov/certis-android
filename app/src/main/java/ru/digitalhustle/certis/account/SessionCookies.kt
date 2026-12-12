package ru.digitalhustle.certis.account

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class SessionCookies(context: Context, private val origin: HttpUrl) : CookieJar {
    private val preferences = context.getSharedPreferences("certis_session", Context.MODE_PRIVATE)
    private val storageKey = origin.toString()
    private val cookies by lazy { restore().associateBy { it.name }.toMutableMap() }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> =
        if (isSameOrigin(url)) cookies.values.filter {
            it.expiresAt > System.currentTimeMillis() && it.matches(url)
        } else emptyList()

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (!isSameOrigin(url)) return
        val tokens = cookies.filter {
            it.hostOnly && it.domain == origin.host && it.httpOnly &&
                when (it.name) {
                    "access_token" -> it.path == "/"
                    "refresh_token" -> it.path == "/api/v1/auth"
                    else -> false
                }
        }
        if (tokens.isEmpty()) return
        val updated = this.cookies.toMutableMap()
        tokens.forEach { token ->
            if (token.expiresAt > System.currentTimeMillis() && token.value.isNotEmpty()) {
                updated[token.name] = token
            } else {
                updated.remove(token.name)
            }
        }
        persist(updated.values)
        this.cookies.clear()
        this.cookies.putAll(updated)
    }

    @Synchronized
    fun hasSession(): Boolean = cookies.values.any { it.expiresAt > System.currentTimeMillis() }

    @Synchronized
    fun clear() {
        persist(emptyList())
        cookies.clear()
    }

    private fun isSameOrigin(url: HttpUrl): Boolean =
        url.scheme == origin.scheme && url.host == origin.host && url.port == origin.port

    private fun restore(): List<Cookie> {
        val stored = preferences.getString(storageKey, null) ?: return emptyList()
        return try {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            require(bytes.size > IV_BYTES)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOf(IV_BYTES)))
            cipher.updateAAD(storageKey.toByteArray())
            cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES).decodeToString()
                .lineSequence()
                .mapNotNull { Cookie.parse(origin, it) }
                .filter { it.expiresAt > System.currentTimeMillis() }
                .toList()
        } catch (_: GeneralSecurityException) {
            persist(emptyList())
            emptyList()
        } catch (_: IllegalArgumentException) {
            persist(emptyList())
            emptyList()
        }
    }

    private fun persist(tokens: Collection<Cookie>) {
        val edit = preferences.edit()
        if (tokens.isEmpty()) {
            edit.remove(storageKey)
        } else {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key())
            cipher.updateAAD(storageKey.toByteArray())
            val data = tokens.joinToString("\n").toByteArray()
            edit.putString(storageKey, Base64.encodeToString(cipher.iv + cipher.doFinal(data), Base64.NO_WRAP))
        }
        if (!edit.commit()) throw IOException("Could not save the session")
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
    }

    private companion object {
        const val IV_BYTES = 12
        const val KEY_ALIAS = "certis_session_key"
    }
}
