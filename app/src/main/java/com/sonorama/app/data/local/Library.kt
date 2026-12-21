package com.sonorama.app.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sonorama.app.core.model.Gradient
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.core.model.MediaKind
import com.sonorama.app.core.model.SourceInfo
import com.sonorama.app.data.source.SourceRegistry
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class HistoryEntry(
    val id: String,
    val title: String,
    val kind: String,
    val sourceId: String,
    val playedAt: Long,
    val progressMs: Long = 0L,
    val subtitle: String = "",
    val coverUrl: String? = null,
    val episodeCount: Int = 0,
    val durationMs: Long = 0L
)

/**
 * 「我的」页列表用的轻量元数据。
 *
 * 只存 id 是不够的：App 重启后 Catalog（内存里的条目索引）是空的，
 * 收藏 / 追剧列表就成了只有数字、点进去空空如也。这里把标题、种类、
 * 来源、封面一起落盘，冷启动也能把列表画出来，并还原成可播放的 MediaItem。
 */
@Serializable
data class SavedItem(
    val id: String,
    val title: String,
    val kind: String,
    val sourceId: String,
    val subtitle: String = "",
    val coverUrl: String? = null,
    val episodeCount: Int = 0,
    val durationMs: Long = 0L
)

/**
 * 续播点：影视专用。音乐只看 positionMs，影视还得记住看到第几集。
 */
@Serializable
data class ResumePoint(
    val itemId: String,
    val episode: Int = 1,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val updatedAt: Long = 0L
) {
    val fraction: Float
        get() = if (durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
}

/**
 * 自建歌单。条目直接存快照（SavedItem），所以冷启动、换渠道都不影响歌单内容。
 */
@Serializable
data class Playlist(
    val id: String,
    val name: String,
    val createdAt: Long = 0L,
    val items: List<SavedItem> = emptyList(),
    /**
     * 这个清单装的是什么：[KIND_MUSIC] 是歌单，[KIND_VIDEO] 是片单（影视 / 短视频）。
     * 老数据没有这个字段，反序列化会落到默认值，正好都算歌单。
     */
    val kind: String = KIND_MUSIC
) {
    companion object {
        const val KIND_MUSIC = "music"
        const val KIND_VIDEO = "video"
    }
}

@Serializable
data class LibraryState(
    val favorites: List<String> = emptyList(),
    val history: List<HistoryEntry> = emptyList(),
    val subscriptions: List<String> = emptyList(),
    val progress: Map<String, Long> = emptyMap(),
    val resume: Map<String, ResumePoint> = emptyMap(),
    /** 收藏 / 追剧的元数据快照，冷启动还原列表用。 */
    val favoritesMeta: Map<String, SavedItem> = emptyMap(),
    val subscriptionsMeta: Map<String, SavedItem> = emptyMap(),
    /** 用户自己建的歌单。 */
    val playlists: List<Playlist> = emptyList(),
    /**
     * 追剧「更新提醒」里已读到的集数：剧 id → 已经告知过的总集数。
     * 渠道集数涨过这个值才在首页铃铛上亮红点，点开过就不再重复提醒。
     */
    val updateSeen: Map<String, Int> = emptyMap()
)

/**
 * 本地资料库。
 *
 * 这个 App 没有自己的服务端，收藏 / 播放历史 / 追剧清单 / 播放进度全部存在本机，
 * 用 SharedPreferences + JSON 就够了；真要做多端同步，只能接第三方云 SDK。
 */
object Library {

    private const val PREF = "sonorama_library"
    private const val KEY = "state"

    private var prefs: SharedPreferences? = null
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }

    var state by mutableStateOf(LibraryState())
        private set

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        state = runCatching {
            prefs?.getString(KEY, null)?.let { json.decodeFromString<LibraryState>(it) }
        }.getOrNull() ?: LibraryState()
    }

    private fun persist() {
        runCatching { prefs?.edit()?.putString(KEY, json.encodeToString(state))?.apply() }
    }

    // ---------- 收藏 ----------

    fun isFavorite(id: String): Boolean = state.favorites.contains(id)

    fun toggleFavorite(item: MediaItem): Boolean {
        val nowFavorite = !isFavorite(item.id)
        val next = if (nowFavorite) state.favorites + item.id else state.favorites - item.id
        val meta = if (nowFavorite) {
            state.favoritesMeta + (item.id to item.toSaved())
        } else {
            state.favoritesMeta - item.id
        }
        state = state.copy(favorites = next, favoritesMeta = meta)
        persist()
        return nowFavorite
    }

    /** 「我的收藏」列表：优先用元数据快照，老数据只有 id 时用条目索引兜底。 */
    fun favoriteItems(catalogLookup: (String) -> MediaItem?): List<SavedItem> =
        state.favorites.mapNotNull { id ->
            state.favoritesMeta[id] ?: catalogLookup(id)?.toSaved()
        }.filter { liveSource(it.sourceId) }

    fun historyItems(): List<HistoryEntry> = state.history

    /** 与「我的收藏」列表口径一致：已经没有任何渠道能播的旧条目不算。 */
    val favoriteCount: Int get() = state.favorites.count { id ->
        val src = state.favoritesMeta[id]?.sourceId ?: state.history.firstOrNull { it.id == id }?.sourceId
        src == null || liveSource(src)
    }

    // ---------- 播放历史 ----------

    fun recordPlay(item: MediaItem) {
        val entry = HistoryEntry(
            id = item.id,
            title = item.title,
            kind = item.kind.name,
            sourceId = item.source.id,
            playedAt = System.currentTimeMillis(),
            subtitle = item.author.ifBlank { item.subtitle },
            coverUrl = item.coverUrl,
            episodeCount = item.episodeCount,
            durationMs = item.durationMs
        )
        val next = (listOf(entry) + state.history.filterNot { it.id == item.id }).take(100)
        state = state.copy(history = next)
        persist()
    }

    /** 只算当前还能播的来源，跟「播放历史」列表条数保持一致。 */
    val historyCount: Int get() = recentIds().size

    /** 设置页「清空播放历史」用；收藏、歌单、追剧清单不动。 */
    fun clearHistory() {
        if (state.history.isEmpty()) return
        // 历史没了，首页「继续观看」用的续播点也该一起清，否则点进去还是老进度
        state = state.copy(history = emptyList(), progress = emptyMap())
        persist()
    }

    /**
     * 补全元数据后回写快照：把新拿到的集数 / 封面写回历史与收藏，
     * 这样老记录下次打开列表时就有封面、有正确集数，不用每次再请求。
     */
    fun patchSaved(item: MediaItem) {
        val history = state.history.map { e ->
            if (e.id != item.id) e else e.copy(
                title = item.title.ifBlank { e.title },
                coverUrl = item.coverUrl ?: e.coverUrl,
                episodeCount = if (item.episodeCount > 0) item.episodeCount else e.episodeCount
            )
        }
        fun Map<String, SavedItem>.patch(): Map<String, SavedItem> = mapValues { (id, v) ->
            if (id != item.id) v else v.copy(
                title = item.title.ifBlank { v.title },
                coverUrl = item.coverUrl ?: v.coverUrl,
                episodeCount = if (item.episodeCount > 0) item.episodeCount else v.episodeCount
            )
        }
        state = state.copy(
            history = history,
            favoritesMeta = state.favoritesMeta.patch(),
            subscriptionsMeta = state.subscriptionsMeta.patch()
        )
        persist()
    }

    fun recentIds(): List<String> =
        state.history.filter { liveSource(it.sourceId) }.map { it.id }

    /** 历史里还有多少条没封面，界面可以提示「正在补」。 */
    fun historyMissingCover(): List<HistoryEntry> =
        state.history.filter { it.coverUrl.isNullOrBlank() }

    // ---------- 更新提醒 ----------

    /** 这部剧已经提醒过的集数，没提醒过返回 0。 */
    fun updateSeen(id: String): Int = state.updateSeen[id] ?: 0

    /** 用户已经看到这条更新了，别在铃铛上重复亮红点。 */
    fun markUpdateSeen(id: String, count: Int) {
        if (count <= updateSeen(id)) return
        state = state.copy(updateSeen = state.updateSeen + (id to count))
        persist()
    }

    // ---------- 进度 ----------

    fun saveProgress(id: String, positionMs: Long) {
        if (positionMs <= 0) return
        state = state.copy(progress = state.progress + (id to positionMs))
        persist()
    }

    fun progressOf(id: String): Long = state.progress[id] ?: 0L

    fun progressFraction(item: MediaItem): Float {
        if (item.durationMs <= 0) return 0f
        return (progressOf(item.id).toFloat() / item.durationMs).coerceIn(0f, 1f)
    }

    // ---------- 影视续播 ----------

    /**
     * 写入续播点。几条经验规则：
     * 前 3 秒不算「看过」，避免刚点开就留一条 0% 的记录；
     * 离结尾 8 秒内视为看完，直接清掉，卡片不再出现；
     * 每两秒落盘一次，杀进程也只回退两秒。
     */
    fun saveResume(itemId: String, episode: Int, positionMs: Long, durationMs: Long) {
        if (positionMs < 3_000L) return
        val existing = state.resume[itemId]
        // 总时长以播放器报出的真实值为准：传 0 表示这次还没拿到真实时长，
        // 沿用库里已有的值，别用接口占位时长或 0 覆盖掉。
        val duration = if (durationMs > 0L) durationMs else existing?.durationMs ?: 0L
        if (duration > 0L && positionMs >= duration - 8_000L) {
            clearResume(itemId)
            return
        }
        val point = ResumePoint(
            itemId = itemId,
            episode = episode.coerceAtLeast(1),
            positionMs = positionMs,
            durationMs = duration,
            updatedAt = System.currentTimeMillis()
        )
        state = state.copy(resume = state.resume + (itemId to point))
        persist()
    }

    fun resumeOf(itemId: String): ResumePoint? = state.resume[itemId]

    fun clearResume(itemId: String) {
        if (!state.resume.containsKey(itemId)) return
        state = state.copy(resume = state.resume - itemId)
        persist()
    }

    /** 最近看过的影视，按时间倒序；首页「继续观看」直接用它。 */
    fun resumeList(): List<ResumePoint> =
        state.resume.values.sortedByDescending { it.updatedAt }

    val resumeCount: Int get() = state.resume.size

    /** 设置页「清空全部续播点」用。 */
    fun clearAllResume() {
        if (state.resume.isEmpty()) return
        state = state.copy(resume = emptyMap())
        persist()
    }

    // ---------- 追剧 ----------

    fun isSubscribed(id: String): Boolean = state.subscriptions.contains(id)

    fun toggleSubscription(item: MediaItem): Boolean {
        val nowSubscribed = !isSubscribed(item.id)
        val next = if (nowSubscribed) state.subscriptions + item.id else state.subscriptions - item.id
        val meta = if (nowSubscribed) {
            state.subscriptionsMeta + (item.id to item.toSaved())
        } else {
            state.subscriptionsMeta - item.id
        }
        state = state.copy(subscriptions = next, subscriptionsMeta = meta)
        persist()
        return nowSubscribed
    }

    /** 追剧清单：同样带快照，冷启动能直接列出剧名与封面。 */
    fun subscriptionItems(catalogLookup: (String) -> MediaItem?): List<SavedItem> =
        state.subscriptions.mapNotNull { id ->
            state.subscriptionsMeta[id] ?: catalogLookup(id)?.toSaved()
        }.filter { liveSource(it.sourceId) }

    /**
     * 是不是现存渠道的内容。早期原型留下的 cloud-music / long-video 这类假源已经没有适配器，
     * 留在列表里点了也播不了，等于假入口，一律不显示。
     */
    private fun liveSource(sourceId: String): Boolean =
        SourceRegistry.channels().any { it.id == sourceId }

    val subscriptionCount: Int get() = state.subscriptions.size

    /**
     * 追剧集数刷新：老快照里没有集数、或渠道又更新了，就把查到的最新集数写回去，
     * 下次比较时本地就是准的，不会每次都被当成"有更新"。
     */
    fun updateSubscriptionCount(id: String, count: Int) {
        if (count <= 0) return
        val meta = state.subscriptionsMeta[id] ?: return
        if (meta.episodeCount == count) return
        state = state.copy(subscriptionsMeta = state.subscriptionsMeta + (id to meta.copy(episodeCount = count)))
        persist()
    }

    // ---------- 歌单 / 片单 ----------

    fun playlists(): List<Playlist> = state.playlists

    /** 按用途过滤：歌单（music）和片单（video）各看各的。 */
    fun playlistsOf(kind: String): List<Playlist> = state.playlists.filter { it.kind == kind }

    fun playlistCount(kind: String): Int = state.playlists.count { it.kind == kind }

    fun playlist(id: String): Playlist? = state.playlists.firstOrNull { it.id == id }

    /** 新建歌单 / 片单。名字只去掉首尾空格，允许重名（自己用，没必要拦）。 */
    fun createPlaylist(name: String, kind: String = Playlist.KIND_MUSIC): Playlist? {
        val clean = name.trim().take(24)
        if (clean.isEmpty()) return null
        val playlist = Playlist(
            id = "pl-" + System.currentTimeMillis().toString(36),
            name = clean,
            createdAt = System.currentTimeMillis(),
            kind = kind
        )
        state = state.copy(playlists = state.playlists + playlist)
        persist()
        return playlist
    }

    fun renamePlaylist(id: String, name: String) {
        val clean = name.trim().take(24)
        if (clean.isEmpty()) return
        state = state.copy(
            playlists = state.playlists.map { if (it.id == id) it.copy(name = clean) else it }
        )
        persist()
    }

    fun deletePlaylist(id: String) {
        state = state.copy(playlists = state.playlists.filterNot { it.id == id })
        persist()
    }

    /** 加歌：同一首只存一份。返回 false 表示歌单里已经有了。 */
    fun addToPlaylist(playlistId: String, item: MediaItem): Boolean {
        val target = playlist(playlistId) ?: return false
        if (target.items.any { it.id == item.id }) return false
        state = state.copy(
            playlists = state.playlists.map {
                if (it.id == playlistId) it.copy(items = it.items + item.toSaved()) else it
            }
        )
        persist()
        return true
    }

    fun removeFromPlaylist(playlistId: String, itemId: String) {
        state = state.copy(
            playlists = state.playlists.map {
                if (it.id == playlistId) it.copy(items = it.items.filterNot { s -> s.id == itemId }) else it
            }
        )
        persist()
    }

    /** 这首歌被放进了哪些歌单，用于在播放页显示「已在 xx」。 */
    fun playlistsContaining(itemId: String): List<Playlist> =
        state.playlists.filter { p -> p.items.any { it.id == itemId } }

    // ---------- 歌单排序 / 批量管理 ----------

    /** 歌单之间排序：把 from 位置挪到 to 位置。 */
    fun movePlaylist(from: Int, to: Int) {
        val list = state.playlists.toMutableList()
        if (from !in list.indices || to !in list.indices || from == to) return
        val item = list.removeAt(from)
        list.add(to, item)
        state = state.copy(playlists = list)
        persist()
    }

    /** 歌单内排序：把第 from 首挪到第 to 首。 */
    fun movePlaylistItem(playlistId: String, from: Int, to: Int) {
        val target = playlist(playlistId) ?: return
        val list = target.items.toMutableList()
        if (from !in list.indices || to !in list.indices || from == to) return
        val item = list.removeAt(from)
        list.add(to, item)
        state = state.copy(
            playlists = state.playlists.map { if (it.id == playlistId) it.copy(items = list) else it }
        )
        persist()
    }

    /** 批量移出：一次删掉多首，只落一次盘。 */
    fun removeManyFromPlaylist(playlistId: String, ids: Collection<String>) {
        if (ids.isEmpty()) return
        val drop = ids.toSet()
        state = state.copy(
            playlists = state.playlists.map {
                if (it.id == playlistId) it.copy(items = it.items.filterNot { s -> s.id in drop }) else it
            }
        )
        persist()
    }

    /** 批量加入另一个歌单：返回真正新增的条数（重复的不算）。 */
    fun addManyToPlaylist(playlistId: String, items: List<SavedItem>): Int {
        val target = playlist(playlistId) ?: return 0
        val existing = target.items.map { it.id }.toSet()
        val fresh = items.filterNot { it.id in existing }.distinctBy { it.id }
        if (fresh.isEmpty()) return 0
        state = state.copy(
            playlists = state.playlists.map {
                if (it.id == playlistId) it.copy(items = it.items + fresh) else it
            }
        )
        persist()
        return fresh.size
    }

    // ---------- 备份 / 恢复 ----------

    /** 导出用：现在的全量状态快照。 */
    fun snapshot(): LibraryState = state

    data class ImportSummary(
        val merged: Boolean,
        val favorites: Int,
        val history: Int,
        val subscriptions: Int,
        val resume: Int,
        val playlists: Int
    )

    /**
     * 应用一份备份。[merge] 为 true 时与现有数据合并（换机找回、两台机器对拷都用它），
     * false 时整体覆盖。返回恢复后的真实条数，界面照实显示。
     */
    fun applyImport(incoming: LibraryState, merge: Boolean): ImportSummary {
        state = if (merge) mergeState(state, incoming) else incoming
        persist()
        return ImportSummary(
            merged = merge,
            favorites = state.favorites.size,
            history = state.history.size,
            subscriptions = state.subscriptions.size,
            resume = state.resume.size,
            playlists = state.playlists.size
        )
    }

    /**
     * 合并规则，方向都是「别把数据弄丢」，不去猜谁对：
     *  - 收藏 / 追剧：取并集；
     *  - 历史：同一条留播放时间更晚的那条，封面 / 集数 / 时长互相补；
     *  - 进度 / 续播点：留更靠后的那个；
     *  - 歌单片单：按 id 对齐，名字留本机的，条目取并集且保持本机顺序；
     *  - 更新提醒：已读集数取更大的，避免合并后又把旧更新当新更新报一遍。
     */
    private fun mergeState(cur: LibraryState, inc: LibraryState): LibraryState {
        val favorites = (cur.favorites + inc.favorites).distinct()
        val subscriptions = (cur.subscriptions + inc.subscriptions).distinct()

        val byId = LinkedHashMap<String, HistoryEntry>()
        (cur.history + inc.history).forEach { e ->
            val old = byId[e.id]
            byId[e.id] = if (old == null) {
                e
            } else {
                val newer = if (e.playedAt >= old.playedAt) e else old
                val older = if (e.playedAt >= old.playedAt) old else e
                newer.copy(
                    coverUrl = newer.coverUrl ?: older.coverUrl,
                    episodeCount = maxOf(newer.episodeCount, older.episodeCount),
                    durationMs = maxOf(newer.durationMs, older.durationMs),
                    progressMs = maxOf(newer.progressMs, older.progressMs)
                )
            }
        }
        val history = byId.values.sortedByDescending { it.playedAt }.take(100)

        val progress = (cur.progress.keys + inc.progress.keys).associateWith { id ->
            maxOf(cur.progress[id] ?: 0L, inc.progress[id] ?: 0L)
        }

        val resume = (cur.resume.keys + inc.resume.keys).associateWith { id ->
            val a = cur.resume[id]
            val b = inc.resume[id]
            when {
                a == null -> b!!
                b == null -> a
                else -> {
                    val newer = if (b.updatedAt >= a.updatedAt) b else a
                    val older = if (b.updatedAt >= a.updatedAt) a else b
                    newer.copy(
                        durationMs = maxOf(newer.durationMs, older.durationMs),
                        positionMs = maxOf(newer.positionMs, older.positionMs)
                    )
                }
            }
        }

        fun mergeMeta(
            mine: Map<String, SavedItem>,
            other: Map<String, SavedItem>
        ): Map<String, SavedItem> {
            val out = LinkedHashMap(mine)
            other.forEach { (id, v) ->
                val old = out[id]
                out[id] = if (old == null) v else old.copy(
                    subtitle = old.subtitle.ifBlank { v.subtitle },
                    coverUrl = old.coverUrl ?: v.coverUrl,
                    episodeCount = maxOf(old.episodeCount, v.episodeCount),
                    durationMs = maxOf(old.durationMs, v.durationMs)
                )
            }
            return out
        }

        val playlists = run {
            val out = cur.playlists.toMutableList()
            inc.playlists.forEach { ip ->
                val idx = out.indexOfFirst { it.id == ip.id }
                if (idx < 0) {
                    out += ip
                } else {
                    val mine = out[idx]
                    val extra = ip.items.filterNot { item -> mine.items.any { it.id == item.id } }
                    out[idx] = mine.copy(
                        items = mine.items + extra,
                        createdAt = if (mine.createdAt == 0L) ip.createdAt else mine.createdAt
                    )
                }
            }
            out.toList()
        }

        val updateSeen = (cur.updateSeen.keys + inc.updateSeen.keys).associateWith { id ->
            maxOf(cur.updateSeen[id] ?: 0, inc.updateSeen[id] ?: 0)
        }

        return LibraryState(
            favorites = favorites,
            history = history,
            subscriptions = subscriptions,
            progress = progress,
            resume = resume,
            favoritesMeta = mergeMeta(cur.favoritesMeta, inc.favoritesMeta),
            subscriptionsMeta = mergeMeta(cur.subscriptionsMeta, inc.subscriptionsMeta),
            playlists = playlists,
            updateSeen = updateSeen
        )
    }
}

/** MediaItem → 落盘用的轻量快照。 */
fun MediaItem.toSaved(): SavedItem = SavedItem(
    id = id,
    title = title,
    kind = kind.name,
    sourceId = source.id,
    subtitle = author.ifBlank { subtitle },
    coverUrl = coverUrl,
    episodeCount = episodeCount,
    durationMs = durationMs
)

/**
 * 快照 → 可用的 MediaItem（冷启动、更新检查都要还原成完整对象）。
 *
 * 老快照里的封面可能是 "/r/logo.png" 这种相对路径，加载不出来就当没有，
 * 界面上退回渐变色块，比挂一个坏图强。
 */
/** 历史条目还原成可播放条目；老记录缺的封面 / 集数由 MetaBackfill 回填。 */
fun HistoryEntry.toMediaItem(): MediaItem = SavedItem(
    id = id,
    title = title,
    kind = kind,
    sourceId = sourceId,
    subtitle = subtitle,
    coverUrl = coverUrl,
    episodeCount = episodeCount,
    durationMs = durationMs
).toMediaItem()

fun SavedItem.toMediaItem(): MediaItem {
    val mediaKind = runCatching { MediaKind.valueOf(kind) }.getOrDefault(MediaKind.MUSIC)
    val channel = SourceRegistry.channels().firstOrNull { it.id == sourceId }
    return MediaItem(
        id = id,
        kind = mediaKind,
        title = title,
        subtitle = subtitle,
        author = subtitle,
        source = SourceInfo(
            id = sourceId,
            name = channel?.name ?: sourceId,
            accent = channel?.accent ?: 0xFF8A8A96
        ),
        gradient = Gradient(0xFF262630, 0xFF14141A),
        coverUrl = coverUrl?.takeIf { it.startsWith("http") },
        episodeCount = episodeCount,
        durationMs = durationMs
    )
}