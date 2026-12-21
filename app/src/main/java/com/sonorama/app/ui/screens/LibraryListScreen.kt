package com.sonorama.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonorama.app.core.model.Gradient
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.core.model.MediaKind
import com.sonorama.app.core.model.SourceInfo
import com.sonorama.app.data.Catalog
import com.sonorama.app.data.MetaBackfill
import com.sonorama.app.data.local.Library
import com.sonorama.app.data.local.SavedItem
import com.sonorama.app.data.local.toMediaItem
import com.sonorama.app.data.source.SourceRegistry
import com.sonorama.app.ui.components.GradientCover
import com.sonorama.app.ui.components.IconCircle
import com.sonorama.app.ui.theme.C

/** 「我的」页的三个本地清单。 */
enum class LibraryKind(val title: String, val emptyHint: String) {
    FAVORITES("我的收藏", "还没有收藏。音乐播放页底部的爱心、追剧页「更多 → 加入收藏」都会进这里。"),
    HISTORY("播放历史", "还没有播放记录。播过的音乐、短视频、影视会自动记在这里，最多保留 100 条。"),
    SUBSCRIPTIONS("追剧清单", "还没追剧。影视详情页点「追剧」或播放页「更多 → 加入追剧」就会出现在这里。")
}

/**
 * 本地清单页：收藏 / 历史 / 追剧。
 *
 * 数据全部来自本机 Library，不经过任何服务端；条目元数据随记录一起落盘，
 * 所以冷启动后（内存里的 Catalog 已清空）也能正常列出、点开继续播放。
 */
@Composable
fun LibraryListScreen(
    kind: LibraryKind,
    onBack: () -> Unit,
    onOpenItem: (MediaItem) -> Unit
) {
    val entries: List<SavedItem> = when (kind) {
        LibraryKind.FAVORITES -> Library.favoriteItems { Catalog.find(it) }
        LibraryKind.SUBSCRIPTIONS -> Library.subscriptionItems { Catalog.find(it) }
        LibraryKind.HISTORY -> Library.historyItems()
            // 早期原型留下的假源条目现在没渠道能播，列出来就是假入口
            .filter { e -> SourceRegistry.channels().any { it.id == e.sourceId } }
            .map {
                SavedItem(
                    id = it.id,
                    title = it.title,
                    kind = it.kind,
                    sourceId = it.sourceId,
                    subtitle = it.subtitle,
                    coverUrl = it.coverUrl,
                    episodeCount = it.episodeCount,
                    durationMs = it.durationMs
                )
            }
    }

    // 老记录没存集数时，点开前回渠道补一次详情，否则整部剧会被当成「单片」
    val scope = rememberCoroutineScope()
    var enrichingId by remember { mutableStateOf<String?>(null) }
    fun open(saved: SavedItem) {
        val item = restoreItem(saved)
        val needsEnrich = (item.kind == MediaKind.SERIES || item.kind == MediaKind.MOVIE) &&
            item.episodeCount <= 0
        if (!needsEnrich) {
            onOpenItem(item)
            return
        }
        if (enrichingId != null) return
        enrichingId = saved.id
        scope.launch {
            val fixed = SourceRegistry.enrichItem(item) ?: item
            if (fixed != item) Library.patchSaved(fixed)
            enrichingId = null
            onOpenItem(fixed)
        }
    }

    Column(Modifier.fillMaxSize().background(C.Bg)) {
        Row(
            Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconCircle(Icons.Filled.ArrowBack, "返回", size = 30.dp, iconSize = 17.dp, onClick = onBack)
            Spacer(Modifier.width(10.dp))
            Text(kind.title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Text)
            Spacer(Modifier.weight(1f))
            Text(
                if (kind == LibraryKind.HISTORY && MetaBackfill.running)
                    "补封面 ${MetaBackfill.done}/${MetaBackfill.total}"
                else "${entries.size} 条 · 仅本机",
                fontSize = 10.5.sp,
                color = if (kind == LibraryKind.HISTORY && MetaBackfill.running) C.Gold else C.Muted2
            )
        }

        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    kind.emptyHint,
                    fontSize = 12.sp,
                    lineHeight = 20.sp,
                    color = C.Muted2,
                    modifier = Modifier.padding(horizontal = 40.dp)
                )
            }
            return@Column
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp, end = 16.dp, top = 6.dp, bottom = 28.dp
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(entries, key = { it.id }) { saved ->
                SavedRow(saved, enriching = enrichingId == saved.id) {
                    open(saved)
                }
            }
        }
    }
}

@Composable
private fun SavedRow(saved: SavedItem, enriching: Boolean = false, onClick: () -> Unit) {
    val item = restoreItem(saved)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(C.Card)
            .border(1.dp, C.Line, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GradientCover(
            item.gradient,
            Modifier.width(52.dp).height(52.dp),
            corner = 8.dp,
            coverUrl = item.coverUrl
        ) {}
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(
                saved.title,
                fontSize = 13.sp,
                color = C.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            val channel = channelName(saved.sourceId)
            Text(
                listOfNotNull(
                    // 快照里的 subtitle 常常就是渠道名，重复的别提两遍
                    saved.subtitle.takeIf {
                        it.isNotBlank() &&
                            !it.equals(channel, true) &&
                            !channel.replace(" ", "").contains(it.replace(" ", ""), true)
                    },
                    channel,
                    kindLabel(saved)
                ).joinToString(" · "),
                fontSize = 10.sp,
                color = C.Muted2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (enriching) {
            Text("读取剧集…", fontSize = 10.sp, color = C.Gold)
        }
    }
}

private fun kindLabel(saved: SavedItem): String =
    runCatching { MediaKind.valueOf(saved.kind).label }.getOrDefault("内容")

private fun channelName(sourceId: String): String =
    SourceRegistry.channels().firstOrNull { it.id == sourceId }?.name ?: sourceId

/**
 * 快照还原成可播放条目。
 * 播放地址本来就要靠渠道 resolve，这里只补齐标题、来源、封面这些必要元数据；
 * App 重启后 Catalog 是空的，也能凭快照直接起播。
 */
fun restoreItem(saved: SavedItem): MediaItem = saved.toMediaItem()

