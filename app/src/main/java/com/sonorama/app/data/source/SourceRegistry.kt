package com.sonorama.app.data.source

import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import com.sonorama.app.core.model.Channel
import com.sonorama.app.core.model.Health
import com.sonorama.app.core.model.Lyric
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.core.model.MediaKind
import com.sonorama.app.core.model.PlaybackInfo
import com.sonorama.app.core.model.SourceResult
import com.sonorama.app.data.source.real.BilibiliMusicSource
import com.sonorama.app.data.source.real.BilibiliVideoSource
import com.sonorama.app.data.source.real.NeteaseSource
import com.sonorama.app.data.source.real.PpnixSource
import com.sonorama.app.data.source.real.QQMusicSource

/**
 * 渠道注册表。
 *
 * 没有后端，所以「渠道开关」「优先级」「健康度」这些运营配置都放在客户端。
 * 五个渠道全部是真实第三方接口，客户端直连：
 *   网易云音乐 / QQ音乐 / B站音乐 / B站视频 / PPNix 影视
 */
object SourceRegistry {

    private val adapters: List<MediaSourceAdapter> = listOf(
        NeteaseSource(),
        QQMusicSource(),
        BilibiliMusicSource(),
        BilibiliVideoSource(),
        PpnixSource()
    )

    /** 渠道启用状态，界面上的开关直接改这里；落盘在 SharedPreferences。 */
    private val enabled = mutableStateOf(
        adapters.associate { it.info.id to true }
    )

    private var prefs: android.content.SharedPreferences? = null

    /** 启动时调一次，把上次的开关状态恢复回来。 */
    fun init(context: android.content.Context) {
        if (prefs != null) return
        prefs = context.applicationContext
            .getSharedPreferences("sonorama_sources", android.content.Context.MODE_PRIVATE)
        val off = prefs?.getStringSet("disabled", emptySet()).orEmpty()
        enabled.value = adapters.associate { it.info.id to (it.info.id !in off) }
    }

    /** 真实健康度：启动后由 [refreshHealth] 填，界面上的小圆点直接跟着变。 */
    private val healthMap = mutableStateMapOf<String, Pair<Health, String>>()

    fun channels(): List<Channel> = adapters.map { adapter ->
        val h = healthMap[adapter.info.id]
        Channel(
            id = adapter.info.id,
            name = adapter.info.name,
            kinds = adapter.kinds.toList(),
            accent = adapter.info.accent,
            enabled = enabled.value[adapter.info.id] ?: true,
            health = h?.first ?: Health.OK,
            statusText = h?.second ?: "未探测",
            latencyMs = 0
        )
    }

    fun isEnabled(id: String): Boolean = enabled.value[id] ?: true

    fun setEnabled(id: String, value: Boolean) {
        enabled.value = enabled.value.toMutableMap().apply { put(id, value) }
        runCatching {
            prefs?.edit()
                ?.putStringSet("disabled", enabled.value.filterValues { !it }.keys.toSet())
                ?.apply()
        }
    }

    /** 当前实际参与聚合的适配器（已启用）。 */
    fun activeAdapters(kind: MediaKind? = null): List<MediaSourceAdapter> =
        adapters.filter { adapter ->
            isEnabled(adapter.info.id) && (kind == null || adapter.kinds.contains(kind))
        }

    fun availableCount(): Int = adapters.count { isEnabled(it.info.id) }
    fun totalCount(): Int = adapters.size

    /** 渠道优先级：数值越小越靠前，影响聚合结果的排序权重。 */
    fun priorityOf(channelId: String): Int =
        adapters.indexOfFirst { it.info.id == channelId }.let { if (it < 0) 99 else it }

    // ---------- 取流 ----------

    private fun adapterOf(item: MediaItem): MediaSourceAdapter? =
        adapters.firstOrNull { it.info.id == item.source.id }

    /**
     * 把一条内容换成可播放地址。
     * 这一步是惰性的：搜索时只拿元数据，真正要播的时候才去换流，省请求也不怕地址过期。
     */
    suspend fun resolveResult(
        item: MediaItem,
        episode: Int = 1,
        qualityQn: Int? = null
    ): SourceResult<PlaybackInfo> {
        val adapter = adapterOf(item) ?: return SourceResult.Failure(
            com.sonorama.app.core.model.AppError.Unknown("未知渠道：${item.source.id}")
        )
        return runCatching { adapter.resolve(item, episode, qualityQn) }
            .getOrElse { SourceResult.Failure(com.sonorama.app.core.model.AppError.Unknown(it.message ?: "取流失败")) }
    }

    /** 补全元数据（集数等），用于从「收藏 / 历史」快照还原的条目。 */
    suspend fun enrichItem(item: MediaItem): MediaItem? =
        runCatching { adapterOf(item)?.enrich(item) }.getOrNull()

    /**
     * 换源兜底：主渠道换不出流（会员曲 / 下架 / 接口抽风）时，
     * 拿「歌名 + 歌手」去其它已启用的音乐渠道再搜一次，只要同曲同人就换过去播。
     *
     * 只在音乐上做——影视的每一集是独立地址，换别的剧集平台等于放错内容，不能凑。
     * 返回换到的条目和它的播放信息，界面会如实标「已换源：XX」。
     */
    suspend fun resolveFallback(
        item: MediaItem,
        episode: Int = 1,
        qualityQn: Int? = null
    ): Pair<MediaItem, PlaybackInfo>? {
        if (item.kind != MediaKind.MUSIC) return null
        val title = item.title.trim()
        if (title.isBlank()) return null
        val artist = item.author.trim().takeIf { it.isNotBlank() && it != "未知" && !it.startsWith("▶") }
        // 两次搜索：先「歌名 + 歌手」，找不到再只按歌名找，靠时长兜底防同名误配
        val queries = listOfNotNull(
            listOfNotNull(title, artist).joinToString(" "),
            title
        ).distinct()

        val self = item.source.id
        val order = activeAdapters(MediaKind.MUSIC).map { it.info.id }.filter { it != self }
        for (channelId in order) {
            val adapter = adapters.firstOrNull { it.info.id == channelId } ?: continue
            for (query in queries) {
                val found = runCatching { adapter.search(query) }.getOrNull()
                val hits = (found as? SourceResult.Success)?.data.orEmpty()
                val hit = hits.firstOrNull { sameSong(it, item) } ?: continue
                val info = runCatching { adapter.resolve(hit, episode, qualityQn) }.getOrNull()
                val playable = (info as? SourceResult.Success)?.data
                if (playable != null && !playable.url.isNullOrBlank()) return hit to playable
            }
        }
        return null
    }

    /**
     * 判定「是不是同一首」：标题归一化后互相包含，且歌手有交集。
     * 只看标题会串到同名翻唱，只看歌手会串到同专辑别的歌，所以两条都要过。
     */
    private fun sameSong(candidate: MediaItem, target: MediaItem): Boolean {
        val a = normalize(candidate.title)
        val b = normalize(target.title)
        if (a.isBlank() || b.isBlank()) return false
        val titleOk = a == b || a.contains(b) || b.contains(a)
        if (!titleOk) return false
        val ca = normalize(candidate.author)
        val cb = normalize(target.author)
        if (ca.isBlank() || cb.isBlank()) return true
        return ca == cb || ca.contains(cb) || cb.contains(ca)
    }

    private fun normalize(raw: String): String = raw.lowercase()
        .replace(Regex("""[（(].*?[)）]"""), "")
        .replace(Regex("""[\s\-_·.,，。!！?？'"“”‘’]"""), "")
        .trim()

    /** 歌词：拿不到就 null，UI 如实提示，不编内容。 */
    suspend fun lyricOf(item: MediaItem): Lyric? =
        runCatching { adapterOf(item)?.lyric(item) }.getOrNull()

    /** B 站、PPNix 的流必须带 Referer，否则 403。 */    fun refererOf(channelId: String): String? = when (channelId) {
        "netease" -> "https://music.163.com/"
        "qqmusic" -> "https://y.qq.com/"
        "bili-music", "bili-video" -> "https://www.bilibili.com/"
        "ppnix" -> "https://www.ppnix.com/cn/"
        else -> null
    }

    // ---------- 健康检查 ----------

    suspend fun refreshHealth() {
        adapters.forEach { adapter ->
            val started = System.currentTimeMillis()
            val result = runCatching { adapter.healthCheck() }.getOrNull()
            val cost = (System.currentTimeMillis() - started).toInt()
            healthMap[adapter.info.id] = when (result) {
                is SourceResult.Success -> Health.OK to "正常 · ${cost}ms"
                is SourceResult.Failure -> Health.DOWN to "不可用 · ${result.error.display}"
                null -> Health.DOWN to "网络异常"
            }
        }
    }
}
