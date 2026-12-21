package com.sonorama.app.data.source

import com.sonorama.app.core.model.AppError
import com.sonorama.app.core.model.Gradient
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.core.model.MediaKind
import com.sonorama.app.core.model.PlaybackInfo
import com.sonorama.app.core.model.SourceInfo
import com.sonorama.app.core.model.SourceResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * 渠道接入配置。真正对接时，每个渠道填一份。
 */
data class SourceConfig(
    val baseUrl: String,
    val searchPath: String = "/search",
    val feedPath: String = "/feed",
    val detailPath: String = "/play",
    /** 注意：能放客户端的只有对方允许客户端持有的 key；需要密钥签名的必须走服务端。 */
    val apiKey: String = "",
    val queryParam: String = "q"
)

/**
 * 把第三方原始 JSON 映射成统一模型。每个渠道写一个实现即可。
 */
fun interface HttpMapper {
    fun map(json: JsonElement, kind: MediaKind?, source: SourceInfo): List<MediaItem>
}

/**
 * 通用 HTTP 适配器骨架。
 *
 * 真实接入时只需要：
 * 1. 填 SourceConfig（地址 + 路径）
 * 2. 写一个 HttpMapper 把对方字段映射到 MediaItem
 * 3. 在 SourceRegistry 里注册
 */
class HttpJsonSourceAdapter(
    override val info: SourceInfo,
    override val kinds: Set<MediaKind>,
    private val config: SourceConfig,
    private val mapper: HttpMapper
) : MediaSourceAdapter {

    private val client = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override suspend fun search(query: String): SourceResult<List<MediaItem>> =
        request("${config.baseUrl}${config.searchPath}?${config.queryParam}=${query.enc()}") { body, kind ->
            mapper.map(json.parseToJsonElement(body), kind, info)
        }

    override suspend fun feed(kind: MediaKind, page: Int): SourceResult<List<MediaItem>> =
        request("${config.baseUrl}${config.feedPath}?kind=${kind.name.lowercase()}&page=$page") { body, k ->
            mapper.map(json.parseToJsonElement(body), k ?: kind, info)
        }

    override suspend fun resolve(item: MediaItem): SourceResult<PlaybackInfo> =
        request("${config.baseUrl}${config.detailPath}?id=${item.id}") { body, _ ->
            val obj = json.parseToJsonElement(body).jsonObject
            val url = obj["url"]?.jsonPrimitive?.contentOrNullSafe()
            listOf(
                MediaItem(
                    id = item.id,
                    kind = item.kind,
                    title = item.title,
                    source = item.source,
                    gradient = item.gradient,
                    playUrl = url
                )
            )
        }.let { result ->
            when (result) {
                is SourceResult.Success -> SourceResult.Success(
                    PlaybackInfo(item.id, result.data.firstOrNull()?.playUrl)
                )
                is SourceResult.Failure -> result
            }
        }

    override suspend fun healthCheck(): SourceResult<Unit> =
        request("${config.baseUrl}/ping") { _, _ -> emptyList<MediaItem>() }
            .let { if (it is SourceResult.Success) SourceResult.Success(Unit) else it as SourceResult.Failure }

    private suspend fun request(
        url: String,
        kind: MediaKind? = null,
        parse: (String, MediaKind?) -> List<MediaItem>
    ): SourceResult<List<MediaItem>> = withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        try {
            val builder = Request.Builder().url(url).get()
            if (config.apiKey.isNotBlank()) builder.header("Authorization", "Bearer ${config.apiKey}")
            client.newCall(builder.build()).execute().use { response ->
                if (response.code == 401 || response.code == 403) {
                    return@withContext SourceResult.Failure(AppError.AuthExpired)
                }
                if (response.code == 429) {
                    return@withContext SourceResult.Failure(AppError.Throttled)
                }
                if (!response.isSuccessful) {
                    return@withContext SourceResult.Failure(AppError.Unknown("HTTP ${response.code}"))
                }
                val body = response.body?.string().orEmpty()
                val items = parse(body, kind)
                SourceResult.Success(items, (System.currentTimeMillis() - started).toInt())
            }
        } catch (e: java.net.SocketTimeoutException) {
            SourceResult.Failure(AppError.Timeout)
        } catch (e: Exception) {
            SourceResult.Failure(AppError.Unknown(e.message ?: "网络异常"))
        }
    }

    private fun String.enc(): String = java.net.URLEncoder.encode(this, "UTF-8")

    private fun kotlinx.serialization.json.JsonPrimitive.contentOrNullSafe(): String? =
        if (this is kotlinx.serialization.json.JsonNull) null else content
}

/**
 * 一个典型的字段映射示例：兼容常见的 id / name / artist / cover / duration / url 结构。
 * 换渠道时复制一份改字段名即可。
 */
class StandardJsonMapper : HttpMapper {

    private val fallback = listOf(
        Gradient(0xFF3E5C9AL, 0xFF101826L),
        Gradient(0xFF8C4A6AL, 0xFF1A0D14L),
        Gradient(0xFF2F6E5FL, 0xFF0A1613L)
    )

    override fun map(json: JsonElement, kind: MediaKind?, source: SourceInfo): List<MediaItem> {
        val array = runCatching {
            if (json is kotlinx.serialization.json.JsonArray) json else json.jsonObject["data"]?.jsonArray
        }.getOrNull() ?: return emptyList()

        return array.mapIndexedNotNull { index, element ->
            val obj = runCatching { element.jsonObject }.getOrNull() ?: return@mapIndexedNotNull null
            val id = obj["id"]?.jsonPrimitive?.contentOrNullSafe() ?: return@mapIndexedNotNull null
            val title = obj["title"]?.jsonPrimitive?.contentOrNullSafe()
                ?: obj["name"]?.jsonPrimitive?.contentOrNullSafe()
                ?: return@mapIndexedNotNull null

            MediaItem(
                id = "$id",
                kind = kind ?: MediaKind.MUSIC,
                title = title,
                subtitle = obj["artist"]?.jsonPrimitive?.contentOrNullSafe()
                    ?: obj["subtitle"]?.jsonPrimitive?.contentOrNullSafe().orEmpty(),
                author = obj["author"]?.jsonPrimitive?.contentOrNullSafe().orEmpty(),
                source = source,
                gradient = fallback[index % fallback.size],
                playUrl = obj["url"]?.jsonPrimitive?.contentOrNullSafe(),
                durationMs = obj["duration"]?.jsonPrimitive?.contentOrNullSafe()?.toLongOrNull() ?: 0L
            )
        }
    }

    private fun kotlinx.serialization.json.JsonPrimitive.contentOrNullSafe(): String? =
        if (this is kotlinx.serialization.json.JsonNull) null else content
}