package com.nj.linktogether.core

/**
 * Per-request security. Each connect request runs a fresh ephemeral ECDH; both phones derive
 * the same 6-digit code from it (bound to the pair key and the session id). The controlled
 * phone shows three codes and the owner must pick the one the controller shows (number
 * matching). A wrong pick aborts the session.
 */
object Session {
    class Incoming(val sid: String, val code: String, val peerName: String, val at: Long) {
        val expired: Boolean get() = System.currentTimeMillis() - at > 60_000
    }

    @Volatile var incoming: Incoming? = null

    fun code(shared: ByteArray, pairKey: ByteArray, sid: String): String =
        Crypto.digits(Crypto.hkdf(shared, pairKey, "code:$sid", 8))

    fun choices(real: String): List<String> {
        val s = linkedSetOf(real)
        while (s.size < 3) s.add(Crypto.digits(Crypto.random(4)))
        return s.toList().shuffled()
    }

    fun pretty(code: String): String = code.chunked(3).joinToString(" ")
}
