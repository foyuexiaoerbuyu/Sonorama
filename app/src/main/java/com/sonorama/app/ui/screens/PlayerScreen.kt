package com.sonorama.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.data.DownloadStore
import com.sonorama.app.data.local.Library
import com.sonorama.app.player.LoopMode
import com.sonorama.app.player.NowPlaying
import com.sonorama.app.ui.components.IconCircle
import com.sonorama.app.ui.components.RemoteImage
import com.sonorama.app.ui.components.SourceBadge
import com.sonorama.app.ui.theme.C
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.runtime.rememberCoroutineScope

/**
 * 音乐播放页（网易云的氛围 + 抖音的翻页手感）。
 *
 * 整个页面放进 VerticalPager：上滑下一首、下滑上一首，
 * 封面、标题、歌词、进度、控制键都跟着页面一起走，只有返回按钮和右侧页码是固定的。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlayerScreen(
    onBack: () -> Unit,
    onOpenLyric: () -> Unit,
    onOpenPlaylists: (String) -> Unit = {},
    onOpenQueue: () -> Unit = {}
) {
    val queue = NowPlaying.queue
    if (queue.isEmpty()) {
        Box(Modifier.fillMaxSize().background(C.Bg), contentAlignment = Alignment.Center) {
            Text("还没有在播放的内容", color = C.Muted)
        }
        return
    }

    val pagerState = rememberPagerState(
        initialPage = NowPlaying.index.coerceIn(0, queue.lastIndex),
        pageCount = { queue.size }
    )

    // 手滑停稳 → 切歌
    LaunchedEffect(pagerState.settledPage) {
        if (pagerState.settledPage != NowPlaying.index) {
            NowPlaying.playAt(pagerState.settledPage)
        }
    }
    // 按钮切歌 / 播完自动下一首 → 页面跟过去
    LaunchedEffect(NowPlaying.index) {
        if (pagerState.currentPage != NowPlaying.index && !pagerState.isScrollInProgress) {
            pagerState.animateScrollToPage(NowPlaying.index)
        }
    }

    var angle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(NowPlaying.isPlaying, NowPlaying.index) {
        while (NowPlaying.isPlaying) {
            delay(50)
            angle = (angle + 0.85f) % 360f
        }
    }

    Box(Modifier.fillMaxSize().background(C.Bg)) {
        VerticalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            PlayerPage(
                item = queue[page],
                active = page == NowPlaying.index,
                angle = angle,
                onOpenLyric = onOpenLyric,
                onOpenPlaylists = onOpenPlaylists,
                onOpenQueue = onOpenQueue
            )
        }

        // 固定层：返回 + 页码，页面翻过去它们不动
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconCircle(Icons.Filled.ArrowBack, "返回", size = 34.dp, iconSize = 18.dp, onClick = onBack)
            Spacer(Modifier.weight(1f))
            if (queue.size > 1) {
                Text(
                    "${NowPlaying.index + 1} / ${queue.size}",
                    fontSize = 10.sp,
                    color = Color.White.copy(alpha = 0.45f)
                )
            }
        }

        // 右侧页码点，抖音那种竖排小点
        if (queue.size in 2..12) {
            Column(
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                repeat(queue.size) { i ->
                    Box(
                        Modifier
                            .size(width = 2.5.dp, height = if (i == NowPlaying.index) 14.dp else 6.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(
                                if (i == NowPlaying.index) Color.White.copy(alpha = 0.9f)
                                else Color.White.copy(alpha = 0.22f)
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerPage(
    item: MediaItem,
    active: Boolean,
    angle: Float,
    onOpenLyric: () -> Unit,
    onOpenPlaylists: (String) -> Unit = {},
    onOpenQueue: () -> Unit = {}
) {
    var showPlaylistSheet by remember { mutableStateOf(false) }

    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(item.gradient.start).copy(alpha = if (active) 0.62f else 0.34f),
                        Color(item.gradient.end).copy(alpha = if (active) 0.25f else 0.14f),
                        C.Bg
                    )
                )
            )
    ) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(58.dp))

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                SourceBadge(item.source)
                Spacer(Modifier.weight(1f))
            }

            Spacer(Modifier.height(18.dp))

            // 黑胶唱片：只有当前这一页转
            Box(
                Modifier
                    .size(206.dp)
                    .rotate(if (active) angle else 0f)
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            listOf(
                                Color(0xFF15151B), Color(0xFF0A0A0F), Color(0xFF15151B),
                                Color(0xFF0A0A0F), Color(0xFF15151B), Color(0xFF0A0A0F)
                            )
                        )
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.08f), CircleShape)
                    .clickable(enabled = active, onClick = onOpenLyric),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .size(74.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(Color(item.gradient.start), Color(item.gradient.end))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (item.coverUrl != null) {
                        RemoteImage(item.coverUrl, Modifier.fillMaxSize(), corner = 37.dp)
                    } else {
                        Text("SONORAMA", fontSize = 8.sp, color = Color.White.copy(alpha = 0.9f))
                    }
                }
            }

            Spacer(Modifier.height(22.dp))

            Text(
                item.title,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                color = C.Text.copy(alpha = if (active) 1f else 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
            Text(
                item.subtitle.ifBlank { item.author },
                fontSize = 12.sp,
                color = Color.White.copy(alpha = if (active) 0.55f else 0.35f)
            )

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TagText(NowPlaying.qualityText.ifBlank { item.source.name }, Color(0xFFFFA8B7))
                TagText("已适配 ${com.sonorama.app.data.source.SourceRegistry.availableCount()} 源", C.Muted)
            }

            // 真实源是惰性取流：正在向渠道换地址时给个提示，失败就把原因说出来
            if (active) {
                val hint = when {
                    NowPlaying.streamError != null -> NowPlaying.streamError!!
                    NowPlaying.isResolving -> "正在解析音源…"
                    NowPlaying.sourceNote != null -> NowPlaying.sourceNote!!
                    NowPlaying.qualityNotice != null -> NowPlaying.qualityNotice!!
                    else -> null
                }
                if (hint != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        hint,
                        fontSize = 10.5.sp,
                        color = when {
                            NowPlaying.streamError != null -> Color(0xFFFFB4C1)
                            NowPlaying.sourceNote != null -> C.Green
                            NowPlaying.qualityNotice != null -> C.Gold
                            else -> Color.White.copy(alpha = 0.45f)
                        }
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            Text(
                lyricPreviewOf(item),
                fontSize = 13.5.sp,
                color = Color.White.copy(alpha = if (active) 0.78f else 0.4f),
                textAlign = TextAlign.Center,
                lineHeight = 22.sp
            )

            Spacer(Modifier.weight(1f))

            // 只有当前页的控制是真的作用于播放器，其他页只是同一套布局
            if (active) {
                SeekBar(NowPlaying.progress) { NowPlaying.seekToFraction(it) }
                Row(
                    Modifier.fillMaxWidth().padding(top = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(formatMs(NowPlaying.positionMs), fontSize = 10.sp, color = Color.White.copy(alpha = 0.45f))
                    Text(formatMs(NowPlaying.durationMs), fontSize = 10.sp, color = Color.White.copy(alpha = 0.45f))                }
            } else {
                SeekBar(0f) { }
                Row(
                    Modifier.fillMaxWidth().padding(top = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(formatMs(0), fontSize = 10.sp, color = Color.White.copy(alpha = 0.25f))
                    Text(formatMs(item.durationMs), fontSize = 10.sp, color = Color.White.copy(alpha = 0.25f))
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(34.dp).clickable(enabled = active) { NowPlaying.toggleLoopMode() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = when (NowPlaying.loopMode) {
                            LoopMode.ONE -> Icons.Filled.RepeatOne
                            LoopMode.SHUFFLE -> Icons.Filled.Shuffle
                            else -> Icons.Filled.Repeat
                        },
                        contentDescription = NowPlaying.loopMode.label,
                        tint = Color.White.copy(alpha = if (active) 0.62f else 0.25f),
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconCircle(
                    Icons.Filled.SkipPrevious, "上一首", size = 40.dp, iconSize = 24.dp,
                    background = Color.Transparent,
                    tint = if (active) C.Text else C.Text.copy(alpha = 0.3f)
                ) { if (active) NowPlaying.previous() }

                Box(
                    Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = if (active) 1f else 0.3f))
                        .clickable(enabled = active) { NowPlaying.togglePlay() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (NowPlaying.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = "播放",
                        tint = Color(0xFF111111),
                        modifier = Modifier.size(26.dp)
                    )
                }

                IconCircle(
                    Icons.Filled.SkipNext, "下一首", size = 40.dp, iconSize = 24.dp,
                    background = Color.Transparent,
                    tint = if (active) C.Text else C.Text.copy(alpha = 0.3f)
                ) { if (active) NowPlaying.next() }

                Box(
                    Modifier.size(34.dp).clickable { onOpenQueue() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.PlaylistPlay,
                        contentDescription = "播放队列",
                        tint = Color.White.copy(alpha = if (active) 0.62f else 0.25f),
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 18.dp),
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                val favorite = Library.isFavorite(item.id)
                val scope = rememberCoroutineScope()
                PlayerAction(
                    icon = if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    label = if (favorite) "已收藏" else "收藏",
                    active = favorite,
                    enabled = active
                ) { Library.toggleFavorite(item) }
                PlayerAction(Icons.Filled.FormatQuote, "歌词", enabled = active, onClick = onOpenLyric)
                PlayerAction(Icons.Filled.PlaylistAdd, "加入歌单", enabled = active) { showPlaylistSheet = true }
                // 离线缓存：真下到本地，下完这个按钮就变「已缓存」，再点是删除
                val downloaded = DownloadStore.isDownloaded(item, 1)
                val downloading = DownloadStore.isDownloading(item, 1)
                val progress = DownloadStore.progressMap[DownloadStore.keyOf(item, 1)]
                PlayerAction(
                    icon = if (downloaded) Icons.Filled.DownloadDone else Icons.Filled.Download,
                    label = when {
                        downloaded -> "已缓存"
                        downloading -> progress?.let { p ->
                            if (p.total > 0) "${(p.done * 100 / p.total)}%" else "下载中"
                        } ?: "下载中"
                        else -> "缓存"
                    },
                    active = downloaded,
                    enabled = active && !downloading
                ) {
                    if (downloaded) {
                        DownloadStore.recordOf(item, 1)?.let { DownloadStore.delete(it) }
                    } else {
                        scope.launch { DownloadStore.download(item, 1) }
                    }
                }
                PlayerAction(Icons.Filled.QueueMusic, "歌单", enabled = active) {
                    onOpenPlaylists(com.sonorama.app.data.local.Playlist.KIND_MUSIC)
                }
            }
        }

        if (showPlaylistSheet) {
            PlaylistPickerSheet(
                item = item,
                onDismiss = { showPlaylistSheet = false },
                onOpenPlaylists = onOpenPlaylists
            )
        }
    }
}

/** 演示数据没有真歌词，用标题拼一句，看起来像那么回事。 */
private fun lyricPreviewOf(item: MediaItem): String =
    // 没有简介时不要再编「该渠道未开放歌词」——网易云/QQ 都是能拿到词的，只是没提前取
    if (item.description.isNotBlank()) item.description else "点下面的「词」看歌词"

@Composable
private fun PlayerAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick)
    ) {
        Icon(
            icon,
            label,
            tint = when {
                active -> C.Red
                enabled -> Color.White.copy(alpha = 0.6f)
                else -> Color.White.copy(alpha = 0.22f)
            },
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.height(5.dp))
        Text(
            label,
            fontSize = 9.5.sp,
            color = when {
                active -> C.Red
                enabled -> Color.White.copy(alpha = 0.6f)
                else -> Color.White.copy(alpha = 0.22f)
            }
        )
    }
}

@Composable
private fun TagText(text: String, color: Color) {
    Text(
        text,
        fontSize = 9.sp,
        color = color,
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

@Composable
private fun SeekBar(progress: Float, onSeek: (Float) -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(22.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    onSeek((offset.x / size.width.toFloat()).coerceIn(0f, 1f))
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.16f))
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .background(
                        Brush.horizontalGradient(listOf(Color(0xFFFF6B84), C.Red)),
                        RoundedCornerShape(2.dp)
                    )
            )
        }
        Box(
            Modifier
                .padding(start = 0.dp)
                .fillMaxWidth(progress.coerceIn(0f, 1f))
                .wrapContentWidth(Alignment.End)
        ) {
            Box(
                Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}
