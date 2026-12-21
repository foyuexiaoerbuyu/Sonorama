package com.sonorama.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.core.model.MediaKind
import kotlinx.coroutines.launch
import com.sonorama.app.data.MediaAggregator
import com.sonorama.app.data.UpdateCenter
import com.sonorama.app.data.local.Library
import com.sonorama.app.data.local.ResumePoint
import com.sonorama.app.data.source.SourceRegistry
import com.sonorama.app.data.Catalog
import com.sonorama.app.ui.components.EmptyHint
import com.sonorama.app.ui.components.GradientCover
import com.sonorama.app.ui.components.IconCircle
import com.sonorama.app.ui.components.Pill
import com.sonorama.app.ui.components.SectionHeader
import com.sonorama.app.ui.components.SourceBadge
import com.sonorama.app.ui.components.ThinBar
import com.sonorama.app.ui.theme.C

/**
 * 首页聚合：一条内容流由多个渠道拼出来，所以每张卡片都带来源。
 */
@Composable
fun HomeScreen(
    onSearch: () -> Unit,
    onPlayMusic: (List<MediaItem>, Int) -> Unit,
    onOpenItem: (MediaItem) -> Unit,
    onOpenShort: () -> Unit,
    onResumeFilm: (MediaItem, Int) -> Unit = { item, _ -> onOpenItem(item) },
    onOpenHistory: () -> Unit = {},
    onOpenBrowse: (String) -> Unit = {}
) {
    var segment by remember { mutableStateOf(0) }
    var music by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var films by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var shorts by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var fallbackContinue by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var showUpdates by remember { mutableStateOf(false) }
    var homePage by remember { mutableStateOf(0) }
    var loadingMore by remember { mutableStateOf(false) }
    var noMore by remember { mutableStateOf(false) }
    // 首屏到底有没有取完：没取完显示「正在取」，取完还是空就如实说渠道没返回
    var loaded by remember { mutableStateOf(false) }
    var reloadTick by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(reloadTick) {
        loaded = false
        music = MediaAggregator.feed(MediaKind.MUSIC, 9)
        films = MediaAggregator.feed(MediaKind.SERIES, 2) + MediaAggregator.feed(MediaKind.MOVIE, 2)
        shorts = MediaAggregator.feed(MediaKind.SHORT_VIDEO, 4)
        fallbackContinue = MediaAggregator.continueWatching(Library.recentIds())
        // 追剧更新只能上门问渠道，进首页顺手查一次（60 秒内不重复）
        UpdateCenter.refresh()
        loaded = true
    }

    // 各取流渠道的真实数量，空态里写清是「几个渠道都没给」
    val musicChannels = SourceRegistry.activeAdapters(MediaKind.MUSIC).size
    val filmChannels = SourceRegistry.activeAdapters(MediaKind.SERIES).size +
        SourceRegistry.activeAdapters(MediaKind.MOVIE).size
    val shortChannels = SourceRegistry.activeAdapters(MediaKind.SHORT_VIDEO).size

    // 有本地续播点就用真实进度，没有才退回渠道给的热播影视
    val resumePoints = Library.resumeList()
    val continues: List<MediaItem> = remember(resumePoints, fallbackContinue) {
        val resumed = resumePoints.mapNotNull { point -> Catalog.find(point.itemId) }
        resumed.ifEmpty { fallbackContinue }
    }

    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                // 底部留白：最低一排封面别贴着迷你播放条，滚到底也能完整露出来
                .padding(start = 18.dp, end = 18.dp, bottom = 26.dp)
        ) {
            // 顶部问候
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Color(0xFFFF6B84), Color(0xFF8B2BFF)))),
                    contentAlignment = Alignment.Center
                ) { Text("泽", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White) }

                Spacer(Modifier.width(11.dp))

                Column(Modifier.weight(1f)) {
                    Text("晚上好，阿泽", fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
                    Text(
                        "${com.sonorama.app.data.source.SourceRegistry.availableCount()} 个渠道已连接 · 内容已同步",
                        fontSize = 11.sp,
                        color = C.Muted
                    )
                }

                Box {
                    IconCircle(Icons.Filled.Notifications, "更新提醒", size = 34.dp, iconSize = 18.dp) {
                        showUpdates = true
                    }
                    // 只有真有新集才亮红点，不为了好看造假未读
                    if (UpdateCenter.updates.isNotEmpty()) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(C.Red)
                        )
                    }
                }
            }

            // 统一搜索入口
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.07f))
                    .clickable(onClick = onSearch)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Search, null, tint = C.Muted, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(8.dp))
                Text("搜索歌曲 / 短视频 / 电影 / 剧集", fontSize = 13.sp, color = C.Muted, modifier = Modifier.weight(1f))
                Text(
                    "多源",
                    fontSize = 9.sp,
                    color = C.Muted2,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }

            // 类型分段
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 14.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.05f))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf("推荐", "音乐", "短视频", "影视").forEachIndexed { index, label ->
                    Pill(label, segment == index, Modifier.weight(1f)) { segment = index }
                }
            }

            if (segment == 0 || segment == 3) {
                SectionHeader(
                    "继续观看",
                    trailing = if (continues.isNotEmpty()) "全部" else null,
                    onTrailingClick = if (continues.isNotEmpty()) onOpenHistory else null
                )
                if (continues.isEmpty()) {
                    SectionEmpty("还没有看过的影视，随便打开一部，进度就会记在这里")
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(continues) { item ->
                            val point = Library.resumeOf(item.id)
                            ContinueCard(
                                item = item,
                                point = point,
                                onClick = {
                                    if (point != null) onResumeFilm(item, point.episode) else onOpenItem(item)
                                }
                            )
                        }
                    }
                }
            }

            if (segment == 0 || segment == 1) {
                SectionHeader("为你推荐", trailing = "音乐 ›", onTrailingClick = { onOpenBrowse("music") })
                if (music.isEmpty()) {
                    SectionEmpty(
                        if (!loaded) "正在从 $musicChannels 个音乐渠道取推荐…"
                        else "$musicChannels 个音乐渠道这次都没有返回（没网或被限流），可以重试",
                        action = if (loaded) "重试" else null,
                        onAction = { reloadTick++ }
                    )
                } else {
                    MusicGrid(music) { list, index -> onPlayMusic(list, index) }
                }
            }

            if (segment == 0 || segment == 3) {
                SectionHeader("热播影视", trailing = "长视频 ›", onTrailingClick = { onOpenBrowse("film") })
                if (films.isEmpty()) {
                    SectionEmpty(
                        if (!loaded) "正在从 $filmChannels 个影视渠道取热播…"
                        else "$filmChannels 个影视渠道这次都没有返回，可以重试",
                        action = if (loaded) "重试" else null,
                        onAction = { reloadTick++ }
                    )
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                        items(films) { item -> PosterCard(item) { onOpenItem(item) } }
                    }
                }
            }

            if (segment == 0 || segment == 2) {
                SectionHeader("刷一刷", trailing = "短视频 ›", onTrailingClick = { onOpenBrowse("short") })
                if (shorts.isEmpty()) {
                    SectionEmpty(
                        if (!loaded) "正在从 $shortChannels 个短视频渠道取内容…"
                        else "$shortChannels 个短视频渠道这次都没有返回，可以重试",
                        action = if (loaded) "重试" else null,
                        onAction = { reloadTick++ }
                    )
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(shorts) { item ->
                            WideCard(item) {
                                onOpenShort()
                            }
                        }
                    }
                }
            }

            if (music.isEmpty() && films.isEmpty() && shorts.isEmpty() && loaded) {
                EmptyHint("所有渠道都还没有返回内容，检查一下网络再点上面的「重试」")
            } else if (music.isNotEmpty() || films.isNotEmpty() || shorts.isNotEmpty()) {
                // 换一批：真的往下一页取，取不到新东西就如实说没有更多了
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp, bottom = 4.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                        .clickable(enabled = !loadingMore && !noMore) {
                            scope.launch {
                                loadingMore = true
                                val next = homePage + 1
                                val m = MediaAggregator.feed(MediaKind.MUSIC, 9, page = next)
                                val f = MediaAggregator.feed(MediaKind.SERIES, 2, page = next) +
                                    MediaAggregator.feed(MediaKind.MOVIE, 2, page = next)
                                val s = MediaAggregator.feed(MediaKind.SHORT_VIDEO, 4, page = next)
                                val sameMusic = m.map { it.dedupeKey }.toSet() == music.map { it.dedupeKey }.toSet()
                                val sameFilm = f.map { it.dedupeKey }.toSet() == films.map { it.dedupeKey }.toSet()
                                val sameShort = s.map { it.dedupeKey }.toSet() == shorts.map { it.dedupeKey }.toSet()
                                if (sameMusic && sameFilm && sameShort) {
                                    noMore = true
                                } else {
                                    if (!sameMusic && m.isNotEmpty()) music = m
                                    if (!sameFilm && f.isNotEmpty()) films = f
                                    if (!sameShort && s.isNotEmpty()) shorts = s
                                    homePage = next
                                }
                                loadingMore = false
                            }
                        }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        when {
                            loadingMore -> "正在取下一批…"
                            noMore -> "渠道这一轮没有更多了，去搜索找找"
                            else -> "换一批"
                        },
                        fontSize = 12.sp,
                        color = if (noMore) C.Muted2 else C.Muted
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
        }
    }
    if (showUpdates) {
        UpdatesDialog(
            onDismiss = { showUpdates = false },
            onRefresh = { scope.launch { UpdateCenter.refresh(force = true) } },
            onOpen = { update ->
                UpdateCenter.markSeen(update)
                showUpdates = false
                onOpenItem(update.item)
            }
        )
    }
}

/**
 * 更新提醒面板：只列渠道真的多出集数的剧。
 * 没有追剧、或者都追平了就如实写一行空态，不放推荐位凑数。
 */
@Composable
private fun UpdatesDialog(
    onDismiss: () -> Unit,
    onRefresh: () -> Unit,
    onOpen: (UpdateCenter.Update) -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(C.Card)
                .padding(16.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("追剧更新", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
                Spacer(Modifier.weight(1f))
                Text(
                    if (UpdateCenter.checking) "检查中…" else "重新检查",
                    fontSize = 12.sp,
                    color = if (UpdateCenter.checking) C.Muted2 else C.Red,
                    modifier = Modifier.clickable(enabled = !UpdateCenter.checking) { onRefresh() }
                )
            }

            Spacer(Modifier.height(10.dp))

            val updates = UpdateCenter.updates
            when {
                updates.isNotEmpty() -> {
                    updates.forEach { update ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onOpen(update) }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            GradientCover(
                                update.item.gradient,
                                Modifier.width(42.dp).height(56.dp),
                                corner = 7.dp,
                                coverUrl = update.item.coverUrl
                            ) {}
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    update.item.title,
                                    fontSize = 13.5.sp,
                                    color = C.Text,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    if (update.oldCount > 0) "更新到第 ${update.newCount} 集 · 本地记到第 ${update.oldCount} 集"
                                    else "共 ${update.newCount} 集 · 本地还没记过集数",
                                    fontSize = 11.sp,
                                    color = C.Gold
                                )
                            }
                            Text("去看", fontSize = 12.sp, color = C.Red)
                        }
                    }
                }
                UpdateCenter.checking -> {
                    Text("正在问渠道现在一共几集…", fontSize = 12.sp, color = C.Muted2)
                }
                Library.subscriptionCount == 0 -> {
                    Text(
                        "还没有追剧的剧。在影视详情页点「追剧」，之后有新集这里就会亮。",
                        fontSize = 12.sp,
                        color = C.Muted2
                    )
                }
                UpdateCenter.checkedCount == 0 -> {
                    Text(
                        "有 ${Library.subscriptionCount} 部追剧，但这轮渠道没返回集数，稍后再试。",
                        fontSize = 12.sp,
                        color = C.Muted2
                    )
                }
                else -> {
                    Text(
                        "已检查 ${UpdateCenter.checkedCount} 部追剧，暂时没有新集。",
                        fontSize = 12.sp,
                        color = C.Muted2
                    )
                }
            }

            UpdateCenter.errorText?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, fontSize = 11.sp, color = C.Muted2)
            }

            Spacer(Modifier.height(6.dp))
        }
    }
}

/** 分区空态：写清是谁没给内容，必要时给一个真的能点的重试。 */
@Composable
private fun SectionEmpty(text: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(Color.White.copy(alpha = 0.04f))
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text,
            fontSize = 11.sp,
            lineHeight = 17.sp,
            color = C.Muted2,
            modifier = Modifier.weight(1f)
        )
        if (action != null && onAction != null) {
            Spacer(Modifier.width(10.dp))
            Text(
                action,
                fontSize = 11.5.sp,
                color = C.Red,
                modifier = Modifier.clickable { onAction() }
            )
        }
    }
}

@Composable
private fun ContinueCard(item: MediaItem, point: ResumePoint?, onClick: () -> Unit) {
    Row(
        Modifier
            .width(262.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(C.Card)
            .clickable(onClick = onClick)
            .padding(9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GradientCover(item.gradient, Modifier.width(58.dp).height(76.dp), corner = 9.dp, coverUrl = item.coverUrl) {
            // 角标优先显示续播到第几集，没看过才退回渠道给的更新信息
            Text(
                point?.let { "EP${it.episode.toString().padStart(2, '0')}" }
                    ?: item.badge ?: "EP03",
                fontSize = 8.sp,
                color = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, fontSize = 13.5.sp, color = C.Text, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(3.dp))
            Text(
                if (point != null) {
                    "第${point.episode}集 · 看到 ${formatClock(point.positionMs)}"
                } else {
                    item.subtitle.ifBlank { item.source.name }
                },
                fontSize = 10.5.sp,
                color = C.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
            // 续播点里的时长以播放器真实值为准；万一还没确认（0），退回条目时长再不行就不画比例
            val totalMs = point?.let { if (it.durationMs > 0L) it.durationMs else item.durationMs } ?: item.durationMs
            val fraction = if (totalMs > 0L && point != null) {
                (point.positionMs.toFloat() / totalMs).coerceIn(0f, 1f)
            } else {
                Library.progressFraction(item)
            }
            ThinBar(fraction, height = 2.5.dp)
            Spacer(Modifier.height(4.dp))
            Text(
                if (point != null) {
                    buildString {
                        append(formatClock(point.positionMs))
                        append(" / ").append(if (totalMs > 0L) formatClock(totalMs) else "时长待确认")
                        if (totalMs > point.positionMs) append(" · 剩 ").append(formatClock(totalMs - point.positionMs))
                    }
                } else {
                    "还没看过 · 从第 1 集开始"
                },
                fontSize = 9.sp,
                color = C.Muted2,
                maxLines = 1
            )
        }
    }
}

/** mm:ss / h:mm:ss，续播卡片与详情页共用。 */
internal fun formatClock(ms: Long): String {
    val total = (ms.coerceAtLeast(0L) / 1000L)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

@Composable
private fun MusicGrid(items: List<MediaItem>, onPlay: (List<MediaItem>, Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
        items.chunked(3).forEachIndexed { rowIndex, rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                rowItems.forEachIndexed { columnIndex, item ->
                    val index = rowIndex * 3 + columnIndex
                    Column(
                        Modifier
                            .weight(1f)
                            .clickable { onPlay(items, index) }
                    ) {
                        GradientCover(
                            item.gradient,
                            Modifier.fillMaxWidth().aspectRatio(1f),
                            corner = 11.dp,
                            ring = true,
                            coverUrl = item.coverUrl
                        ) {
                            Box(
                                Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(7.dp)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.45f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Filled.PlayArrow,
                                    null,
                                    tint = Color.White,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(7.dp))
                        Text(
                            item.title,
                            fontSize = 12.sp,
                            color = C.Text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            item.author,
                            fontSize = 10.5.sp,
                            color = C.Muted2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                repeat(3 - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun PosterCard(item: MediaItem, onClick: () -> Unit) {
    Column(Modifier.width(98.dp).clickable(onClick = onClick)) {
        GradientCover(item.gradient, Modifier.fillMaxWidth().aspectRatio(2f / 3f), corner = 10.dp, coverUrl = item.coverUrl) {
            if (item.badge != null) {
                Text(
                    item.badge,
                    fontSize = 8.5.sp,
                    color = Color(0xFFFFD9E0),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.5f))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
            Text(
                item.title,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
            )
        }
        Spacer(Modifier.height(7.dp))
        Text(item.title, fontSize = 12.sp, color = C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            item.subtitle.substringBefore(" · "),
            fontSize = 10.sp,
            color = C.Muted2,
            maxLines = 1
        )
    }
}

@Composable
private fun WideCard(item: MediaItem, onClick: () -> Unit) {
    Column(Modifier.width(212.dp).clickable(onClick = onClick)) {
        GradientCover(item.gradient, Modifier.fillMaxWidth().aspectRatio(16f / 10f), corner = 11.dp, coverUrl = item.coverUrl) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.42f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(16.dp))
            }
            Row(
                Modifier.align(Alignment.TopEnd).padding(7.dp)
            ) { SourceBadge(item.source) }
        }
        Spacer(Modifier.height(7.dp))
        Text(item.title, fontSize = 12.sp, color = C.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}