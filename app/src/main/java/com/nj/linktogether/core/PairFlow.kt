package com.nj.linktogether.core

import com.nj.linktogether.App
import com.nj.linktogether.svc.HostService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject

sealed interface PState {
    data object Idle : PState
    data class ShowCode(val code: String) : PState
    data object Enter : PState
    data object Waiting : PState
    data class Compare(val sas: String, val peer: String) : PState
    data object WaitingPeer : PState
    data class Done(val peer: String) : PState
    data class Failed(val msg: String) : PState
}

/**
 * One-time pairing, Bluetooth "numeric comparison" style:
 *  1. Phone A shows an 8-char one-time code; phone B types it. The code derives the rendezvous
 *     topic and the AES key for this exchange, so the relay sees neither keys nor names.
 *  2. Both send their long-term P-256 public keys; ECDH gives a shared secret.
 *  3. Both screens show a 6-digit number derived from (secret, code, both public keys).
 *     The owner confirms the numbers match on BOTH phones; any man-in-the-middle would
 *     produce different numbers.
 *  4. Each side sends an HMAC confirmation; the pair key and a private topic are stored.
 */
object PairFlow {
    val state = MutableStateFlow<PState>(PState.Idle)

    private const val ALPHA = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var sub: Relay.Sub? = null
    private var code = ""
    private var k0 = ByteArray(0)
    private var topic = ""
    @Volatile private var peerPub: ByteArray? = null
    private var peerId = ""
    private var peerName = ""
    private var pairKey = ByteArray(0)
    private var pairTopic = ""
    @Volatile private var mine = false
    @Volatile private var theirs = false

    fun reset() {
        sub?.close()
        sub = null
        peerPub = null
        mine = false
        theirs = false
        state.value = PState.Idle
    }

    fun host() {
        reset()
        code = (1..8).map { ALPHA[Crypto.randomInt(ALPHA.length)] }.joinToString("")
        open()
        state.value = PState.ShowCode(code.chunked(4).joinToString("-"))
    }

    fun enter() {
        reset()
        state.value = PState.Enter
    }

    fun join(input: String) {
        val c = input.uppercase().filter { it in ALPHA }
        if (c.length != 8) {
            state.value = PState.Failed("الرمز يتكوّن من 8 خانات (أحرف وأرقام)")
            return
        }
        reset()
        code = c
        open()
        state.value = PState.Waiting
        io.launch {
            repeat(10) {
                if (peerPub != null) return@launch
                hello()
                delay(3000)
            }
            if (peerPub == null) {
                state.value = PState.Failed("لم يُعثر على الجهاز الآخر. تأكد من الرمز وأنه ما زال معروضاً على الجهاز الآخر.")
                sub?.close()
            }
        }
    }

    private fun open() {
        val salt = "linktogether-pair-v1".toByteArray()
        k0 = Crypto.hkdf(code.toByteArray(), salt, "k0", 32)
        topic = "ltp" + Crypto.hkdf(code.toByteArray(), salt, "topic", 15).hex()
        sub = Relay.Sub(topic, k0) { onMsg(it) }
    }

    private fun hello() {
        val id = Store.identity()
        Relay.send(
            topic, k0,
            JSONObject().put("t", "hello").put("pub", id.public.encoded.b64())
                .put("id", Store.deviceId).put("name", Store.deviceName)
        )
    }

    private fun onMsg(m: JSONObject) {
        when (m.optString("t")) {
            "hello" -> {
                if (peerPub != null) return
                val pub = m.optString("pub").unb64()
                val me = Store.identity()
                val shared = try { Crypto.ecdh(me.private, pub) } catch (_: Exception) { return }
                peerPub = pub
                peerId = m.optString("id")
                peerName = m.optString("name").ifBlank { "الجهاز الآخر" }
                val sorted = listOf(me.public.encoded, pub).sortedBy { it.hex() }
                val salt = Crypto.sha256(code.toByteArray(), sorted[0], sorted[1])
                pairKey = Crypto.hkdf(shared, salt, "pairkey", 32)
                pairTopic = "lt" + Crypto.hkdf(pairKey, null, "topic", 15).hex()
                val sas = Crypto.digits(Crypto.hkdf(shared, salt, "sas", 8))
                state.value = PState.Compare(Session.pretty(sas), peerName)
                io.launch { hello() }
            }
            "confirm" -> {
                if (peerPub == null) return
                val mac = m.optString("mac").unb64()
                if (Crypto.constEq(mac, Crypto.hmac(pairKey, "confirm|$peerId".toByteArray()))) {
                    theirs = true
                    finish()
                }
            }
            "abort" -> {
                state.value = PState.Failed("ألغى الجهاز الآخر الاقتران لأن الرقمين غير متطابقين.")
                sub?.close()
            }
        }
    }

    fun confirm() {
        mine = true
        state.value = PState.WaitingPeer
        io.launch {
            Relay.send(
                topic, k0,
                JSONObject().put("t", "confirm")
                    .put("mac", Crypto.hmac(pairKey, "confirm|${Store.deviceId}".toByteArray()).b64())
            )
            finish()
        }
    }

    fun deny() {
        state.value = PState.Failed("تم إلغاء الاقتران. عدم تطابق الرقمين قد يعني أن أحداً يعترض الاتصال.")
        io.launch {
            Relay.send(topic, k0, JSONObject().put("t", "abort"))
            sub?.close()
        }
    }

    @Synchronized
    private fun finish() {
        if (!mine || !theirs || state.value is PState.Done) return
        Store.savePair(PairInfo(peerId, peerName, pairKey, pairTopic))
        HostService.start(App.instance, reload = true)
        state.value = PState.Done(peerName)
        io.launch {
            delay(4000)
            sub?.close()
        }
    }
}
