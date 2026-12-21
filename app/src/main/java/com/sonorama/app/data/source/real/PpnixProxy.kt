package com.sonorama.app.data.source.real

import android.util.Base64
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread

/**
 * PPNix 专用本地解密代理。
 *
 * 为什么非要一个「本地服务器」：
 *  - 该站的 HLS 分片是 AES-128 加密的，但 key 接口返回的是一串 32 字节的十六进制文本，
 *    并不是标准 HLS 要求的 16 字节二进制密钥，标准播放器（含 ExoPlayer）拿到就解不开，
 *    现象是「Cannot find sync byte」；
 *  - 它真正的密钥是这 32 个字符里的**前 16 个字符的 ASCII 值**（实测能解出 TS 同步字节 0x47）。
 *
 * 所以做法是：App 内起一个只监听 127.0.0.1 的小 HTTP 服务，
 * 对播放器输出「重写过的播放列表 + 已解密的分片」，
 * ExoPlayer 只管播，解密和防盗链这些脏活都在这里做掉。
 */
object PpnixProxy {

    private const val HOST = "127.0.0.1"

    private const val REFERER = "https://www.ppnix.com/cn/"
    private const val KEY_URL = "https://www.ppnix.com/info/m3u8/key"

    @Volatile
    private var port = 0

    private val pool = Executors.newFixedThreadPool(6)

    /** 密钥全局只有一把，进程内缓存一次。 */
    @Volatile
    private var aesKey: ByteArray? = null

    private val cache = ConcurrentHashMap<String, ByteArray>()

    /** 启动代理（幂等），返回本地端口。 */
    @Synchronized
    fun start(): Int {
        if (port > 0) return port
        val socket = ServerSocket(0, 64, InetAddress.getByName(HOST))
        port = socket.localPort
        thread(isDaemon = true, name = "ppnix-proxy") {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: continue
                pool.execute {
                    runCatching { serve(client) }
                    runCatching { client.close() }
                }
            }
        }
        return port
    }

    /** 播放器实际使用的地址。后缀 .m3u8 不能省：ExoPlayer 靠它判断是 HLS 而不是普通文件。 */
    fun localPlaylistUrl(originUrl: String): String =
        "http://$HOST:${start()}/live.m3u8?u=" + b64(originUrl)

    // ---------- HTTP ----------

    private fun serve(socket: Socket) {
        val input = BufferedInputStream(socket.getInputStream())
        val requestLine = readLine(input) ?: return
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
        }
        val path = requestLine.split(' ').getOrNull(1) ?: "/"
        val route = path.substringBefore('?')
        val out = BufferedOutputStream(socket.getOutputStream())

        val query = if (path.contains('?')) path.substringAfter('?') else ""
        val params = query.split('&').mapNotNull {
            val i = it.indexOf('=')
            if (i <= 0) null else it.substring(0, i) to it.substring(i + 1)
        }.toMap()

        when {
            route == "/live.m3u8" || route.endsWith(".m3u8") -> {
                val origin = unB64(params["u"].orEmpty())
                val body = origin?.let { runCatching { rewritePlaylist(it) }.getOrNull() }
                if (body == null) send(out, 502, "text/plain", "upstream error".toByteArray())
                else send(out, 200, "application/vnd.apple.mpegurl", body.toByteArray())
            }

            route.startsWith("/seg") -> {
                val origin = unB64(params["u"].orEmpty())
                val iv = params["iv"]?.let(::hexToBytes) ?: ByteArray(16)
                val data = origin?.let { u ->
                    cache[u] ?: runCatching { decrypt(fetchBytes(u), iv) }
                        .getOrNull()?.also { if (cache.size < 12) cache[u] = it }
                }
                if (data == null) send(out, 502, "text/plain", "segment error".toByteArray())
                else send(out, 200, "video/mp2t", data)
            }

            else -> send(out, 404, "text/plain", "not found".toByteArray())
        }
    }

    private fun send(out: BufferedOutputStream, code: Int, type: String, body: ByteArray) {
        val reason = if (code == 200) "OK" else "ERROR"
        val head = buildString {
            append("HTTP/1.1 $code $reason\r\n")
            append("Content-Type: $type\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(head.toByteArray())
        out.write(body)
        out.flush()
    }

    private fun readLine(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            sb.append(b.toChar())
        }
    }

    // ---------- 播放列表重写 ----------

    /**
     * 把原站的 m3u8 整篇翻译成本地可播的版本：
     * 去掉 EXT-X-KEY（解密由代理完成），分片地址换成本地 /seg。
     */
    private fun rewritePlaylist(originUrl: String, depth: Int = 0): String? {
        if (depth > 2) return null
        val raw = runCatching { Remote.get(originUrl, REFERER) }.getOrNull() ?: return null
        if (!raw.contains("#EXTM3U")) return null

        val sb = StringBuilder()
        var iv = "00000000000000000000000000000000"
        raw.lineSequence().forEach { line ->
            val text = line.trim()
            when {
                text.isEmpty() -> sb.append('\n')
                text.startsWith("#EXT-X-KEY") -> {
                    Regex("""IV=0x([0-9a-fA-F]+)""").find(text)?.groupValues?.get(1)?.let {
                        iv = it.padStart(32, '0')
                    } // 整行丢弃：代理已经解好密了
                }
                text.startsWith("#") -> sb.append(text).append('\n')
                text.endsWith(".m3u8") || text.contains(".m3u8?") -> {
                    val abs = absolutize(originUrl, text)
                    sb.append("http://$HOST:$port/sub.m3u8?u=").append(b64(abs)).append('\n')
                }
                else -> {
                    val abs = absolutize(originUrl, text)
                    sb.append("http://$HOST:$port/seg.ts?iv=").append(iv)
                        .append("&u=").append(b64(abs)).append('\n')
                }
            }
        }
        return sb.toString()
    }

    private fun absolutize(base: String, ref: String): String {
        if (ref.startsWith("http")) return ref
        return runCatching { java.net.URI(base).resolve(ref).toString() }.getOrDefault(ref)
    }

    // ---------- 下载 / 解密 ----------

    private fun fetchBytes(url: String): ByteArray {
        // 分片常常 302 到别的 IPFS 网关，OkHttp 默认会跟随
        Remote.client.newCall(
            okhttp3.Request.Builder()
                .url(url)
                .header("User-Agent", Remote.UA)
                .header("Referer", REFERER)
                .build()
        ).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            return resp.body?.bytes() ?: throw IllegalStateException("empty")
        }
    }

    private fun key(): ByteArray {
        aesKey?.let { return it }
        val raw = runCatching { fetchBytes(KEY_URL) }.getOrNull()
            ?: throw IllegalStateException("key unavailable")
        // 32 字节的十六进制文本 → 取其前 16 个字符的 ASCII 作为 AES-128 密钥
        val key = ByteArray(16)
        for (i in 0 until 16) key[i] = raw.getOrElse(i) { 0x30 }
        aesKey = key
        return key
    }

    private fun decrypt(data: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(key(), "AES"),
            IvParameterSpec(iv.copyOf(16))
        )
        return cipher.doFinal(data)
    }

    private fun b64(value: String): String =
        Base64.encodeToString(value.toByteArray(), Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    private fun unB64(value: String): String? = runCatching {
        String(Base64.decode(value, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING))
    }.getOrNull()

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.removePrefix("0x").padStart(32, '0').takeLast(32)
        return ByteArray(16) { i -> clean.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
    }
}
