package com.sonorama.app.data

import com.sonorama.app.core.model.AggregateResult
import com.sonorama.app.core.model.ChannelState
import com.sonorama.app.core.model.ChannelStatus
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.core.model.MediaKind
import com.sonorama.app.data.source.SourceRegistry
import com.sonorama.app.data.source.matches
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 多源聚合器 —— 替代后端最核心的一块。
 *
 * 一次请求并发打到所有已启用的渠道，单渠道超时直接丢弃，不影响整体结果；
 * 结果统一去重、按类型与相关度排序后再交给 UI。
 */
object MediaAggregator {

    /** 真实第三方接口比演示数据慢，单渠道给 6 秒，超时就当这个渠道没命中。 */
    private const val DEFAULT_TIMEOUT_MS = 6_000L

    /** 单个渠道这一次的产物：条目 + 供界面展示的真实状态。 */
    private data class Collected(
        val items: List<MediaItem>,
        val state: ChannelState
    )

    suspend fun search(query: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): AggregateResult =
        coroutineScope {
            val started = System.currentTimeMillis()
            val adapters = SourceRegistry.activeAdapters()
            val collected = adapters.map { adapter ->
                async {
                    val t0 = System.currentTimeMillis()
                    var items: List<MediaItem> = emptyList()
                    var status = ChannelStatus.ERROR
                    try {
                        // 超时和异常分开记：界面要如实区分「慢了」和「报错了」
                        val result = withTimeoutOrNull(timeoutMs) { adapter.search(query) }
                        if (result == null) {
                            status = ChannelStatus.TIMEOUT
                        } else {
                            val data = result.dataOrNull()
                            if (data != null) {
                                items = data
                                status = ChannelStatus.OK
                            }
                        }
                    } catch (t: Throwable) {
                        status = ChannelStatus.ERROR
                    }
                    Collected(
                        items = items,
                        state = ChannelState(
                            name = adapter.info.name,
                            count = items.size,
                            status = status,
                            elapsedMs = (System.currentTimeMillis() - t0).toInt()
                        )
                    )
                }
            }.awaitAll()

            val channels = collected.map { it.state }
            val hits = channels.count { it.status == ChannelStatus.OK }
            val items = collected
                .flatMap { it.items }
                .distinctBy { it.kind to it.dedupeKey }
                .sortedWith(compareBy({ kindRank(it.kind) }, { relevance(it, query) }))

            Catalog.remember(items)

            AggregateResult(
                items = items,
                channelHits = hits,
                channelTotal = adapters.size,
                elapsedMs = System.currentTimeMillis() - started,
                channels = channels
            )
        }

    /**
     * 首页某一条内容流：从所有支持该类型的渠道取，合并后截断。
     * [page] 透传给各渠道（从 0 开始）；渠道不支持翻页会返回同样的内容，上层靠 [MediaItem.dedupeKey] 去重后自然停下。
     */
    suspend fun feed(
        kind: MediaKind,
        limit: Int = 12,
        page: Int = 0,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS
    ): List<MediaItem> =
        coroutineScope {
            val adapters = SourceRegistry.activeAdapters(kind)
            val collected = adapters.map { adapter ->
                async {
                    withTimeoutOrNull(timeoutMs) {
                        runCatching { adapter.feed(kind, page) }.getOrNull()
                    }?.dataOrNull().orEmpty()
                }
            }.awaitAll()

            val merged = collected.flatten()
                .distinctBy { it.dedupeKey }
                .take(limit)
            Catalog.remember(merged)
            merged
        }

    /**
     * 首页「继续观看」：真实内容没有后端可回查，所以从进程内缓存 [Catalog] 里按 id 找回详情。
     * 没有历史就是空的 —— 不拿热播剧顶替，那会变成一条「点了等于没看过」的假进度。
     */
    suspend fun continueWatching(historyIds: List<String>): List<MediaItem> = coroutineScope {
        historyIds
            .mapNotNull { Catalog.find(it) }
            .filter { it.kind == MediaKind.SERIES || it.kind == MediaKind.MOVIE }
            .take(3)
    }

    private fun kindRank(kind: MediaKind): Int = when (kind) {
        MediaKind.MUSIC -> 0
        MediaKind.SHORT_VIDEO -> 1
        MediaKind.SERIES -> 2
        MediaKind.MOVIE -> 3
    }

    /** 标题前缀命中优先，其次才是副标题命中。 */
    private fun relevance(item: MediaItem, query: String): Int {
        if (query.isBlank()) return 0
        val q = query.trim()
        return when {
            item.title.startsWith(q, true) -> 0
            item.title.contains(q, true) -> 1
            else -> 2
        }
    }

    private fun MediaItem.relevanceKey(query: String) = relevance(this, query)
}