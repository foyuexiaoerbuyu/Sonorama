package com.sonorama.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.data.local.Library
import com.sonorama.app.data.local.Playlist
import com.sonorama.app.ui.components.dragToReorder
import com.sonorama.app.ui.components.GradientCover
import com.sonorama.app.ui.components.IconCircle
import com.sonorama.app.ui.components.rememberDragReorderState
import com.sonorama.app.ui.theme.C

/**
 * 歌单 / 片单列表页。
 *
 * 全部是本机自建清单，不做任何推荐位——没有服务端，也就没有假数据。
 * [kind] 决定这是音乐歌单还是影视片单，两者分开存、分开显示。
 */
@Composable
fun PlaylistsScreen(
    kind: String = Playlist.KIND_MUSIC,
    onBack: () -> Unit,
    onOpenPlaylist: (String) -> Unit
) {
    val isVideo = kind == Playlist.KIND_VIDEO
    val unit = if (isVideo) "部" else "首"
    val label = if (isVideo) "片单" else "歌单"
    // 借 Library.state 触发重组：建 / 删清单后列表立即刷新
    val raw = Library.state.playlists.filter { it.kind == kind }
    var showCreate by remember { mutableStateOf(false) }
    var sort by remember { mutableStateOf(PlaylistSort.MANUAL) }
    var showSort by remember { mutableStateOf(false) }
    val playlists = when (sort) {
        PlaylistSort.MANUAL -> raw
        PlaylistSort.NAME -> raw.sortedBy { it.name }
        PlaylistSort.RECENT -> raw.sortedByDescending { it.createdAt }
        PlaylistSort.SIZE -> raw.sortedByDescending { it.items.size }
    }
    val listState = rememberLazyListState()
    val dragState = rememberDragReorderState()
    val canDrag = sort == PlaylistSort.MANUAL

    Column(Modifier.fillMaxSize().background(C.Bg)) {
        Row(
            Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconCircle(Icons.Filled.ArrowBack, "返回", size = 30.dp, iconSize = 17.dp, onClick = onBack)
            Spacer(Modifier.width(10.dp))
            Text("我的${label}", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Text)
            Spacer(Modifier.weight(1f))
            Text("${playlists.size} 个 · 仅本机", fontSize = 10.5.sp, color = C.Muted2)
            Spacer(Modifier.width(10.dp))
            Text(
                "排序",
                fontSize = 11.5.sp,
                color = C.Muted,
                modifier = Modifier.clickable { showSort = true }
            )
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            userScrollEnabled = !dragState.isDragging
        ) {
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                        .border(1.dp, C.Line, RoundedCornerShape(12.dp))
                        .clickable { showCreate = true }
                        .padding(vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Filled.Add, null, tint = C.Red, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("新建${label}", fontSize = 13.sp, color = C.Text)
                }
            }

            if (playlists.isEmpty()) {
                item {
                    Box(
                        Modifier.fillMaxWidth().padding(top = 80.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (isVideo) "还没有片单\n点上面的「新建片单」，把想看的影视或短视频加进来"
                            else "还没有歌单\n点上面的「新建歌单」，再把喜欢的歌加进来",
                            fontSize = 12.sp,
                            lineHeight = 20.sp,
                            color = C.Muted2
                        )
                    }
                }
            }

            items(playlists, key = { it.id }) { playlist ->
                val rawIndex = raw.indexOfFirst { it.id == playlist.id }
                PlaylistRow(
                    playlist = playlist,
                    unit = unit,
                    manual = sort == PlaylistSort.MANUAL,
                    canUp = rawIndex > 0,
                    canDown = rawIndex in 0 until raw.lastIndex,
                    onUp = { if (rawIndex > 0) Library.movePlaylist(rawIndex, rawIndex - 1) },
                    onDown = { if (rawIndex in 0 until raw.lastIndex) Library.movePlaylist(rawIndex, rawIndex + 1) },
                    onClick = { if (!dragState.shouldIgnoreClick()) onOpenPlaylist(playlist.id) },
                    onDelete = { Library.deletePlaylist(playlist.id) },
                    // 列表第一项是「新建」，LazyList 下标比数据下标多 1
                    modifier = if (canDrag && rawIndex >= 0) {
                        Modifier.dragToReorder(
                            key = playlist.id,
                            index = rawIndex,
                            state = dragState,
                            listState = listState,
                            indexOffset = 1
                        ) { from, to -> Library.movePlaylist(from, to) }
                    } else {
                        Modifier
                    }
                )
            }
        }
    }

    if (showSort) {
        SheetList(
            title = "${label}排序",
            rows = PlaylistSort.entries.map { mode ->
                SheetRow(mode.label, selected = sort == mode) {
                    sort = mode
                    showSort = false
                }
            },
            onDismiss = { showSort = false }
        )
    }

    if (showCreate) {
        PlaylistNameDialog(
            title = "新建${label}",
            initial = "",
            onDismiss = { showCreate = false },
            onConfirm = { name ->
                val created = Library.createPlaylist(name, kind)
                showCreate = false
                created?.let { onOpenPlaylist(it.id) }
            },
            hint = "${label}名，最多 24 字"
        )
    }
}

@Composable
private fun PlaylistRow(
    playlist: Playlist,
    unit: String,
    manual: Boolean,
    canUp: Boolean,
    canDown: Boolean,
    onUp: () -> Unit,
    onDown: () -> Unit,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    var confirmDelete by remember { mutableStateOf(false) }
    val first = playlist.items.firstOrNull()
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(C.Card)
            .border(1.dp, C.Line, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 封面用第一首的封面，空歌单给一个灰底音符位
        Box(
            Modifier.size(52.dp).clip(RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (first != null) {
                GradientCover(
                    com.sonorama.app.core.model.Gradient(0xFF262630, 0xFF14141A),
                    Modifier.fillMaxSize(),
                    corner = 8.dp,
                    coverUrl = first.coverUrl
                ) {}
            } else {
                Box(
                    Modifier.fillMaxSize().background(Color(0xFF1E1E26)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (playlist.kind == Playlist.KIND_VIDEO) Icons.Filled.Movie else Icons.Filled.QueueMusic,
                        null,
                        tint = C.Muted2,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(
                playlist.name,
                fontSize = 13.sp,
                color = C.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text("${playlist.items.size} ${unit}", fontSize = 10.sp, color = C.Muted2)
        }
        if (manual) {
            // 手动排序：只在这条歌单上显示上下移，顺序直接落盘
            IconCircle(Icons.Filled.KeyboardArrowUp, "上移", size = 28.dp, iconSize = 18.dp, tint = if (canUp) C.Text else C.Muted2) {
                if (canUp) onUp()
            }
            IconCircle(Icons.Filled.KeyboardArrowDown, "下移", size = 28.dp, iconSize = 18.dp, tint = if (canDown) C.Text else C.Muted2) {
                if (canDown) onDown()
            }
            Spacer(Modifier.width(2.dp))
        }
        IconCircle(Icons.Filled.DeleteOutline, "删除清单", size = 30.dp, iconSize = 16.dp) {
            confirmDelete = true
        }
    }

    if (confirmDelete) {
        val label = if (playlist.kind == Playlist.KIND_VIDEO) "片单" else "歌单"
        ConfirmDialog(
            message = "删除${label}「${playlist.name}」？只删这个清单，内容本身不受影响。",
            onDismiss = { confirmDelete = false },
            onConfirm = {
                confirmDelete = false
                onDelete()
            }
        )
    }
}

/**
 * 清单详情。歌单点了就从这一首整单播放；片单点了打开那部影视 / 短视频。
 *
 * 右上角两个模式：
 *  - 排序：每项右侧出现 ↑ ↓，直接调换顺序并落盘；
 *  - 管理：多选，可批量移出，或整批搬到另一个同类清单。
 */
@Composable
fun PlaylistDetailScreen(
    playlistId: String,
    onBack: () -> Unit,
    onPlay: (List<MediaItem>, Int) -> Unit,
    onOpenItem: (MediaItem) -> Unit = {}
) {
    val playlist = Library.state.playlists.firstOrNull { it.id == playlistId }
    if (playlist == null) {
        Box(Modifier.fillMaxSize().background(C.Bg), contentAlignment = Alignment.Center) {
            Text("清单已删除", fontSize = 13.sp, color = C.Muted)
        }
        return
    }
    val isVideo = playlist.kind == Playlist.KIND_VIDEO
    val unit = if (isVideo) "部" else "首"
    val label = if (isVideo) "片单" else "歌单"
    var renaming by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(DetailMode.VIEW) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showMove by remember { mutableStateOf(false) }
    var creatingTarget by remember { mutableStateOf(false) }
    var tip by remember { mutableStateOf<String?>(null) }
    val items = playlist.items.map { restoreItem(it) }
    val saved = playlist.items
    val listState = rememberLazyListState()
    val dragState = rememberDragReorderState()
    val canDrag = mode != DetailMode.MANAGE

    Column(Modifier.fillMaxSize().background(C.Bg)) {
        Row(
            Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconCircle(Icons.Filled.ArrowBack, "返回", size = 30.dp, iconSize = 17.dp) {
                if (mode == DetailMode.VIEW) onBack() else {
                    mode = DetailMode.VIEW
                    selected = emptySet()
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                playlist.name,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = C.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (mode == DetailMode.VIEW) {
                Text("排序", fontSize = 11.sp, color = C.Muted, modifier = Modifier.clickable { mode = DetailMode.SORT })
                Spacer(Modifier.width(12.dp))
                Text("管理", fontSize = 11.sp, color = C.Muted, modifier = Modifier.clickable { mode = DetailMode.MANAGE })
                Spacer(Modifier.width(12.dp))
                Text("重命名", fontSize = 11.sp, color = C.Muted, modifier = Modifier.clickable { renaming = true })
            } else {
                Text(
                    if (mode == DetailMode.SORT) "完成排序" else "完成",
                    fontSize = 11.5.sp,
                    color = C.Red,
                    modifier = Modifier.clickable {
                        mode = DetailMode.VIEW
                        selected = emptySet()
                    }
                )
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val canPlay = items.isNotEmpty() && mode == DetailMode.VIEW
            Box(
                Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(C.Red.copy(alpha = if (canPlay) 0.16f else 0.06f))
                    .clickable(enabled = canPlay) {
                        // 歌单：整单从第一首开始播；片单：打开第一部
                        if (isVideo) onOpenItem(items[0]) else onPlay(items, 0)
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.PlayArrow,
                        null,
                        tint = if (canPlay) C.Red else C.Muted2,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        if (isVideo) "打开第一部" else "播放全部",
                        fontSize = 12.sp,
                        color = if (canPlay) C.Red else C.Muted2
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Text(
                when (mode) {
                    DetailMode.VIEW -> "${items.size} ${unit}"
                    DetailMode.SORT -> "长按可拖动，或用 ↑ ↓ 调整"
                    DetailMode.MANAGE -> "已选 ${selected.size} / ${items.size}"
                },
                fontSize = 10.5.sp,
                color = C.Muted2
            )
        }

        LazyColumn(
            Modifier.weight(1f),
            state = listState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            userScrollEnabled = !dragState.isDragging
        ) {
            if (items.isEmpty()) {
                item {
                    Box(
                        Modifier.fillMaxWidth().padding(top = 60.dp),
                        contentAlignment = Alignment.Center
                    ) { Text("这个${label}还是空的", fontSize = 12.sp, color = C.Muted2) }
                }
            }
            items(items, key = { it.id }) { item ->
                val index = items.indexOfFirst { it.id == item.id }
                val picked = item.id in selected
                Row(
                    Modifier
                        .fillMaxWidth()
                        .then(
                            if (canDrag && index >= 0) {
                                Modifier.dragToReorder(
                                    key = item.id,
                                    index = index,
                                    state = dragState,
                                    listState = listState
                                ) { from, to -> Library.movePlaylistItem(playlistId, from, to) }
                            } else {
                                Modifier
                            }
                        )
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (picked) C.Red.copy(alpha = 0.12f) else C.Card)
                        .clickable {
                            if (dragState.shouldIgnoreClick()) return@clickable
                            when (mode) {
                                DetailMode.VIEW ->
                                    if (isVideo) onOpenItem(item)
                                    else onPlay(items, index.coerceAtLeast(0))
                                DetailMode.SORT -> Unit
                                DetailMode.MANAGE -> selected =
                                    if (picked) selected - item.id else selected + item.id
                            }
                        }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (mode == DetailMode.MANAGE) {
                        Box(
                            Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .border(1.2.dp, if (picked) C.Red else C.Muted2, CircleShape)
                                .background(if (picked) C.Red else Color.Transparent),
                            contentAlignment = Alignment.Center
                        ) {
                            if (picked) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(12.dp))
                        }
                        Spacer(Modifier.width(9.dp))
                    }
                    GradientCover(
                        item.gradient,
                        Modifier.size(44.dp),
                        corner = 7.dp,
                        coverUrl = item.coverUrl
                    ) {}
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            item.title,
                            fontSize = 12.5.sp,
                            color = C.Text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            listOf(item.author.ifBlank { item.subtitle }, item.source.name)
                                .filter { it.isNotBlank() }
                                .distinct().joinToString(" · "),
                            fontSize = 10.sp,
                            color = C.Muted2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    when (mode) {
                        DetailMode.VIEW -> IconCircle(Icons.Filled.Close, "移出${label}", size = 28.dp, iconSize = 14.dp) {
                            Library.removeFromPlaylist(playlistId, item.id)
                        }
                        DetailMode.SORT -> {
                            IconCircle(
                                Icons.Filled.KeyboardArrowUp, "上移", size = 28.dp, iconSize = 18.dp,
                                tint = if (index > 0) C.Text else C.Muted2
                            ) { if (index > 0) Library.movePlaylistItem(playlistId, index, index - 1) }
                            IconCircle(
                                Icons.Filled.KeyboardArrowDown, "下移", size = 28.dp, iconSize = 18.dp,
                                tint = if (index < items.lastIndex) C.Text else C.Muted2
                            ) { if (index < items.lastIndex) Library.movePlaylistItem(playlistId, index, index + 1) }
                        }
                        DetailMode.MANAGE -> Unit
                    }
                }
            }
        }

        if (mode == DetailMode.MANAGE) {
            if (tip != null) {
                Text(
                    tip!!,
                    fontSize = 11.sp,
                    color = C.Green,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
                )
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(C.Card)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val allSelected = items.isNotEmpty() && selected.size == items.size
                Text(
                    if (allSelected) "取消全选" else "全选",
                    fontSize = 11.5.sp,
                    color = C.Muted,
                    modifier = Modifier.clickable {
                        selected = if (allSelected) emptySet() else items.map { it.id }.toSet()
                    }.padding(horizontal = 8.dp, vertical = 6.dp)
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "移出${label}",
                    fontSize = 11.5.sp,
                    color = if (selected.isEmpty()) C.Muted2 else C.Red,
                    modifier = Modifier
                        .clickable(enabled = selected.isNotEmpty()) {
                            Library.removeManyFromPlaylist(playlistId, selected)
                            tip = "已移出 ${selected.size} ${unit}"
                            selected = emptySet()
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
                Spacer(Modifier.width(4.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected.isEmpty()) Color.White.copy(alpha = 0.06f) else C.Red)
                        .clickable(enabled = selected.isNotEmpty()) { showMove = true }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        "移到其他${label}",
                        fontSize = 11.5.sp,
                        color = if (selected.isEmpty()) C.Muted2 else Color.White
                    )
                }
            }
        }
    }

    if (renaming) {
        PlaylistNameDialog(
            title = "重命名${label}",
            initial = playlist.name,
            onDismiss = { renaming = false },
            onConfirm = { name ->
                Library.renamePlaylist(playlistId, name)
                renaming = false
            },
            hint = "${label}名，最多 24 字"
        )
    }

    if (showMove) {
        // 只能搬到同类清单：歌单 ↔ 歌单，片单 ↔ 片单
        val others = Library.state.playlists.filterNot { it.id == playlistId }
            .filter { it.kind == playlist.kind }
        SheetList(
            title = "把 ${selected.size} ${unit}移到",
            rows = others.map { target ->
                SheetRow(target.name, selected = false) {
                    val moved = saved.filter { it.id in selected }
                    val added = Library.addManyToPlaylist(target.id, moved)
                    Library.removeManyFromPlaylist(playlistId, selected)
                    tip = "已移到「${target.name}」，新增 $added ${unit}"
                    selected = emptySet()
                    showMove = false
                }
            } + SheetRow("＋ 新建${label}并移入", selected = false) { creatingTarget = true },
            onDismiss = { showMove = false }
        )
    }

    // 新建并移入：这一层必须留在最外层，否则 showMove 关掉后状态会一起被回收
    if (creatingTarget) {
        PlaylistNameDialog(
            title = "新建${label}",
            initial = "",
            onDismiss = { creatingTarget = false },
            onConfirm = { name ->
                val created = Library.createPlaylist(name, playlist.kind)
                creatingTarget = false
                if (created != null) {
                    val moved = saved.filter { it.id in selected }
                    val added = Library.addManyToPlaylist(created.id, moved)
                    Library.removeManyFromPlaylist(playlistId, selected)
                    tip = "已移到新${label}「${created.name}」，新增 $added ${unit}"
                    selected = emptySet()
                    showMove = false
                }
            },
            hint = "${label}名，最多 24 字"
        )
    }
}

/** 歌单列表的排序方式。手动排序是唯一会改变存储顺序的模式。 */
private enum class PlaylistSort(val label: String) {
    MANUAL("手动排序（可上下移）"),
    NAME("按名称 A → Z"),
    RECENT("按创建时间，新的在前"),
    SIZE("按内容数量，多的在前")
}

private enum class DetailMode { VIEW, SORT, MANAGE }

/** 通用的文字选项列表弹层。 */
private class SheetRow(val label: String, val selected: Boolean = false, val onClick: () -> Unit)

@Composable
private fun SheetList(title: String, rows: List<SheetRow>, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(C.Card)
                .border(1.dp, C.Line, RoundedCornerShape(16.dp))
                .padding(vertical = 12.dp)
        ) {
            Text(
                title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = C.Text,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
            )
            Spacer(Modifier.height(4.dp))
            rows.forEach { row ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            row.onClick()
                            onDismiss()
                        }
                        .padding(horizontal = 18.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        row.label,
                        fontSize = 12.5.sp,
                        color = if (row.selected) C.Red else C.Text,
                        modifier = Modifier.weight(1f)
                    )
                    if (row.selected) Text("当前", fontSize = 10.sp, color = C.Red)
                }
            }
        }
    }
}

/** 新建 / 重命名共用的小输入弹层。 */
@Composable
fun PlaylistNameDialog(
    title: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    hint: String = "歌单名，最多 24 字"
) {
    var text by remember { mutableStateOf(initial) }
    // 用系统 Dialog 承载：浮层不会被列表布局挤压，输入框也能正常拿到焦点
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(C.Card)
                .border(1.dp, C.Line, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
            Spacer(Modifier.height(12.dp))
            TextField(
                value = text,
                onValueChange = { text = it.take(24) },
                singleLine = true,
                placeholder = { Text(hint, fontSize = 12.sp, color = C.Muted2) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onConfirm(text) }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.White.copy(alpha = 0.05f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.05f),
                    focusedTextColor = C.Text,
                    unfocusedTextColor = C.Text,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = C.Red
                ),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Text(
                    "取消",
                    fontSize = 12.5.sp,
                    color = C.Muted,
                    modifier = Modifier.clickable { onDismiss() }.padding(horizontal = 12.dp, vertical = 6.dp)
                )
                Spacer(Modifier.width(6.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (text.isBlank()) Color.White.copy(alpha = 0.06f) else C.Red)
                        .clickable(enabled = text.isNotBlank()) { onConfirm(text) }
                        .padding(horizontal = 16.dp, vertical = 7.dp)
                ) {
                    Text("确定", fontSize = 12.5.sp, color = if (text.isBlank()) C.Muted2 else Color.White)
                }
            }
        }
    }
}

/**
 * 「加入歌单 / 加入片单」弹层：只列同类清单，已在的标灰，
 * 也可以就地新建一个并把当前内容放进去。
 */
@Composable
fun PlaylistPickerSheet(
    item: MediaItem,
    onDismiss: () -> Unit,
    onOpenPlaylists: (String) -> Unit = {}
) {
    val isVideo = item.kind != com.sonorama.app.core.model.MediaKind.MUSIC
    val kind = if (isVideo) Playlist.KIND_VIDEO else Playlist.KIND_MUSIC
    val label = if (isVideo) "片单" else "歌单"
    val unit = if (isVideo) "部" else "首"
    val playlists = Library.state.playlists.filter { it.kind == kind }
    var creating by remember { mutableStateOf(false) }
    var tip by remember { mutableStateOf<String?>(null) }

    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)).clickable { onDismiss() },
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(C.Card)
                .clickable(enabled = false) { }
                .padding(vertical = 14.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("加入${label}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        item.title,
                        fontSize = 10.5.sp,
                        color = C.Muted2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text("新建", fontSize = 11.5.sp, color = C.Red, modifier = Modifier.clickable { creating = true })
            }

            Spacer(Modifier.height(6.dp))

            if (playlists.isEmpty()) {
                Text(
                    "还没有${label}，点右上角「新建」创建一个",
                    fontSize = 11.5.sp,
                    color = C.Muted2,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                )
            }

            playlists.take(8).forEach { playlist ->
                val added = playlist.items.any { it.id == item.id }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !added) {
                            val ok = Library.addToPlaylist(playlist.id, item)
                            tip = if (ok) "已加入「${playlist.name}」" else "已在「${playlist.name}」里"
                        }
                        .padding(horizontal = 18.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (kind == Playlist.KIND_MUSIC) Icons.Filled.QueueMusic else Icons.Filled.Movie,
                        null,
                        tint = if (added) C.Muted2 else C.Muted,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        playlist.name,
                        fontSize = 13.sp,
                        color = if (added) C.Muted2 else C.Text,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        if (added) "已加入" else "${playlist.items.size} ${unit}",
                        fontSize = 10.5.sp,
                        color = if (added) C.Gold else C.Muted2
                    )
                }
            }

            if (tip != null) {
                Text(
                    tip!!,
                    fontSize = 11.sp,
                    color = C.Green,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                )
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { onDismiss(); onOpenPlaylists(kind) }
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("查看全部${label}", fontSize = 12.sp, color = C.Muted)
            }
        }
    }

    if (creating) {
        PlaylistNameDialog(
            title = "新建${label}",
            initial = "",
            onDismiss = { creating = false },
            onConfirm = { name ->
                val created = Library.createPlaylist(name, kind)
                creating = false
                if (created != null) {
                    Library.addToPlaylist(created.id, item)
                    tip = "已新建「${created.name}」并加入"
                }
            },
            hint = "${label}名，最多 24 字"
        )
    }
}

/** 通用确认弹层，删除类操作走这里，避免误触直接删。 */
@Composable
fun ConfirmDialog(message: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(C.Card)
                .border(1.dp, C.Line, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Text(message, fontSize = 13.sp, lineHeight = 20.sp, color = C.Text)
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Text(
                    "取消",
                    fontSize = 12.5.sp,
                    color = C.Muted,
                    modifier = Modifier.clickable { onDismiss() }.padding(horizontal = 12.dp, vertical = 6.dp)
                )
                Spacer(Modifier.width(6.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(C.Red)
                        .clickable { onConfirm() }
                        .padding(horizontal = 16.dp, vertical = 7.dp)
                ) { Text("删除", fontSize = 12.5.sp, color = Color.White) }
            }
        }
    }
}
