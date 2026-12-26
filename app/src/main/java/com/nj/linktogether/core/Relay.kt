package com.nj.linktogether.core

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.abs

/**
 * Internet rendezvous over ntfy.sh pub/sub. No account, no server of our own.
 * Every payload is AES-GCM sealed with a key the relay never sees (AAD = topic),
 * carries sender id + timestamp + nonce, and is dropped on replay or if older than 2 minutes.
 */
object Relay {
    private const val BASE = "https://ntfy.sh"
    private const val MAX_AGE_MS = 120_000L

    private val streamClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
    private val postClient = streamClient.newBuilder().readTimeout(20, TimeUnit.SECONDS).build()
    private val ordered = Executors.newSingleThreadExecutor()

    /** Blocking send; call off the main thread. */
    fun send(topic: String, key: ByteArray, msg: JSONObject): Boolean {
        msg.put("from", Store.deviceId)
        msg.put("ts", System.currentTimeMillis())
        msg.put("n", Crypto.random(9).b64())
        val ct = Crypto.seal(key, msg.toString().toByteArray(), topic.toByteArray()).b64()
        val parts = if (ct.length <= 3800) listOf("m1|$ct") else {
            val id = Crypto.random(4).hex()
            val chunks = ct.chunked(3500)
            chunks.mapIndexed { i, c -> "c1|$id|$i|${chunks.size}|$c" }
        }
        for (p in parts) {
            var ok = false
            for (attempt in 0 until 3) {
                try {
                    val req = Request.Builder().url("$BASE/$topic")
                        .post(p.toRequestBody("text/plain; charset=utf-8".toMediaType()))
                        .build()
                    postClient.newCall(req).execute().use { ok = it.isSuccessful }
                } catch (_: IOException) {
                }
                if (ok) break
                Thread.sleep(700L * (attempt + 1))
            }
            if (!ok) return false
        }
        return true
    }

    /** Fire-and-forget, strictly in call order (offer before ICE, etc.). */
    fun post(topic: String, key: ByteArray, msg: JSONObject) {
        ordered.execute { send(topic, key, msg) }
    }

    class Sub(
        private val topic: String,
        private val key: ByteArray,
        private val onOnline: (Boolean) -> Unit = {},
        private val onMsg: (JSONObject) -> Unit,
    ) : Closeable {
        @Volatile private var closed = false
        @Volatile private var call: Call? = null
        private var lastId: String? = null
        private val chunks = HashMap<String, Array<String?>>()
        private val seen = LinkedHashSet<String>()

        init {
            thread(name = "relay-$topic", isDaemon = true) { loop() }
        }

        private fun loop() {
            var backoff = 1000L
            while (!closed) {
                try {
                    val url = "$BASE/$topic/json" + (lastId?.let { "?since=$it" } ?: "")
                    val c = streamClient.newCall(Request.Builder().url(url).build())
                    call = c
                    c.execute().use { r ->
                        if (!r.isSuccessful) throw IOException("http ${r.code}")
                        onOnline(true)
                        backoff = 1000L
                        val src = r.body!!.source()
                        while (!closed) {
                            val line = src.readUtf8Line() ?: break
                            handle(line)
                        }
                    }
                } catch (_: Exception) {
                }
                onOnline(false)
                if (!closed) {
                    try { Thread.sleep(backoff) } catch (_: InterruptedException) {}
                    backoff = (backoff * 2).coerceAtMost(30_000L)
                }
            }
        }

        private fun handle(line: String) {
            val j = try { JSONObject(line) } catch (_: Exception) { return }
            if (j.optString("event") != "message") return
            lastId = j.optString("id")
            val m = j.optString("message")
            when {
                m.startsWith("m1|") -> deliver(m.substring(3))
                m.startsWith("c1|") -> {
                    val p = m.split("|", limit = 5)
                    if (p.size < 5) return
                    val id = p[1]
                    val i = p[2].toIntOrNull() ?: return
                    val n = p[3].toIntOrNull() ?: return
                    if (n > 64 || i < 0 || i >= n) return
                    val arr = chunks.getOrPut(id) { arrayOfNulls(n) }
                    if (arr.size != n) return
                    arr[i] = p[4]
                    if (arr.all { it != null }) {
                        chunks.remove(id)
                        deliver(arr.joinToString(""))
                    }
                    if (chunks.size > 16) chunks.clear()
                }
            }
        }

        private fun deliver(ct: String) {
            val plain = try { Crypto.open(key, ct.unb64(), topic.toByteArray()) } catch (_: Exception) { return }
            val o = try { JSONObject(String(plain)) } catch (_: Exception) { return }
            if (o.optString("from") == Store.deviceId) return
            if (abs(System.currentTimeMillis() - o.optLong("ts")) > MAX_AGE_MS) return
            if (!seen.add(o.optString("n"))) return
            if (seen.size > 500) seen.remove(seen.first())
            try { onMsg(o) } catch (_: Exception) {}
        }

        override fun close() {
            closed = true
            call?.cancel()
        }
    }
}

/** In-process fan-out of pair-channel messages from HostService to whatever screen/service needs them. */
object Bus {
    val flow = MutableSharedFlow<JSONObject>(extraBufferCapacity = 128)
    val online = MutableStateFlow(false)
    fun post(m: JSONObject) { flow.tryEmit(m) }
}
