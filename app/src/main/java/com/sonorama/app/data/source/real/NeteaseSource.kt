package com.sonorama.app.data.source.real

import com.sonorama.app.core.model.AppError
import com.sonorama.app.core.model.LrcParser
import com.sonorama.app.core.model.KaraokeParser
import com.sonorama.app.core.model.Lyric
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.core.model.MediaKind
import com.sonorama.app.core.model.PlaybackInfo
import com.sonorama.app.core.model.SourceInfo
import com.sonorama.app.core.model.SourceResult
import com.sonorama.app.data.source.MediaSourceAdapter
import com.sonorama.app.data.source.timed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 网易云音乐（网页版接口）。
 *
 * 关键点：只保留「免费可播」的歌。
 * 判定方式有两条，命中任一即保留：
 *  1. song/detail 里的 fee 为 0 / 8（免费、免费低音质）；
 *  2. 试听地址 song/media/outer/url 不 302 到 /404。
 * 第二条是最终裁决，所以 resolve 阶段还会再验一次。
 */
class NeteaseSource : MediaSourceAdapter {

    override val info = SourceInfo("netease", "网易云音乐", 0xFFFF3D5E)

    override val kinds = setOf(MediaKind.MUSIC)

    private val host = "https://music.163.com"
    /** 榜单按页切片时每页取多少首（和首页一屏差不多的密度）。 */
    private val PAGE_SIZE = 12
    private val cookie = "os=pc; appver=8.7.01; osver=Microsoft-Windows-10; deviceId=sonorama"

    override suspend fun search(query: String): SourceResult<List<MediaItem>> =
        withContext(Dispatchers.IO) {
            timed {
                val url = "$host/api/search/get/web?s=${Remote.enc(query)}&type=1&limit=30&offset=0"
                val root = Remote.get(url, referer = "$host/", cookie = cookie).asJsonObject()
                val songs = root.obj("result").arr("songs")
                if (songs.isEmpty()) return@timed emptyList()
                enrich(
                    songs.mapNotNull { row ->
                        val id = row.str("id").ifBlank { row.num("id").toString() }
                        if (id.isBlank() || id == "0") null else id to row
                    }
                )
            }
        }

    /**
     * 首页：热歌榜（榜单 id 固定，不需要登录）。
     * 榜单一次性返回 200 条，按页切片：这样「滑到底自动加载」拿到的是榜单里真正不同的歌，
     * 而不是每次重复同一个开头（也不能本地编数据）。
     */
    override suspend fun feed(kind: MediaKind, page: Int): SourceResult<List<MediaItem>> =
        withContext(Dispatchers.IO) {
            timed {
                val url = "$host/api/v6/playlist/detail?id=3778678&n=1000&s=8"
                val root = Remote.get(url, referer = "$host/", cookie = cookie).asJsonObject()
                val all = root.obj("playlist").arr("tracks")
                val slice = all.drop(page * PAGE_SIZE).take(PAGE_SIZE)
                if (slice.isEmpty()) return@timed emptyList()
                enrich(slice.mapNotNull { row ->
                    val id = row.str("id").ifBlank { row.num("id").toString() }
                    if (id.isBlank() || id == "0") null else id to row
                })
            }
        }

    /** 一条歌 → 一个直接能播的 mp3 地址（这是 outer 接口自己 302 过去的真实 CDN）。 */
    override suspend fun resolve(item: MediaItem): SourceResult<PlaybackInfo> =
        withContext(Dispatchers.IO) {
            val id = item.id.removePrefix("netease:")
            val url = "$host/song/media/outer/url?id=$id.mp3"
            val check = runCatching { Remote.head(url, referer = "$host/", cookie = cookie) }.getOrNull()
            when {
                check == null -> SourceResult.Failure(AppError.Unknown("试听地址不可用"))
                check.contains("404") -> SourceResult.Failure(AppError.Unknown("该曲目需会员，无法免费播放"))
                else -> SourceResult.Success(
                    PlaybackInfo(
                        itemId = item.id,
                        url = url,
                        mimeType = "audio/mpeg",
                        // outer 接口只有这一档，设置里选更高也不会变，如实标出来
                        quality = "标准音质"
                    )
                )
            }
        }

    /**
     * 歌词：`/api/song/lyric` 同时给原文和译文，未登录也能拿到。
     * 纯音乐（没有 lrc）返回 null，界面会提示「纯音乐」而不是空屏。
     */
    override suspend fun lyric(item: MediaItem): Lyric? = withContext(Dispatchers.IO) {
        val id = item.id.removePrefix("netease:")
        val root = runCatching {
            Remote.get(
                "$host/api/song/lyric?id=$id&lv=-1&kv=-1&tv=-1&yv=-1&ytv=-1&yrv=-1",
                referer = "$host/", cookie = cookie
            ).asJsonObject()
        }.getOrNull() ?: return@withContext null
        val raw = root.obj("lrc").str("lyric")
        if (raw.isBlank()) return@withContext null
        val trans = root.obj("tlyric").str("lyric")
        var lines = LrcParser.parse(raw, trans)
        if (lines.isEmpty()) return@withContext null
        // 逐字：网易云把字级时间放在 yrc / klyric 里，接口给就给，不给就老实按逐行显示
        val karaokeRaw = root.obj("yrc").str("lyric").ifBlank { root.obj("klyric").str("lyric") }
        if (karaokeRaw.isNotBlank()) {
            lines = KaraokeParser.attach(lines, KaraokeParser.parse(karaokeRaw))
        }
        Lyric(lines = lines, provider = "网易云音乐")
    }

    override suspend fun healthCheck(): SourceResult<Unit> = withContext(Dispatchers.IO) {        timed {
            Remote.get("$host/api/search/get/web?s=test&type=1&limit=1", referer = "$host/", cookie = cookie)
            Unit
        }
    }

    /**
     * 搜索/榜单只给基础字段，封面、时长、是否免费都在 song/detail 里，
     * 所以统一再打一次批量详情接口（一次最多 30 个 id）。
     */
    private fun enrich(pairs: List<Pair<String, kotlinx.serialization.json.JsonObject>>): List<MediaItem> {
        if (pairs.isEmpty()) return emptyList()
        val ids = pairs.map { it.first }
        val detail = runCatching {
            val url = "$host/api/song/detail?ids=[${ids.joinToString(",")}]"
            Remote.get(url, referer = "$host/", cookie = cookie).asJsonObject()
        }.getOrNull()

        val byId = detail.arr("songs").associateBy { it.str("id").ifBlank { it.num("id").toString() } }

        return pairs.mapNotNull { (id, row) ->
            val d = byId[id]
            val fee = d?.num("fee") ?: row.num("fee")
            // fee: 0 免费 / 8 免费低音质 / 1 会员 / 4 付费专辑
            val free = fee == 0L || fee == 8L
            if (!free) return@mapNotNull null

            val name = d?.str("name").takeUnless { it.isNullOrBlank() } ?: row.str("name")
            if (name.isBlank()) return@mapNotNull null
            val artists = (d ?: row).arr("artists").joinToString("/") { it.str("name") }
            val album = (d ?: row).obj("album")
            val duration = d?.num("duration") ?: row.num("duration")
            val cover = album.str("picUrl").ifBlank { null }

            MediaItem(
                id = "netease:$id",
                kind = MediaKind.MUSIC,
                title = name,
                subtitle = album.str("name").ifBlank { artists },
                author = artists.ifBlank { "网易云音乐" },
                source = info,
                gradient = gradientOf(name),
                playUrl = "$host/song/media/outer/url?id=$id.mp3",
                durationMs = duration,
                badge = if (free) "免费" else null,
                coverUrl = cover?.replace("http://", "https://"),
                dedupeKey = "$name|${artists.take(6)}|$duration"
            )
        }
    }
}
