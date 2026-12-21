package com.sonorama.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.sonorama.app.core.model.AggregateResult
import com.sonorama.app.core.model.ChannelState
import com.sonorama.app.core.model.ChannelStatus
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.core.model.MediaKind
import com.sonorama.app.data.MediaAggregator
import com.sonorama.app.data.local.Library
import com.sonorama.app.data.local.Settings
import com.sonorama.app.data.source.SourceRegistry
import com.sonorama.app.ui.components.EmptyHint
import com.sonorama.app.ui.components.GradientCover
import com.sonorama.app.ui.components.IconCircle
import com.sonorama.app.ui.components.SourceBadge
import com.sonorama.app.ui.theme.C
import kotlinx.coroutines.delay

/**
 * 统一搜索：一次输入，并发打到所有渠道，客户端合并去重后展示。
 * 顶部那行「已聚合 N 个渠道 · 耗时」就是聚合器的真实输出。
 */
@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpenItem: (MediaItem, List<MediaItem>) -> Unit,
    onOpenPlaylists: (String) -> Unit = {}
) {
    // 不放任何预设关键词：没输入就是没输入，历史只在真的点开过结果后才记
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(0) }
    var result by remember { mutableStateOf<AggregateResult?>(null) }
    var loading by remember { mutableStateOf(false) }
    // 长按某条结果时弹出的操作对象，以及操作后的真实结果提示
    var actionItem by remember { mutableStateOf<MediaItem?>(null) }
    var pickerItem by remember { mutableStateOf<MediaItem?>(null) }
    var tip by remember { mutableStateOf<String?>(null) }
    // 关掉某个渠道后要原地重搜：query 没变，得靠这个计数把搜索重新触发一次
    var reloadTick by remember { mutableStateOf(0) }

    LaunchedEffect(tip) {
        if (tip != null) {
            delay(1800)
            tip = null
        }
    }

    LaunchedEffect(query, reloadTick) {
        val q = query.trim()
        if (q.isEmpty()) {
            result = null
            loading = false
            return@LaunchedEffect
        }
        loading = true
        try {
            delay(280)
            result = MediaAggregator.search(q)
        } finally {
            // 输入没停就取消重来时，这里一定要把 loading 收回去，否则会一直挂着「正在请求」
            loading = false
        }
    }

    val filtered = result?.items.orEmpty().filter { item ->
        when (filter) {
            1 -> item.kind == MediaKind.MUSIC
            2 -> item.kind == MediaKind.SHORT_VIDEO
            3 -> item.kind == MediaKind.SERIES || item.kind == MediaKind.MOVIE
            else -> true
        }
    }

    Box(Modifier.fillMaxSize().background(C.Bg).imePadding()) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconCircle(Icons.Filled.ArrowBack, "返回", size = 30.dp, iconSize = 17.dp, onClick = onBack)
            Spacer(Modifier.width(10.dp))
            Row(
                Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(horizontal = 11.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Search, null, tint = C.Muted, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = C.Text, fontSize = 13.sp),
                    cursorBrush = SolidColor(C.Red),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (query.isEmpty()) {
                            Text(
                                "搜索歌曲 / 短视频 / 电影 / 剧集",
                                fontSize = 13.sp,
                                color = C.Muted
                            )
                        }
                        inner()
                    }
                )
                if (query.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.18f))
                            .clickable { query = "" },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "清空",
                            tint = C.Text.copy(alpha = 0.85f),
                            modifier = Modifier.size(10.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            Text("取消", fontSize = 13.sp, color = C.Muted, modifier = Modifier.clickable(onClick = onBack))
        }

        val current = result
        if (current != null) {
            var showChannels by remember(current) { mutableStateOf(false) }
            Column {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(enabled = current.channels.isNotEmpty()) { showChannels = !showChannels }
                        .padding(horizontal = 18.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(5.dp).clip(CircleShape).background(C.Green))
                    Spacer(Modifier.width(7.dp))
                    Text(
                        "已聚合 ${current.channelHits}/${current.channelTotal} 个渠道 · " +
                            "${current.items.size} 条结果 · ${current.elapsedMs}ms",
                        fontSize = 10.5.sp,
                        color = C.Muted2
                    )
                    if (loading) {
                        Spacer(Modifier.width(8.dp))
                        Text("正在搜新词…", fontSize = 10.5.sp, color = C.Gold)
                    }
                    if (current.channels.isNotEmpty()) {
                        Spacer(Modifier.weight(1f))
                        Text(
                            if (showChannels) "收起" else "详情",
                            fontSize = 10.5.sp,
                            color = C.Muted
                        )
                    }
                }
                if (showChannels) {
                    // 每个渠道这一轮到底怎么了，摊开给人看，超时就是超时，不假装是没结果
                    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 2.dp)) {
                        current.channels
                            .sortedWith(compareByDescending<ChannelState> { it.count }.thenBy { it.name })
                            .forEach { ch ->
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        ch.name,
                                        fontSize = 10.5.sp,
                                        color = C.Muted,
                                        modifier = Modifier.width(96.dp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        when (ch.status) {
                                            ChannelStatus.OK -> "${ch.count} 条"
                                            ChannelStatus.TIMEOUT -> "超时未返回"
                                            ChannelStatus.ERROR -> "接口报错"
                                        },
                                        fontSize = 10.5.sp,
                                        color = when (ch.status) {
                                            ChannelStatus.OK -> C.Green
                                            ChannelStatus.TIMEOUT -> C.Gold
                                            ChannelStatus.ERROR -> C.Red
                                        }
                                    )
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        if (ch.status == ChannelStatus.OK) "${ch.elapsedMs}ms" else "",
                                        fontSize = 10.sp,
                                        color = C.Muted2
                                    )
                                }
                            }
                    }
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            listOf("全部", "音乐", "短视频", "影视").forEachIndexed { index, label ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { filter = index }) {
                    Text(
                        label,
                        fontSize = 13.sp,
                        color = if (filter == index) C.Text else C.Muted,
                        fontWeight = if (filter == index) FontWeight.SemiBold else FontWeight.Normal
                    )
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier
                            .width(18.dp)
                            .height(2.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (filter == index) C.Red else Color.Transparent)
                    )
                }
            }
        }

        Box(Modifier.fillMaxWidth().height(1.dp).background(C.Line))

        when {
            query.isBlank() -> RecentSearches(
                history = Settings.recentSearches,
                onPick = { query = it },
                onForget = { Settings.forgetSearch(it) },
                onClearAll = { Settings.clearSearches() }
            )
            loading && current == null -> EmptyHint("正在并发请求各渠道…")
            filtered.isEmpty() -> EmptyHint("没有搜到相关内容，换个关键词试试")
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(filtered) { item ->
                    ResultRow(
                        item = item,
                        onClick = {
                            Settings.rememberSearch(query)
                            onOpenItem(item, filtered)
                        },
                        onLongClick = { actionItem = item }
                    )
                }
            }
        }
    }

        tip?.let {
            Text(
                it,
                fontSize = 11.5.sp,
                color = C.Text,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 28.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.82f))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
    }

    actionItem?.let { item ->
        ResultActionSheet(
            item = item,
            onDismiss = { actionItem = null },
            onToggleFavorite = {
                val added = Library.toggleFavorite(item)
                tip = if (added) "已收藏「${item.title}」" else "已从收藏里移除"
                actionItem = null
            },
            onAddToPlaylist = {
                pickerItem = item
                actionItem = null
            },
            onBlockSource = {
                SourceRegistry.setEnabled(item.source.id, false)
                tip = "已关掉「${item.source.name}」，可在渠道管理里恢复"
                actionItem = null
                // 立刻按新渠道重搜一次，旧结果不会假装还能用
                // （不能靠 query 置空再写回，同一帧里两次赋值会被合成一次，key 没变就不会重搜）
                reloadTick++
            }
        )
    }

    pickerItem?.let { item ->
        PlaylistPickerSheet(
            item = item,
            onDismiss = { pickerItem = null },
            onOpenPlaylists = { kind ->
                pickerItem = null
                onOpenPlaylists(kind)
            }
        )
    }
}

@Composable
private fun ResultActionSheet(
    item: MediaItem,
    onDismiss: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onBlockSource: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(C.Card)
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                Text(
                    item.title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = C.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "${item.source.name} · ${item.kind.label}",
                    fontSize = 10.5.sp,
                    color = C.Muted2
                )
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(C.Line))
            ActionRow(if (Library.isFavorite(item.id)) "取消收藏" else "收藏") { onToggleFavorite() }
            ActionRow(if (item.kind == MediaKind.MUSIC) "加入歌单" else "加入片单") { onAddToPlaylist() }
            ActionRow("不再显示「${item.source.name}」的结果", danger = true) { onBlockSource() }
            ActionRow("取消", muted = true) { onDismiss() }
        }
    }
}

@Composable
private fun ActionRow(
    label: String,
    danger: Boolean = false,
    muted: Boolean = false,
    onClick: () -> Unit
) {
    Text(
        label,
        fontSize = 13.sp,
        color = when {
            danger -> C.Red
            muted -> C.Muted
            else -> C.Text
        },
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 13.dp)
    )
}

@Composable
private fun RecentSearches(
    history: List<String>,
    onPick: (String) -> Unit,
    onForget: (String) -> Unit,
    onClearAll: () -> Unit
) {
    if (history.isEmpty()) {
        EmptyHint("输入歌名、剧名或作者，一次搜全部渠道")
        return
    }
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("最近搜索", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
            Spacer(Modifier.weight(1f))
            Text(
                "清空",
                fontSize = 11.sp,
                color = C.Muted,
                modifier = Modifier.clickable { onClearAll() }
            )
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(history) { word ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onPick(word) }
                        .padding(start = 18.dp, end = 10.dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.History,
                        null,
                        tint = C.Muted2,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        word,
                        fontSize = 13.sp,
                        color = C.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .clickable { onForget(word) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            "删除这条历史",
                            tint = C.Muted2,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ResultRow(item: MediaItem, onClick: () -> Unit, onLongClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GradientCover(
            item.gradient,
            Modifier.size(48.dp),
            corner = if (item.kind == MediaKind.MUSIC) 24.dp else 9.dp,
            coverUrl = item.coverUrl
        )
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.title,
                fontSize = 13.5.sp,
                color = C.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                item.subtitle.ifBlank { item.author },
                fontSize = 10.5.sp,
                color = C.Muted2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.kind.label,
                    fontSize = 9.sp,
                    color = when (item.kind) {
                        MediaKind.MUSIC -> Color(0xFFFFA8B7)
                        MediaKind.SHORT_VIDEO -> C.Gold
                        else -> Color(0xFFA8BEFF)
                    },
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .padding(horizontal = 5.dp, vertical = 1.5.dp)
                )
                Spacer(Modifier.width(6.dp))
                SourceBadge(item.source)
            }
        }
        Icon(Icons.Filled.ChevronRight, null, tint = C.Muted2, modifier = Modifier.size(16.dp))
    }
}