package com.example

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

object Vault {
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("device_link_v2", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder("device_link_v2", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
    fun decode(text: String): ByteArray = Base64.decode(text, Base64.NO_WRAP)
    @Synchronized fun seal(text: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return encode(c.iv + c.doFinal(text.toByteArray(Charsets.UTF_8)))
    }
    @Synchronized fun open(text: String): String {
        val bytes = decode(text)
        require(bytes.size >= 28)
        return Cipher.getInstance("AES/GCM/NoPadding").run {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0,12)))
            String(doFinal(bytes.copyOfRange(12,bytes.size)), Charsets.UTF_8)
        }
    }
    fun pinHash(pin: String): String {
        require(pin.matches(Regex("[0-9]{4,8}")))
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val spec = PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)
        val algorithm=if(android.os.Build.VERSION.SDK_INT>=26)"PBKDF2WithHmacSHA256" else "PBKDF2WithHmacSHA1"
        val hash = SecretKeyFactory.getInstance(algorithm).generateSecret(spec).encoded
        spec.clearPassword()
        return algorithm + ":" + encode(salt) + ":" + encode(hash)
    }
    fun matches(pin: String, stored: String): Boolean = runCatching {
        val parts=stored.split(':'); require(parts.size in 2..3 && pin.length in 4..8)
        val algorithm=if(parts.size==3)parts[0] else "PBKDF2WithHmacSHA256"
        require(algorithm in listOf("PBKDF2WithHmacSHA256","PBKDF2WithHmacSHA1"))
        val offset=if(parts.size==3)1 else 0
        val spec=PBEKeySpec(pin.toCharArray(),decode(parts[offset]),120_000,256)
        val actual=SecretKeyFactory.getInstance(algorithm).generateSecret(spec).encoded
        spec.clearPassword(); java.security.MessageDigest.isEqual(actual,decode(parts[offset+1]))
    }.getOrDefault(false)
}

class SecureJson(context: Context, name: String) {
    private val prefs=context.getSharedPreferences(name,Context.MODE_PRIVATE)
    fun read(): JSONObject = synchronized(lock) {
        val raw=prefs.getString("sealed",null) ?: return@synchronized JSONObject()
        JSONObject(Vault.open(raw))
    }
    fun write(value: JSONObject) = synchronized(lock) {
        check(prefs.edit().putString("sealed",Vault.seal(value.toString())).commit()) { "Čuvanje nije uspjelo." }
    }
    fun change(block: (JSONObject)->Unit) = synchronized(lock) { val data=read();block(data);write(data) }
    companion object {private val lock=Any()}
}
