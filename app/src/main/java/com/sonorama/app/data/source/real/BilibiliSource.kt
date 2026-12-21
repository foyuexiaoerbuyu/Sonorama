package com.sonorama.app.data.source.real

import com.sonorama.app.core.model.AppError
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.core.model.MediaKind
import com.sonorama.app.core.model.PlaybackInfo
import com.sonorama.app.core.model.SourceInfo
import com.sonorama.app.core.model.SourceResult
import com.sonorama.app.data.local.AudioQuality
import com.sonorama.app.data.local.Settings
import com.sonorama.app.data.source.MediaSourceAdapter
import com.sonorama.app.data.source.timed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject

/**
 * B 站直连。
 *
 * 同一个接口既能当音乐源（只要 dash 里的纯音频轨），也能当视频源（durl 是音画合一的 mp4）：
 *  - 音乐：fnval=16 → dash.audio 里取码率最高的一条，纯音频流，播起来和音乐 App 一样；
 *  - 视频：fnval=1 + qn=64 → durl 单文件，带声音，最省事。
 * 注意：B 站的流有防盗链，播放器必须带 Referer: https://www.bilibili.com/ 。
 */
private object BiliApi {

    const val REFERER = "https://www.bilibili.com/"
    private const val UA_HOST = "https://api.bilibili.com"

    /** 游客 Cookie 预热：拿到 buvid3 之后，接口才不容易被 412 风控挡掉。 */
    @Volatile
    private var warmed = false

    @Synchronized
    private fun warmUp() {
        if (warmed) return
        runCatching { Remote.get("https://www.bilibili.com/", REFERER) }
        warmed = true
    }

    /** 搜索去重缓存：音乐和视频两个适配器会同时查同一个词，没必要打两次。 */
    private val searchCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<JsonObject>>>()

    fun search(query: String, limit: Int = 20): List<JsonObject> {
        val key = "$query|$limit"
        val cached = searchCache[key]
        if (cached != null && System.currentTimeMillis() - cached.first < 15_000L) return cached.second
        val rows = call("$UA_HOST/x/web-interface/search/type?search_type=video" +
            "&keyword=${Remote.enc(query)}&page=1&page_size=$limit").obj("data").arr("result")
        searchCache[key] = System.currentTimeMillis() to rows
        return rows
    }

    fun ranking(rid: Int, limit: Int = 15): List<JsonObject> {
        val url = "$UA_HOST/x/web-interface/ranking/v2?rid=$rid&type=all"
        return call(url).obj("data").arr("list").take(limit)
    }

    /** 综合热门，支持翻页（热榜接口不翻页，短视频流往下刷要靠这个）。 */
    fun popular(page: Int, ps: Int = 20): List<JsonObject> {
        val url = "$UA_HOST/x/web-interface/popular?pn=${page + 1}&ps=$ps"
        return call(url).obj("data").arr("list")
    }

    fun view(bvid: String): JsonObject? {
        val root = call("$UA_HOST/x/web-interface/view?bvid=$bvid")
        return root.obj("data")
    }

    /**
     * 纯音频流（音乐模式），按设置里的音质档选轨。
     * dash.audio 的 id 是固定档位：30216(64k) / 30232(132k) / 30280(192k)，
     * 拿不到想要的档位就退回最接近的那条，并把实际码率报给界面。
     */
    fun audioStream(bvid: String, cid: Long, quality: AudioQuality): Pair<String, String>? {
        val url = "$UA_HOST/x/player/playurl?bvid=$bvid&cid=$cid&fnval=16&fnver=0&fourk=1"
        val audios = call(url).obj("data").obj("dash").arr("audio")
        if (audios.isEmpty()) return null
        val wantId = when (quality) {
            AudioQuality.STANDARD -> 30216L
            AudioQuality.HIGH -> 30232L
            AudioQuality.LOSSLESS, AudioQuality.AUTO -> 30280L
        }
        val picked = audios.minByOrNull { kotlin.math.abs(it.num("id") - wantId) } ?: return null
        val stream = picked.str("baseUrl").ifBlank { null } ?: return null
        val kbps = picked.num("bandwidth") / 1000
        return stream to "$kbps kbps"
    }

    /**
     * 音画合一（视频模式）。[qn] 80=1080P / 64=720P / 32=480P / 16=360P。
     * 返回 (播放地址, 实际给到的 qn)：B 站会把未登录的高清请求自动降级，
     * 所以界面上要显示「实际档位」而不是「请求档位」。
     */
    fun videoStream(bvid: String, cid: Long, qn: Int = 64): Pair<String, Long>? {
        val url = "$UA_HOST/x/player/playurl?bvid=$bvid&cid=$cid&qn=$qn&fnval=1&fnver=0&fourk=0"
        val data = call(url).obj("data")
        val actual = data?.num("quality") ?: 0L
        val playable = data?.arr("durl")?.firstOrNull()?.str("url")?.ifBlank { null }
            ?: data?.obj("dash")?.arr("video")?.maxByOrNull { it.num("bandwidth") }?.str("baseUrl")
        return playable?.let { it to actual }
    }

    /**
     * 统一出口：先预热 Cookie，遇到 412（风控）就重新预热再试一次。
     * B 站时不时抽风一下，一次重试能挡掉绝大多数偶发失败。
     */
    private fun call(url: String): kotlinx.serialization.json.JsonObject {
        warmUp()
        repeat(2) { attempt ->
            val body = runCatching { Remote.get(url, REFERER) }.getOrNull()
            val json = body?.asJsonObject()
            val code = json?.num("code") ?: -1L
            if (json != null && code == 0L) return json
            if (code == -412L || json == null) {
                warmed = false
                warmUp()
            }
            if (attempt == 1) {
                if (json == null) throw IllegalStateException("B站接口不可用")
            }
        }
        return kotlinx.serialization.json.JsonObject(emptyMap())
    }

    fun cleanTitle(raw: String): String = raw
        .replace(Regex("<[^>]+>"), "")
        .replace("&quot;", "\"")
        .replace("&amp;", "&")
        .replace("&#39;", "'")
        .trim()

    fun cover(pic: String): String? = when {
        pic.isBlank() -> null
        pic.startsWith("//") -> "https:$pic"
        pic.startsWith("http://") -> pic.replace("http://", "https://")
        else -> pic
    }
}

/** B 站 · 音乐（只取音频轨，进音乐队列）。 */
class BilibiliMusicSource : MediaSourceAdapter {

    override val info = SourceInfo("bili-music", "B站音乐", 0xFF00AEEC)

    override val kinds = setOf(MediaKind.MUSIC)

    override suspend fun search(query: String): SourceResult<List<MediaItem>> =
        withContext(Dispatchers.IO) {
            timed {
                BiliApi.search(query, 20).mapNotNull { row ->
                    val bvid = row.str("bvid")
                    val title = BiliApi.cleanTitle(row.str("title"))
                    if (bvid.isBlank() || title.isBlank()) return@mapNotNull null
                    MediaItem(
                        id = "bili:$bvid",
                        kind = MediaKind.MUSIC,
                        title = title,
                        subtitle = row.str("author"),
                        author = row.str("author").ifBlank { "B站" },
                        source = info,
                        gradient = gradientOf(title),
                        playUrl = null,
                        durationMs = parseClock(row.str("duration")),
                        badge = "音乐",
                        coverUrl = BiliApi.cover(row.str("pic")),
                        likes = row.num("play").takeIf { it > 0 }?.let { "▶ ${fmtWan(it)}" } ?: "",
                        dedupeKey = "bili-music|$title"
                    )
                }
            }
        }

    /** 音乐区排行（rid=3）。排行接口没有翻页参数，第二页起就如实返回空，让聚合层判定到底。 */
    override suspend fun feed(kind: MediaKind, page: Int): SourceResult<List<MediaItem>> =
        withContext(Dispatchers.IO) {
            if (page > 0) return@withContext SourceResult.Success(emptyList())
            timed { feedItems() }
        }

    private fun feedItems(): List<MediaItem> = BiliApi.ranking(3, 15).mapNotNull { row ->
        val bvid = row.str("bvid")
        val title = BiliApi.cleanTitle(row.str("title"))
        if (bvid.isBlank() || title.isBlank()) return@mapNotNull null
        MediaItem(
            id = "bili:$bvid",
            kind = MediaKind.MUSIC,
            title = title,
            subtitle = row.obj("owner").str("name"),
            author = row.obj("owner").str("name").ifBlank { "B站" },
            source = info,
            gradient = gradientOf(title),
            durationMs = row.num("duration") * 1000,
            badge = "热榜",
            coverUrl = BiliApi.cover(row.str("pic")),
            likes = "▶ ${fmtWan(row.obj("stat").num("view"))}",
            dedupeKey = "bili-music|$title"
        )
    }

    override suspend fun resolve(item: MediaItem): SourceResult<PlaybackInfo> =
        withContext(Dispatchers.IO) {
            val bvid = item.id.removePrefix("bili:")
            val data = BiliApi.view(bvid)
                ?: return@withContext SourceResult.Failure(AppError.NotFound)
            if (data.num("state") != 0L && data.num("state") != -6L) {
                // state 非 0 多半是稿件被删/分区限制
            }
            val cid = data.num("cid")
            if (cid <= 0L) return@withContext SourceResult.Failure(AppError.NotFound)
            val stream = BiliApi.audioStream(bvid, cid, Settings.audioQuality)
            val url = stream?.first ?: BiliApi.videoStream(bvid, cid)?.first
            if (url.isNullOrBlank()) return@withContext SourceResult.Failure(AppError.Unknown("B站未给出音频流"))
            SourceResult.Success(
                PlaybackInfo(
                    itemId = item.id,
                    url = url,
                    mimeType = "audio/mp4",
                    // 实际拿到的码率，不是「设置里选了什么」
                    quality = stream?.second ?: "音画合一"
                )
            )
        }

    override suspend fun healthCheck(): SourceResult<Unit> = withContext(Dispatchers.IO) {
        timed {
            BiliApi.search("音乐", 1)
            Unit
        }
    }
}

/** B 站 · 视频（音画合一，进短视频/放映队列）。 */
class BilibiliVideoSource : MediaSourceAdapter {

    override val info = SourceInfo("bili-video", "B站视频", 0xFFFB7299)

    override val kinds = setOf(MediaKind.SHORT_VIDEO)

    override suspend fun search(query: String): SourceResult<List<MediaItem>> =
        withContext(Dispatchers.IO) {
            timed { BiliApi.search(query, 20).mapNotNull { toItem(it, "搜索") } }
        }

    override suspend fun feed(kind: MediaKind, page: Int): SourceResult<List<MediaItem>> =
        withContext(Dispatchers.IO) {
            // 短视频流用「综合热门」而不是热榜：热榜接口不给翻页，刷两屏就到底了
            timed { BiliApi.popular(page, 20).mapNotNull { toItem(it, "热门") } }
        }

    private fun toItem(row: JsonObject, badge: String): MediaItem? {
        val bvid = row.str("bvid")
        val title = BiliApi.cleanTitle(row.str("title"))
        if (bvid.isBlank() || title.isBlank()) return null
        val owner = row.obj("owner").str("name").ifBlank { row.str("author") }
        return MediaItem(
            id = "bili:$bvid",
            kind = MediaKind.SHORT_VIDEO,
            title = title,
            subtitle = owner,
            author = owner.ifBlank { "B站" },
            source = info,
            gradient = gradientOf(title),
            durationMs = row.num("duration").let { if (it > 86_400) it else it * 1000 },
            badge = badge,
            coverUrl = BiliApi.cover(row.str("pic")),
            likes = "▶ ${fmtWan(row.obj("stat").num("view"))}",
            comments = "${row.obj("stat").num("danmaku")}",
            dedupeKey = "bili-video|$title"
        )
    }

    override suspend fun resolve(item: MediaItem): SourceResult<PlaybackInfo> =
        withContext(Dispatchers.IO) {
            val bvid = item.id.removePrefix("bili:")
            val data = BiliApi.view(bvid)
                ?: return@withContext SourceResult.Failure(AppError.NotFound)
            val cid = data.num("cid")
            if (cid <= 0L) return@withContext SourceResult.Failure(AppError.NotFound)
            val stream = BiliApi.videoStream(bvid, cid)
            val url = stream?.first
            if (url.isNullOrBlank()) return@withContext SourceResult.Failure(AppError.Unknown("B站未给出视频流"))
            SourceResult.Success(
                PlaybackInfo(
                    itemId = item.id,
                    url = url,
                    mimeType = "video/mp4",
                    quality = qnLabel(stream.second)
                )
            )
        }

    override suspend fun resolve(item: MediaItem, episode: Int, qualityQn: Int?): SourceResult<PlaybackInfo> =
        withContext(Dispatchers.IO) {
            val bvid = item.id.removePrefix("bili:")
            val data = BiliApi.view(bvid)
                ?: return@withContext SourceResult.Failure(AppError.NotFound)
            val cid = data.num("cid")
            if (cid <= 0L) return@withContext SourceResult.Failure(AppError.NotFound)
            val qn = qualityQn ?: 64
            val stream = BiliApi.videoStream(bvid, cid, qn)
            val url = stream?.first
            if (url.isNullOrBlank()) return@withContext SourceResult.Failure(AppError.Unknown("B站未给出视频流"))
            SourceResult.Success(
                PlaybackInfo(
                    itemId = item.id,
                    url = url,
                    mimeType = "video/mp4",
                    // 用接口回的真实 qn，避免请求 1080P 却被降级成 720P 还标 1080P
                    quality = qnLabel(stream.second)
                )
            )
        }

    /** B 站 qn → 界面文案。 */
    private fun qnLabel(qn: Long): String = when (qn) {
        80L -> "1080P"
        64L -> "720P"
        32L -> "480P"
        16L -> "360P"
        6L -> "240P"
        else -> if (qn > 0) "${qn}P" else "未知"
    }

    override suspend fun healthCheck(): SourceResult<Unit> = withContext(Dispatchers.IO) {
        timed {
            BiliApi.ranking(0, 3)
            Unit
        }
    }
}

internal fun fmtWan(value: Long): String = when {
    value >= 100_000_000 -> "%.1f亿".format(value / 100_000_000.0)
    value >= 10_000 -> "%.1f万".format(value / 10_000.0)
    value <= 0 -> "0"
    else -> value.toString()
}
