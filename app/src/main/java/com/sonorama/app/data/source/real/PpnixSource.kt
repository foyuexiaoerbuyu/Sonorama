package com.sonorama.app.data.source.real

import com.sonorama.app.core.model.AppError
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.core.model.MediaKind
import com.sonorama.app.core.model.PlaybackInfo
import com.sonorama.app.core.model.SourceInfo
import com.sonorama.app.core.model.SourceResult
import com.sonorama.app.data.source.MediaSourceAdapter
import com.sonorama.app.data.source.timed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * ppnix 影视站直连（HTML 抓取）。
 *
 * 这个站没有 JSON 接口，列表/搜索/详情全是服务端渲染的 HTML，所以适配器做三件事：
 *  1. 用正则把 <li> 卡片里的地址、封面、片名、评分抠出来；
 *  2. 打开详情页，读出內联脚本里的 infoid 和 m3u8 数组（电影是 ["1080P"]，剧集是 ["1","2",...]）；
 *  3. 拼 /info/m3u8/{infoid}/{集}.m3u8 —— 标准 HLS，带 AES-128 加密，ExoPlayer 原生能解。
 */
class PpnixSource : MediaSourceAdapter {

    override val info = SourceInfo("ppnix", "PPnix 影视", 0xFF9B5BFF)

    override val kinds = setOf(MediaKind.MOVIE, MediaKind.SERIES)

    private val host = "https://www.ppnix.com"
    private val referer = "https://www.ppnix.com/cn/"

    /** 详情页解析结果缓存，避免每次切集都重抓一遍。 */
    private val detailCache = ConcurrentHashMap<String, PpnixDetail>()

    override suspend fun search(query: String): SourceResult<List<MediaItem>> =
        withContext(Dispatchers.IO) {
            timed {
                val url = "$host/cn/search/${Remote.enc(query)}--.html"
                val html = runCatching { Remote.get(url, referer) }.getOrDefault("")
                val cards = parseCards(html)
                val movies = cards.filter { it.isMovie }.map { toItem(it, MediaKind.MOVIE) }
                val series = cards.filterNot { it.isMovie }.take(6).map { toItem(it, MediaKind.SERIES) }
                movies + enrich(series)
            }
        }

    override suspend fun feed(kind: MediaKind, page: Int): SourceResult<List<MediaItem>> =
        withContext(Dispatchers.IO) {
            timed {
                val html = Remote.get(if (page == 0) "$host/cn/" else "$host/cn/page/$page.html", referer)
                val cards = parseCards(html)
                if (kind == MediaKind.MOVIE) {
                    cards.filter { it.isMovie }.take(10).map { toItem(it, MediaKind.MOVIE) }
                } else {
                    enrich(cards.filterNot { it.isMovie }.take(6).map { toItem(it, MediaKind.SERIES) })
                }
            }
        }

    override suspend fun resolve(item: MediaItem): SourceResult<PlaybackInfo> = resolve(item, 1)

    /**
     * 补集数：从「收藏 / 历史」还原的条目只有快照里的元数据，
     * 老记录没存集数时回详情页读一次，避免详情页把整部剧显示成「单片」。
     */
    override suspend fun enrich(item: MediaItem): MediaItem? = withContext(Dispatchers.IO) {
        val parts = item.id.removePrefix("ppnix:").split(':')
        if (parts.size < 2) return@withContext null
        val isMovie = parts[0] == "movie"
        val d = detail(parts[1], isMovie) ?: return@withContext null
        item.copy(
            title = d.title.ifBlank { item.title },
            episodeCount = if (d.isMovie) 1 else d.tokens.size,
            coverUrl = item.coverUrl ?: d.poster
        )
    }

    override suspend fun resolve(item: MediaItem, episode: Int): SourceResult<PlaybackInfo> =
        withContext(Dispatchers.IO) {
            val parts = item.id.removePrefix("ppnix:").split(':')
            val isMovie = parts.getOrNull(0) == "movie"
            val infoid = parts.getOrNull(1) ?: parts.getOrNull(0) ?: ""
            val detail = detail(infoid, isMovie) ?: return@withContext SourceResult.Failure(AppError.NotFound)
            val token = detail.tokenFor(if (isMovie) MediaKind.MOVIE else MediaKind.SERIES, episode)
                ?: return@withContext SourceResult.Failure(AppError.NotFound)
            // 原站是 AES 加密的 HLS 且密钥格式不标准，交给本地代理重写再播
            val url = PpnixProxy.localPlaylistUrl("$host/info/m3u8/$infoid/$token.m3u8")
            SourceResult.Success(
                PlaybackInfo(
                    itemId = item.id,
                    url = url,
                    mimeType = "application/x-mpegURL",
                    quality = if (token.contains("P")) token else "第${episode}集"
                )
            )
        }

    override suspend fun healthCheck(): SourceResult<Unit> = withContext(Dispatchers.IO) {
        timed {
            Remote.get("$host/cn/", referer)
            Unit
        }
    }

    // ---------- 详情 ----------

    private fun detail(infoid: String, isMovie: Boolean): PpnixDetail? {
        val key = (if (isMovie) "movie:" else "tv:") + infoid
        detailCache[key]?.let { return it }
        // 电影在 /cn/movie/、剧集在 /cn/tv/，走错路径会拿到「单片」的错误集数
        val path = if (isMovie) "movie" else "tv"
        val html = runCatching { Remote.get("$host/cn/$path/$infoid.html", referer) }.getOrDefault("")
        if (html.isBlank()) return null
        val parsed = parseDetail(infoid, html) ?: return null
        detailCache[key] = parsed
        return parsed
    }

    private fun parseDetail(infoid: String, html: String): PpnixDetail? {
        val tokens = Regex("""m3u8\s*=\s*\[([^\]]*)]""").find(html)?.groupValues?.get(1)
            ?.split(',')
            ?.map { it.trim().trim('\'', '"') }
            ?.filter { it.isNotBlank() }
            ?: return null
        if (tokens.isEmpty()) return null
        val isMovie = tokens.first().contains("P", true) || tokens.size == 1
        val title = Regex("""<h1[^>]*>([\s\S]*?)</h1>""").find(html)?.groupValues?.get(1)
            ?.replace(Regex("<[^>]+>"), "")
            ?.replace(Regex("""\s*\(\d{4}\)\s*\d*\s*"""), "")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: Regex("""<title>(.*?)</title>""").find(html)?.groupValues?.get(1)
                ?.substringBefore("-")?.trim().orEmpty()
        val poster = (Regex("""<meta[^>]+property="og:image"[^>]+content="([^"]+)"""")
            .find(html)?.groupValues?.get(1)
            ?: Regex("""<img[^>]+src="([^"]+\.(?:jpg|jpeg|png|webp))"""").find(html)?.groupValues?.get(1))
            ?.let { raw ->
                when {
                    raw.startsWith("//") -> "https:$raw"
                    raw.startsWith("/") -> host + raw
                    else -> raw
                }
            }
            // og:image 有时给的是站内 logo，当作没有封面，别把灰块换成站标
            ?.takeIf { !it.contains("logo", true) }
        return PpnixDetail(infoid, title, poster, tokens, isMovie)
    }

    /** 补集数：详情页才知道剧集有多少集，只对少量条目补，避免列表接口被拖慢。 */
    private suspend fun enrich(items: List<MediaItem>): List<MediaItem> = coroutineScope {
        items.map { item ->
            async(Dispatchers.IO) {
                val parts = item.id.removePrefix("ppnix:").split(':')
                val isMovie = parts.getOrNull(0) == "movie"
                val infoid = parts.getOrNull(1) ?: ""
                val d = detail(infoid, isMovie)
                if (d == null) item
                else item.copy(
                    title = d.title.ifBlank { item.title },
                    episodeCount = if (d.isMovie) 1 else d.tokens.size,
                    coverUrl = item.coverUrl ?: d.poster
                )
            }
        }.awaitAll()
    }

    // ---------- 列表 HTML ----------

    private data class Card(
        val infoid: String,
        val href: String,
        val isMovie: Boolean,
        val title: String,
        val poster: String?,
        val rate: String
    )

    private fun parseCards(html: String): List<Card> {
        if (html.isBlank()) return emptyList()
        return Regex("""<li>\s*([\s\S]*?)</li>""").findAll(html).mapNotNull { m ->
            val block = m.groupValues[1]
            // 首页给的是绝对路径 /cn/movie/123.html，列表第 2 页起给的是相对路径 /movie/123.html，
            // 两种都要认，否则第二页永远解析出 0 条，滑到底就只能判定「到底了」。
            val href = Regex("""href="(?:/cn)?/(movie|tv)/(\d+)\.html"""").find(block) ?: return@mapNotNull null
            val isMovie = href.groupValues[1] == "movie"
            val infoid = href.groupValues[2]
            val path = "/cn/" + href.groupValues[1] + "/" + infoid + ".html"
            val poster = Regex("""src="([^"]+)"""").find(block)?.groupValues?.get(1)
                ?.let { if (it.startsWith("//")) "https:$it" else it }
            val title = Regex("""alt="([^"]*)"""").find(block)?.groupValues?.get(1)?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: Regex("""<h2[^>]*>[\s\S]*?<a[^>]*>([\s\S]*?)</a>""").find(block)?.groupValues?.get(1)
                    ?.replace(Regex("<[^>]+>"), "")?.trim()
                    ?: return@mapNotNull null
            val rate = Regex("""class="rate"[^>]*>([^<]*)<""").find(block)?.groupValues?.get(1)?.trim().orEmpty()
            Card(infoid, path, isMovie, title, poster, rate)
        }.distinctBy { it.infoid }.toList()
    }

    private fun toItem(card: Card, kind: MediaKind): MediaItem = MediaItem(
        // id 里带上 movie/tv：详情页和 m3u8 都在不同路径下，合并成一个 id 后就没法回查了
        id = "ppnix:" + (if (card.isMovie) "movie" else "tv") + ":" + card.infoid,
        kind = kind,
        title = card.title,
        subtitle = if (kind == MediaKind.SERIES) "剧集" else "电影",
        author = "PPNix",
        source = info,
        gradient = gradientOf(card.title),
        durationMs = 0L,
        score = card.rate.takeIf { it.isNotBlank() && it != "0" },
        episodeCount = if (kind == MediaKind.MOVIE) 1 else 0,
        coverUrl = card.poster,
        dedupeKey = "ppnix|${card.title}"
    )

    private data class PpnixDetail(
        val infoid: String,
        val title: String,
        val poster: String?,
        val tokens: List<String>,
        val isMovie: Boolean
    ) {
        /** 电影只有一档清晰度；剧集是 1..N 的集号。 */
        fun tokenFor(kind: MediaKind, episode: Int): String? {
            if (isMovie || kind == MediaKind.MOVIE) return tokens.firstOrNull()
            tokens.firstOrNull { it == episode.toString() }?.let { return it }
            return tokens.getOrNull((episode - 1).coerceAtLeast(0))
        }
    }
}
