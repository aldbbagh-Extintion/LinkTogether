package com.nj.linktogether.core

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.nj.linktogether.App
import java.security.KeyPair
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class PairInfo(val peerId: String, val peerName: String, val pairKey: ByteArray, val topic: String)

/** Secrets (identity private key, pair key) are wrapped by a non-exportable Android Keystore AES key. */
object Store {
    private const val MASTER = "lt-master"
    private val prefs by lazy { App.instance.getSharedPreferences("linktogether", Context.MODE_PRIVATE) }

    val deviceId: String
        @Synchronized get() = prefs.getString("id", null)
            ?: Crypto.random(8).hex().also { prefs.edit().putString("id", it).apply() }

    val deviceName: String get() = "${Build.MANUFACTURER} ${Build.MODEL}".trim()

    private fun master(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(MASTER, null) as? SecretKey)?.let { return it }
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        kg.init(
            KeyGenParameterSpec.Builder(MASTER, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return kg.generateKey()
    }

    private fun putSecret(k: String, v: ByteArray) {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, master())
        prefs.edit().putString(k, (c.iv + c.doFinal(v)).b64()).apply()
    }

    private fun getSecret(k: String): ByteArray? {
        val blob = prefs.getString(k, null)?.unb64() ?: return null
        return try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, master(), GCMParameterSpec(128, blob, 0, 12))
            c.doFinal(blob, 12, blob.size - 12)
        } catch (e: Exception) {
            null
        }
    }

    @Synchronized
    fun identity(): KeyPair {
        val pub = prefs.getString("pub", null)
        val priv = getSecret("priv")
        if (pub != null && priv != null) return KeyPair(Crypto.publicKey(pub.unb64()), Crypto.privateKey(priv))
        val kp = Crypto.genKeyPair()
        putSecret("priv", kp.private.encoded)
        prefs.edit().putString("pub", kp.public.encoded.b64()).apply()
        return kp
    }

    fun pair(): PairInfo? {
        val id = prefs.getString("peerId", null) ?: return null
        val key = getSecret("pairKey") ?: return null
        return PairInfo(id, prefs.getString("peerName", "") ?: "", key, prefs.getString("topic", "") ?: "")
    }

    fun savePair(p: PairInfo) {
        putSecret("pairKey", p.pairKey)
        prefs.edit().putString("peerId", p.peerId).putString("peerName", p.peerName).putString("topic", p.topic).apply()
    }

    fun clearPair() {
        prefs.edit().remove("peerId").remove("peerName").remove("topic").remove("pairKey").apply()
    }

    var turnUrl: String
        get() = prefs.getString("turnUrl", "") ?: ""
        set(v) = prefs.edit().putString("turnUrl", v.trim()).apply()
    var turnUser: String
        get() = prefs.getString("turnUser", "") ?: ""
        set(v) = prefs.edit().putString("turnUser", v.trim()).apply()
    var turnPass: String
        get() = prefs.getString("turnPass", "") ?: ""
        set(v) = prefs.edit().putString("turnPass", v).apply()
}
