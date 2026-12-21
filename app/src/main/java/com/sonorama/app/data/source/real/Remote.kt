package com.sonorama.app.data.source.real

import com.sonorama.app.core.model.Gradient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.absoluteValue

/**
 * 客户端直连第三方的网络层。
 *
 * 没有后端，所有请求都在手机上发出，所以每个渠道必须自带 UA / Referer / Cookie 这一套
 * 「伪装成浏览器」的头，否则接口会直接 403 或返回空列表。
 */
internal object Remote {

    const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"

    private val jsonType = "application/json; charset=utf-8".toMediaType()

    /**
     * 全局 Cookie 罐。
     * B 站的风控（412）主要靠 buvid3 这类游客 Cookie 判断，
     * 先访问一次首页拿到 Cookie，后续接口请求自动带上，412 就基本不会出现了。
     */
    private val cookies: okhttp3.CookieJar = object : okhttp3.CookieJar {
        private val store = java.util.concurrent.ConcurrentHashMap<String, List<okhttp3.Cookie>>()
        override fun saveFromResponse(url: okhttp3.HttpUrl, cookieList: List<okhttp3.Cookie>) {
            if (cookieList.isEmpty()) return
            store[url.host] = (store[url.host].orEmpty() + cookieList)
                .associateBy { it.name }
                .values
                .toList()
        }

        override fun loadForRequest(url: okhttp3.HttpUrl): List<okhttp3.Cookie> =
            store[url.host].orEmpty()
    }

    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(16, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .cookieJar(cookies)
        .build()

    fun get(
        url: String,
        referer: String? = null,
        cookie: String? = null,
        extra: Map<String, String> = emptyMap()
    ): String {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", UA)
            .header("Accept", "*/*")
            .header("Accept-Language", "zh-CN,zh;q=0.9")
        referer?.let { builder.header("Referer", it) }
        cookie?.let { builder.header("Cookie", it) }
        extra.forEach { (k, v) -> builder.header(k, v) }
        client.newCall(builder.build()).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            return body
        }
    }

    fun postJson(url: String, payload: String, referer: String? = null): String {        val builder = Request.Builder()
            .url(url)
            .post(payload.toRequestBody(jsonType))
            .header("User-Agent", UA)
            .header("Accept", "*/*")
            .header("Content-Type", "application/json")
        referer?.let { builder.header("Referer", it) }
        client.newCall(builder.build()).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
            return body
        }
    }

    fun enc(raw: String): String = URLEncoder.encode(raw, "UTF-8")

    /**
     * 只跟一跳跳转、拿最终落地地址，不读 body。
     * 网易云的「免费 / 会员」就是靠这个判的：会员歌会 302 到 /404。
     */
    fun head(url: String, referer: String? = null, cookie: String? = null): String {
        val builder = Request.Builder()
            .url(url)
            .get()
            .header("User-Agent", UA)
            .header("Accept", "*/*")
        referer?.let { builder.header("Referer", it) }
        cookie?.let { builder.header("Cookie", it) }
        client.newCall(builder.build()).execute().use { resp ->
            return resp.request.url.toString()
        }
    }
}

internal val treeJson: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
}

internal fun String.asJsonObject(): JsonObject? =
    runCatching { treeJson.parseToJsonElement(this) as JsonObject }.getOrNull()

// ---------- JsonObject 取值糖衣 ----------

internal fun JsonObject?.obj(key: String): JsonObject? = this?.get(key) as? JsonObject

internal fun JsonObject?.arr(key: String): List<JsonObject> =
    (this?.get(key) as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()

internal fun JsonObject?.arrRaw(key: String): JsonArray? = this?.get(key) as? JsonArray

internal fun JsonObject?.str(key: String): String =
    (this?.get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()

internal fun JsonObject?.num(key: String): Long =
    (this?.get(key) as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toLong() ?: 0L

internal fun JsonObject?.dbl(key: String): Double =
    (this?.get(key) as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull() ?: 0.0

/** 六个固定色对，按标题哈希选一个，渠道不给封面时也不会一片灰。 */
internal fun gradientOf(seed: String): Gradient {
    val palette = listOf(
        Gradient(0xFF4E7BFF, 0xFF7B3EFF),
        Gradient(0xFFFF3D5E, 0xFF7B1E3E),
        Gradient(0xFFE7B15B, 0xFF7B4E1E),
        Gradient(0xFF3ED598, 0xFF1E7B5E),
        Gradient(0xFF9B5BFF, 0xFF3E1E7B),
        Gradient(0xFF2BB0C0, 0xFF1E4E6B)
    )
    return palette[seed.hashCode().absoluteValue % palette.size]
}

/** 把 "4:30" / "1:02:33" 这类时长串转毫秒。 */
internal fun parseClock(text: String): Long {
    val parts = text.trim().split(':').mapNotNull { it.trim().toDoubleOrNull() }
    if (parts.isEmpty()) return 0L
    var total = 0.0
    parts.forEach { total = total * 60 + it }
    return (total * 1000).toLong()
}
