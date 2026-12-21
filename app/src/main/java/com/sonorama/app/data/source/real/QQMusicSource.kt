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
import com.sonorama.app.data.local.AudioQuality
import com.sonorama.app.data.local.Settings
import com.sonorama.app.data.source.MediaSourceAdapter
import com.sonorama.app.data.source.timed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * QQ 音乐（网页版接口）。
 *
 * 搜索走老 cgi，取流走 musicu 的 UrlGetVkey：
 *  - purl 非空 → 匿名也能拿到的免费/试听流，直接拼 sip 就能播；
 *  - purl 为空、result=104003 → 会员专享，这里直接丢弃。
 * 因为「拿不到 purl」只有真正取流时才知道，所以列表里先标「会员」，播放时再兜底提示。
 */
class QQMusicSource : MediaSourceAdapter {

    override val info = SourceInfo("qqmusic", "QQ音乐", 0xFF3ED598)

    override val kinds = setOf(MediaKind.MUSIC)

    private val referer = "https://y.qq.com/"

    override suspend fun search(query: String): SourceResult<List<MediaItem>> =
        withContext(Dispatchers.IO) {
            timed {
                mapSongs(searchRaw(query).arr("item_song"))
            }
        }

    /**
     * 旧的 client_search_cp 现在经常整站 500，改用 musicu 的移动端搜索
     * （DoSearchForQQMusicMobile），歌曲列表在 req_0.data.body.item_song。
     */
    private fun searchRaw(query: String): kotlinx.serialization.json.JsonObject {
        val safe = query.replace("\\", "\\\\").replace("\"", "\\\"")
        val payload = """{"req_0":{"module":"music.search.SearchCgiService","method":"DoSearchForQQMusicMobile","param":{"query":"$safe","num_per_page":30,"page_num":1,"search_type":0}},"comm":{"ct":11,"cv":0,"uin":0,"format":"json"}}"""
        val text = Remote.postJson("https://u.y.qq.com/cgi-bin/musicu.fcg", payload, referer)
        val json = text.asJsonObject()
        if (json.num("code") != 0L) throw IllegalStateException("QQ音乐搜索失败")
        return json.obj("req_0")?.obj("data")?.obj("body") ?: throw IllegalStateException("QQ音乐搜索失败")
    }

    /** 首页：热歌榜（topid=26，不需要登录）。 */
    override suspend fun feed(kind: MediaKind, page: Int): SourceResult<List<MediaItem>> =
        withContext(Dispatchers.IO) {
            timed {
                val url = "https://c.y.qq.com/v8/fcg-bin/fcg_v8_toplist_cp.fcg" +
                    "?topid=26&format=json&page=detail&type=top&song_begin=${page * 20}&song_num=20&uin=0&needNewCode=1&platform=yqq.json"
                val root = Remote.get(url, referer = referer).asJsonObject()
                val rows = root.arr("songlist").mapNotNull { it.obj("data") }
                mapSongs(rows)
            }
        }

    /**
     * 取流：按设置里的音质档去要文件，拿不到就逐级降档。
     * 实测匿名状态下 M500(128k mp3)/C400(m4a) 能拿到 purl，
     * M800(320k mp3)/F000(flac) 返回 result=104003（会员专享），所以降档是常态。
     */
    override suspend fun resolve(item: MediaItem): SourceResult<PlaybackInfo> =
        withContext(Dispatchers.IO) {
            val mid = item.id.removePrefix("qqmusic:")
            val chain = when (Settings.audioQuality) {
                AudioQuality.LOSSLESS -> listOf(FLAC, MP3_320, MP3_128, M4A)
                AudioQuality.HIGH -> listOf(MP3_320, MP3_128, M4A)
                AudioQuality.STANDARD -> listOf(MP3_128, M4A)
                AudioQuality.AUTO -> listOf(FLAC, MP3_320, MP3_128, M4A)
            }
            // 有个别的下架曲目每一档都拿不到，全部试完再报错
            for (file in chain) {
                val (purl, sip) = requestVkey(mid, file)
                if (purl.isBlank()) continue
                val host = sip.ifBlank { "https://ws.stream.qqmusic.qq.com/" }
                return@withContext SourceResult.Success(
                    PlaybackInfo(
                        itemId = item.id,
                        url = host + purl,
                        mimeType = file.mimeType,
                        quality = file.label
                    )
                )
            }
            SourceResult.Failure(
                AppError.Unknown("该曲目需要 QQ 音乐会员，任何档位都拿不到免费流")
            )
        }

    /** 一次 UrlGetVkey：返回 (purl, sip)。purl 为空表示这一档拿不到。 */
    private fun requestVkey(mid: String, file: QqFile): Pair<String, String> {
        val name = "${file.code}$mid$mid.${file.ext}"
        val payload = """{"req_0":{"module":"music.vkey.GetVkey","method":"UrlGetVkey","param":{"guid":"10000",""" +
            """"songmid":["$mid"],"songtype":[0],"uin":"0","loginflag":1,"platform":"20",""" +
            """"filename":["$name"]}},"comm":{"uin":0,"format":"json","ct":24,"cv":0}}"""
        val root = runCatching {
            Remote.postJson("https://u.y.qq.com/cgi-bin/musicu.fcg", payload, referer).asJsonObject()
        }.getOrNull() ?: return "" to ""
        val data = root.obj("req_0").obj("data")
        val purl = data.arr("midurlinfo").firstOrNull()?.str("purl").orEmpty()
        val sip = data.arrRaw("sip")?.firstOrNull()?.toString()?.trim('"').orEmpty()
        return purl to sip
    }

    private data class QqFile(val code: String, val ext: String, val label: String) {
        val mimeType: String get() = if (ext == "flac") "audio/flac" else if (ext == "m4a") "audio/mp4" else "audio/mpeg"
    }

    private companion object {
        val FLAC = QqFile("F000", "flac", "无损 FLAC")
        val MP3_320 = QqFile("M800", "mp3", "320k MP3")
        val MP3_128 = QqFile("M500", "mp3", "128k MP3")
        val M4A = QqFile("C400", "m4a", "AAC")
    }

    /**
     * 歌词：PlayLyricInfo 返回的是 base64 的 LRC（trans 是译文），
     * 匿名也能拿到；拿不到就返回 null。
     */
    override suspend fun lyric(item: MediaItem): Lyric? = withContext(Dispatchers.IO) {
        val mid = item.id.removePrefix("qqmusic:")
        val payload = """{"req_1":{"module":"music.musichallSong.PlayLyricInfo","method":"GetPlayLyricInfo",""" +
            """"param":{"songMID":"$mid","songID":0,"format":6}},"comm":{"ct":11,"cv":0,"format":"json"}}"""
        val root = runCatching {
            Remote.postJson("https://u.y.qq.com/cgi-bin/musicu.fcg", payload, referer).asJsonObject()
        }.getOrNull() ?: return@withContext null
        val data = root.obj("req_1").obj("data")
        val raw = decodeLrc(data.str("lyric"))
        if (raw.isBlank()) return@withContext null
        val lines = LrcParser.parse(raw, decodeLrc(data.str("trans")))
        if (lines.isEmpty()) return@withContext null
        // 逐字：QQ 的字级时间在 qrc（base64）里，会员档才常给；给了就贴上，没给就是逐行
        val qrc = decodeLrc(data.str("qrc"))
        val withWords = if (qrc.contains("[")) {
            KaraokeParser.attach(lines, KaraokeParser.parse(qrc))
        } else lines
        Lyric(lines = withWords, provider = "QQ音乐")
    }

    private fun decodeLrc(value: String): String {
        if (value.isBlank()) return ""
        val decoded = runCatching {
            String(android.util.Base64.decode(value, android.util.Base64.NO_WRAP), Charsets.UTF_8)
        }.getOrNull()
        return if (decoded != null && decoded.contains("[")) decoded else value
    }

    override suspend fun healthCheck(): SourceResult<Unit> = withContext(Dispatchers.IO) {
        timed {
            Remote.get("$referer", referer = referer)
            Unit
        }
    }

    private fun mapSongs(rows: List<kotlinx.serialization.json.JsonObject>): List<MediaItem> =
        rows.mapNotNull { row ->
            val mid = row.str("mid").ifBlank { row.str("songmid") }
            val name = row.str("name").ifBlank { row.str("songname") }.ifBlank { row.str("title") }
            if (mid.isBlank() || name.isBlank()) return@mapNotNull null

            val singers = row.arr("singer").joinToString("/") { it.str("name") }
            val album = row.obj("album")
            val albumMid = album.str("mid").ifBlank { album.str("albumMid") }.ifBlank { row.str("albummid") }
            val albumName = album.str("name").ifBlank { row.str("albumname") }
            val interval = row.num("interval").let { if (it in 1..20000) it * 1000 else it }
            val needVip = row.obj("pay").num("pay_play") == 1L

            MediaItem(
                id = "qqmusic:$mid",
                kind = MediaKind.MUSIC,
                title = name,
                subtitle = albumName.ifBlank { singers },
                author = singers.ifBlank { "QQ音乐" },
                source = info,
                gradient = gradientOf(name),
                playUrl = null,
                durationMs = interval,
                badge = if (needVip) "会员" else "免费",
                locked = needVip,
                coverUrl = albumMid.takeIf { it.isNotBlank() }
                    ?.let { "https://y.qq.com/music/photo_new/T002R300x300M000$it.jpg" },
                dedupeKey = "$name|${singers.take(6)}|$interval"
            )
        }
}
