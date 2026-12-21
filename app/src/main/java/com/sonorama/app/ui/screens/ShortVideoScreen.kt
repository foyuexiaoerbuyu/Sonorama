package com.sonorama.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.core.model.MediaKind
import com.sonorama.app.data.MediaAggregator
import com.sonorama.app.player.NowPlaying
import com.sonorama.app.ui.components.SourceBadge
import com.sonorama.app.ui.theme.C

/**
 * 竖向短视频流：满屏单条、上下滑切换，汽水的用法。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShortVideoScreen() {
    var items by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var page by remember { mutableIntStateOf(0) }
    var loadingMore by remember { mutableStateOf(false) }
    var noMore by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        items = MediaAggregator.feed(MediaKind.SHORT_VIDEO, 8, page = 0)
    }

    /** 往后翻一页：新内容按 dedupeKey 去重后再接上，一条新的都没有就说明到底了。 */
    suspend fun loadMore() {
        if (loadingMore || noMore) return
        loadingMore = true
        val next = page + 1
        val fresh = MediaAggregator.feed(MediaKind.SHORT_VIDEO, 8, page = next)
            .filter { candidate -> items.none { it.dedupeKey == candidate.dedupeKey || it.id == candidate.id } }
        if (fresh.isEmpty()) noMore = true else {
            items = items + fresh
            page = next
        }
        loadingMore = false
    }

    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize().background(C.Bg), contentAlignment = Alignment.Center) {
            Text("渠道还在加载…", color = C.Muted, fontSize = 12.sp)
        }
        return
    }

    val pagerState = rememberPagerState(pageCount = { items.size })

    // 一次只翻一条、并且要划够距离才翻页，翻页动画也放柔一点
    val fling = PagerDefaults.flingBehavior(
        state = pagerState,
        pagerSnapDistance = PagerSnapDistance.atMost(1),
        snapAnimationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        snapPositionalThreshold = 0.62f
    )

    // 用 settledPage 而不是 currentPage：手指滑过中线时先不切，松手停稳了才换视频
    LaunchedEffect(pagerState.settledPage, items.size) {
        if (items.isNotEmpty()) {
            NowPlaying.play(items, pagerState.settledPage.coerceIn(0, items.lastIndex))
        }
        // 滑到倒数第二条时提前拉下一页，翻到底不会停住
        if (pagerState.settledPage >= items.size - 2 && items.isNotEmpty()) {
            loadMore()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        VerticalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            flingBehavior = fling
        ) { page ->
            ShortPage(items[page])
        }

        // 顶部 Tab
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 14.dp, start = 18.dp, end = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("推荐", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
            Spacer(Modifier.width(16.dp))
            Text("关注", fontSize = 14.sp, color = Color.White.copy(alpha = 0.6f))
            Spacer(Modifier.weight(1f))
            Icon(Icons.Filled.Search, "搜索", tint = Color.White, modifier = Modifier.size(19.dp))
        }

        Text(
            "上滑切换",
            fontSize = 10.sp,
            color = Color.White.copy(alpha = 0.4f),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 74.dp)
        )

        // B 站把清晰度降档了就说清楚，不能让界面默认显示假的档位
        NowPlaying.qualityNotice?.let { notice ->
            Text(
                notice,
                fontSize = 10.sp,
                color = C.Gold,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 96.dp, start = 18.dp, end = 18.dp)
            )
        }

        // 流到底了如实说一句，不放循环重复的假内容
        if (noMore && items.isNotEmpty() && pagerState.settledPage >= items.lastIndex) {
            Text(
                "这一轮已经到底了 · 去搜索找更多",
                fontSize = 10.sp,
                color = Color.White.copy(alpha = 0.45f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 56.dp)
            )
        } else if (loadingMore && items.isNotEmpty() && pagerState.settledPage >= items.lastIndex) {
            Text(
                "正在取下一批…",
                fontSize = 10.sp,
                color = Color.White.copy(alpha = 0.45f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 56.dp)
            )
        }
    }
}

@Composable
private fun ShortPage(item: MediaItem) {
    // 只有「当前这一条」才把画面绑到播放器，其它页只是列表里的邻近项
    val isCurrent = NowPlaying.current?.id == item.id
    val exo = if (isCurrent) NowPlaying.videoPlayer(LocalContext.current) else null

    Box(Modifier.fillMaxSize()) {
        // 背景：真实流就出画面，没有流（或还没 resolve 完）才用封面渐变占位
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.linearGradient(listOf(Color(item.gradient.start), Color(item.gradient.end))))
        )
        if (exo != null) {
            // 竖屏视频铺满屏幕（裁掉一点边无所谓），但横屏/方视频必须按比例完整显示，
            // 否则 16:9 的画面被竖屏放大后只剩中间一条，上下左右全切掉
            var playerView by remember(item.id) { mutableStateOf<PlayerView?>(null) }
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        player = exo
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                    }
                },
                update = { playerView = it },
                modifier = Modifier.fillMaxSize()
            )
            DisposableEffect(exo) {
                val listener = object : Player.Listener {
                    override fun onVideoSizeChanged(videoSize: VideoSize) {
                        val w = videoSize.width
                        val h = videoSize.height
                        if (w > 0 && h > 0) {
                            playerView?.resizeMode = if (w > h) {
                                AspectRatioFrameLayout.RESIZE_MODE_FIT
                            } else {
                                AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                            }
                        }
                    }
                }
                exo.addListener(listener)
                onDispose { exo.removeListener(listener) }
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.45f),
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.55f),
                            Color.Black.copy(alpha = 0.85f)
                        )
                    )
                )
        )

        if (exo == null) {
            Text(
                item.title,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = 0.92f),
                lineHeight = 46.sp,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp, bottom = 90.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(Color(0xFFFF6B84), Color(0xFF8B2BFF))))
                    .border(1.5.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    item.author.removePrefix("@").take(1),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }
            RailAction(Icons.Filled.Share, "分享")
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(Color(item.gradient.end), C.Bg)))
                    .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape)
                    .rotate(20f),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.MusicNote, null, tint = Color.White, modifier = Modifier.size(15.dp))
            }
        }

        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = 16.dp, end = 80.dp, bottom = 92.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item.author, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                Spacer(Modifier.width(8.dp))
                SourceBadge(item.source)
            }
            Spacer(Modifier.height(7.dp))
            Text(
                item.description,
                fontSize = 12.5.sp,
                color = Color.White.copy(alpha = 0.88f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(9.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.MusicNote, null, tint = Color.White.copy(alpha = 0.75f), modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(5.dp))
                Text(
                    "原声 · ${item.author.removePrefix("@")}",
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.7f)
                )
                if (item.likes.isNotBlank()) {
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "${item.likes} 播放",
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.55f)
                    )
                }
            }
            // B 站把清晰度降档了就说清楚（真正显示位置在页面底部，这里只在当前条补错误原文）
            if (isCurrent) {
                NowPlaying.streamError?.let { err ->
                    Spacer(Modifier.height(7.dp))
                    Text(err, fontSize = 10.sp, color = Color(0xFFFFB4C1))
                }
            }
        }
    }
}

@Composable
private fun RailAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color = Color.White,
    onClick: (() -> Unit)? = null
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(enabled = onClick != null) { onClick?.invoke() }
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, fontSize = 10.sp, color = Color.White)
    }
}