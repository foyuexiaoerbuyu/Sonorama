package com.sonorama.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.data.local.Library
import com.sonorama.app.data.local.Settings
import com.sonorama.app.data.Catalog
import com.sonorama.app.data.DownloadStore
import kotlinx.coroutines.launch
import com.sonorama.app.player.NowPlaying
import com.sonorama.app.ui.components.GradientCover
import com.sonorama.app.ui.components.IconCircle
import com.sonorama.app.ui.components.SourceBadge
import com.sonorama.app.ui.components.ThinBar
import com.sonorama.app.ui.theme.C
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.ui.PlayerView
import android.app.Activity
import android.content.pm.ActivityInfo

/**
 * 追剧播放页：16:9 播放器 + 选集条。
 * 真实播放地址来自渠道 resolve 结果；接上后这里换成 PlayerView 即可。
 */
@Composable
fun VideoPlayerScreen(
    filmId: String?,
    episode: Int,
    onBack: () -> Unit,
    onOpenFilm: (MediaItem) -> Unit,
    onSelectEpisode: (MediaItem, Int) -> Unit = { _, _ -> },
    onOpenPlaylists: (String) -> Unit = {}
) {
    val film = remember(filmId) {
        Catalog.find(filmId)
            ?: NowPlaying.current?.takeIf { it.id == filmId }
            ?: Catalog.films().firstOrNull()
    }
    if (film == null) {
        Box(Modifier.fillMaxSize().background(C.Bg), contentAlignment = Alignment.Center) {
            Text("内容已失效，返回重新选择", color = C.Muted, fontSize = 13.sp)
        }
        return
    }
    // 集数未知（比如从历史快照还原、渠道没给总集数）时不硬夹到 EP01，
    // 否则从「看到第 3 集」的历史点进来会被强行退回第一集
    val ep = if (film.episodeCount > 0) {
        episode.coerceIn(1, film.episodeCount)
    } else {
        episode.coerceAtLeast(1)
    }

    var fullscreen by remember { mutableStateOf(false) }
    var landscape by remember { mutableStateOf(true) }
    var showSpeed by remember { mutableStateOf(false) }
    var showQuality by remember { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    var showIntro by remember { mutableStateOf(false) }
    var showOutro by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // 连播是播放器自己推进的，路由上的 episode 不会跟着变；
    // 界面上「现在播到第几集」必须听播放器的，否则自动接上 EP02 后标题还写着 EP01。
    val liveEp = if (NowPlaying.current?.id == film.id) NowPlaying.episode else ep

    // 全屏时把状态栏/导航栏收掉，退出时还原
    val view = LocalView.current
    val context = LocalContext.current
    DisposableEffect(fullscreen) {
        val activity = view.context as? Activity
        val controller = activity?.let { WindowCompat.getInsetsController(it.window, view) }
        if (fullscreen) {
            controller?.hide(WindowInsetsCompat.Type.systemBars())
            controller?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }

    // 全屏 = 横屏播放（允许左右横屏切换）；退出全屏回到跟随系统。
    // 这里用 LaunchedEffect 而不是 DisposableEffect，避免横竖屏切换时先被重置一次导致闪一下。
    LaunchedEffect(fullscreen, landscape) {
        val activity = view.context as? Activity ?: return@LaunchedEffect
        activity.requestedOrientation = when {
            fullscreen && landscape -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            fullscreen -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    // 离开页面时一定要放开方向锁，否则回到首页还是横的
    DisposableEffect(Unit) {
        onDispose {
            (view.context as? Activity)?.requestedOrientation =
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }
    BackHandler(enabled = fullscreen) { fullscreen = false }

    // 进页面就按本地续播点起播；离开时立刻落盘，不等心跳
    LaunchedEffect(film.id, ep) {
        if (NowPlaying.current?.id != film.id || NowPlaying.episode != ep) {
            NowPlaying.playFilm(film, ep)
        }
    }
    DisposableEffect(film.id, ep) {
        onDispose { NowPlaying.flushProgress() }
    }

    Box(Modifier.fillMaxSize().background(if (fullscreen) Color.Black else C.Bg)) {
    Column(Modifier.fillMaxSize()) {
        if (!fullscreen) {
            Row(
                Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconCircle(Icons.Filled.ArrowBack, "返回", size = 30.dp, iconSize = 17.dp, onClick = onBack)
                Spacer(Modifier.width(10.dp))
                Text(
                    "${film.title} · EP${liveEp.toString().padStart(2, '0')}",
                    fontSize = 13.sp,
                    color = C.Text,
                    modifier = Modifier.weight(1f)
                )
                IconCircle(Icons.Filled.MoreVert, "更多", size = 30.dp, iconSize = 17.dp, onClick = { showMore = true })
            }
        }

        // 播放器：真实流接进来后这里就是 ExoPlayer 的画面，上面再叠一层自绘控件
        Box(
            Modifier
                .then(
                    if (fullscreen) Modifier.fillMaxSize()
                    else Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                )
                .background(
                    if (fullscreen) androidx.compose.ui.graphics.SolidColor(Color.Black)
                    else Brush.linearGradient(
                        listOf(Color(film.gradient.start), Color(film.gradient.end))
                    )
                )
        ) {
            val exoPlayer = remember(film.id, ep) { NowPlaying.videoPlayer(context) }
            if (exoPlayer != null) {
                AndroidView(
                    factory = { ctx ->
                        PlayerView(ctx).apply {
                            useController = false
                            player = exoPlayer
                            setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    "EPISODE ${liveEp.toString().padStart(2, '0')}",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White.copy(alpha = 0.3f),
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 14.dp)
                )
            }

            // 取流状态：B 站要先查 cid、PPNix 要先读详情页，中间这一两百毫秒给个提示
            if (NowPlaying.isResolving) {
                Text(
                    "正在获取片源…",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.75f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.45f))
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
            NowPlaying.streamError?.let { msg ->
                Text(
                    msg,
                    fontSize = 12.sp,
                    color = Color(0xFFFFB4C1),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 24.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }

            // 倒计时期间不画中间的播放键：那一帧已经播完，按钮只会挡在倒计时卡片上
            if (!NowPlaying.isResolving && NowPlaying.streamError == null && NowPlaying.upcomingEpisode == null) {
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape)
                        .clickable { NowPlaying.togglePlay() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        if (NowPlaying.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        "播放",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)))
                    )
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                VideoSeekBar(NowPlaying.progress) { NowPlaying.seekToFraction(it) }
                Spacer(Modifier.height(7.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${formatMs(NowPlaying.positionMs)} / ${formatMs(NowPlaying.durationMs)}", fontSize = 9.5.sp, color = Color.White.copy(alpha = 0.72f))
                    if (NowPlaying.sleepRemainingMs > 0L || NowPlaying.sleepAtTrackEnd) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (NowPlaying.sleepRemainingMs > 0L)
                                "睡眠 ${formatMs(NowPlaying.sleepRemainingMs)}"
                            else "睡眠 · 片尾",
                            fontSize = 9.5.sp,
                            color = C.Red,
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .clickable { showSleep = true }
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        qualityLabelOf(film, NowPlaying.qualityText),
                        fontSize = 9.5.sp,
                        color = if (NowPlaying.qualityNotice != null) C.Gold else Color.White.copy(alpha = 0.9f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .clickable { showQuality = true }
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                    // 被渠道降档了就说清楚，别让界面上的 1080P 继续骗人
                    NowPlaying.qualityNotice?.let {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "降档",
                            fontSize = 9.sp,
                            color = C.Gold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(5.dp))
                                .background(C.Gold.copy(alpha = 0.16f))
                                .padding(horizontal = 5.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        speedLabel(NowPlaying.playbackSpeed),
                        fontSize = 9.5.sp,
                        color = Color.White.copy(alpha = 0.9f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .clickable { showSpeed = true }
                            .padding(horizontal = 6.dp, vertical = 3.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    if (fullscreen) {
                        Icon(
                            Icons.Filled.ScreenRotation,
                            if (landscape) "切到竖屏" else "切到横屏",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .clickable { landscape = !landscape }
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Icon(
                        if (fullscreen) Icons.Filled.Close else Icons.Filled.Fullscreen,
                        if (fullscreen) "退出全屏" else "全屏",
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .clickable { fullscreen = !fullscreen }
                    )
                }
            }

            // 本集播完的连播倒计时：给 3 秒，能取消，也能立刻接上
            NowPlaying.upcomingEpisode?.let { nextEp ->
                Row(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 84.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(10.dp))
                        .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "EP${nextEp.toString().padStart(2, '0')} 将在 " +
                            "${((NowPlaying.upcomingRemainingMs + 999) / 1000).coerceAtLeast(1)} 秒后播放",
                        fontSize = 11.sp,
                        color = Color.White
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "取消",
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.66f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { NowPlaying.cancelUpcoming() }
                            .padding(horizontal = 7.dp, vertical = 4.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "立即播放",
                        fontSize = 11.sp,
                        color = C.Red,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(C.Red.copy(alpha = 0.14f))
                            .clickable { NowPlaying.playUpcomingNow() }
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            NowPlaying.qualityNotice?.let { notice ->
                Spacer(Modifier.height(6.dp))
                Text(notice, fontSize = 9.5.sp, color = C.Gold)
            }
        }

        if (!fullscreen) Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
            Spacer(Modifier.height(14.dp))
            Text(film.title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Text)
            Spacer(Modifier.height(5.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                film.score?.let {
                    Text(it, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFFD166))
                    Spacer(Modifier.width(8.dp))
                }
                Text(film.subtitle, fontSize = 10.5.sp, color = C.Muted)
                Spacer(Modifier.width(8.dp))
                SourceBadge(film.source)
            }

            Spacer(Modifier.height(16.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(end = 18.dp)
            ) {
                items((1..film.episodeCount.coerceAtLeast(1)).toList()) { index ->
                    val active = index == liveEp
                    Box(
                        Modifier
                            .width(52.dp)
                            .height(34.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (active) Color(0x29FF3D5E) else Color.White.copy(alpha = 0.06f))
                            .border(1.dp, if (active) Color(0x80FF3D5E) else C.Line, RoundedCornerShape(8.dp))
                            .clickable { onSelectEpisode(film, index) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "EP${index.toString().padStart(2, '0')}",
                            fontSize = 10.sp,
                            color = if (active) Color(0xFFFF8B9E) else Color(0xFFC9C9D6)
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("接下来播放", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
                Text("自动连播 已开", fontSize = 10.5.sp, color = C.Muted2)
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(C.Card)
                    .border(1.dp, C.Line, RoundedCornerShape(12.dp))
                    .clickable { onOpenFilm(film) }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GradientCover(film.gradient, Modifier.size(34.dp), corner = 9.dp, coverUrl = film.coverUrl)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "EP${(liveEp + 1).toString().padStart(2, '0')} · 下一集",
                        fontSize = 12.5.sp,
                        color = C.Text
                    )
                    Text(
                        if (film.durationMs > 0) formatMs(film.durationMs) else "时长未知",
                        fontSize = 10.sp,
                        color = C.Muted2
                    )
                }
                Icon(Icons.Filled.PlayArrow, null, tint = C.Muted, modifier = Modifier.size(18.dp))
            }

            Spacer(Modifier.height(16.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.03f))
                    .border(1.dp, C.Line, RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                val saved = Library.resumeOf(film.id)
                Text(
                    if (saved != null) {
                        val durText = if (saved.durationMs > 0L) {
                            "${formatMs(saved.positionMs)} / ${formatMs(saved.durationMs)}" +
                                "（${(saved.fraction * 100).toInt()}%）"
                        } else {
                            "${formatMs(saved.positionMs)} / 时长待确认"
                        }
                        "已存本机续播点：第${saved.episode.toString().padStart(2, '0')}集 $durText，" +
                            "下次打开这一集自动从这里接上。总时长按播放器实际时长记录。" +
                            "只在渠道接口支持时才同步回原账号。"
                    } else {
                        "本集还没留下续播点：每 2 秒自动写一次盘，看到 3 秒后才会记住；" +
                            "离结尾 8 秒内视为看完，卡片自动消失。只在渠道接口支持时才同步回原账号。"
                    },
                    fontSize = 10.5.sp,
                    lineHeight = 18.sp,
                    color = C.Muted2
                )
            }
            Spacer(Modifier.height(22.dp))
        }
    }

        if (showSpeed) {
            OptionSheet(
                title = "倍速播放",
                options = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).map {
                    Option(speedLabel(it), it == NowPlaying.playbackSpeed) { NowPlaying.setSpeed(it) }
                },
                onDismiss = { showSpeed = false }
            )
        }
        if (showQuality) {
            val bili = film.source.id == "bili-video"
            OptionSheet(
                title = if (bili) "清晰度" else "清晰度 · 该源只有一档",
                options = if (bili) {
                    listOf(
                        Triple(80, "1080P", "高清"),
                        Triple(64, "720P", "标清"),
                        Triple(32, "480P", "流畅")
                    ).map { (qn, label, note) ->
                        Option(
                            label = "$label · $note",
                            selected = NowPlaying.effectiveQn == qn,
                            onClick = { NowPlaying.setQuality(qn) }
                        )
                    }
                } else {
                    listOf(
                        Option(
                            label = "1080P · 源站单一码率",
                            selected = true,
                            onClick = { }
                        )
                    )
                },
                onDismiss = { showQuality = false }
            )
        }
        if (showMore) {
            val favorite = Library.isFavorite(film.id)
            val subscribed = Library.isSubscribed(film.id)
            OptionSheet(
                title = "更多 · ${film.title}",
                options = buildList {
                    add(
                        Option(
                            when {
                                NowPlaying.sleepAtTrackEnd -> "睡眠定时 · 本集播完停"
                                NowPlaying.sleepRemainingMs > 0L ->
                                    "睡眠定时 · 剩 ${formatMs(NowPlaying.sleepRemainingMs)}"
                                else -> "睡眠定时（听着睡）"
                            },
                            false
                        ) { showSleep = true }
                    )
                    add(Option("从头播放", false) { NowPlaying.seekTo(0L) })
                    // 跳过片头 / 片尾：这里改的是「本剧」，换别的剧不受影响
                    val introNow = Settings.introSecOf(film.id)
                    val outroNow = Settings.outroSecOf(film.id)
                    val tuned = Settings.hasFilmSkip(film.id)
                    add(
                        Option(
                            if (introNow > 0) {
                                "跳过片头 · " + (if (tuned) "本剧" else "默认") + " $introNow 秒"
                            } else "跳过片头 · 关",
                            false
                        ) { showIntro = true }
                    )
                    add(
                        Option(
                            if (outroNow > 0) {
                                "跳过片尾 · " + (if (tuned) "本剧" else "默认") + " $outroNow 秒"
                            } else "跳过片尾 · 关",
                            false
                        ) { showOutro = true }
                    )
                    if (liveEp < film.episodeCount) {
                        add(
                            Option(
                                "播放下一集 · EP${(liveEp + 1).toString().padStart(2, '0')}",
                                false
                            ) { onSelectEpisode(film, liveEp + 1) }
                        )
                    }
                    if (liveEp < film.episodeCount) {
                        add(Option(if (subscribed) "取消追剧" else "加入追剧", false) { Library.toggleSubscription(film) })
                    }
                    add(Option("加入片单", false) { showPicker = true })
                    // 离线缓存：只对直链流有效（PPNix 的 HLS 会如实拒绝）
                    val cached = DownloadStore.isDownloaded(film, liveEp)
                    val downloading = DownloadStore.isDownloading(film, liveEp)
                    val dlProgress = DownloadStore.progressMap[DownloadStore.keyOf(film, liveEp)]
                    add(
                        Option(
                            when {
                                cached -> "删除离线缓存 · EP${liveEp.toString().padStart(2, '0')}"
                                downloading -> dlProgress?.let { p ->
                                    if (p.total > 0) "正在缓存 ${(p.done * 100 / p.total)}%"
                                    else "正在缓存…"
                                } ?: "正在缓存…"
                                else -> "缓存本集到本地"
                            },
                            false
                        ) {
                            if (cached) {
                                DownloadStore.recordOf(film, liveEp)?.let { DownloadStore.delete(it) }
                            } else if (!downloading) {
                                scope.launch { DownloadStore.download(film, liveEp) }
                            }
                        }
                    )
                    add(Option(if (favorite) "取消收藏" else "加入收藏", false) { Library.toggleFavorite(film) })
                    add(
                        Option(
                            if (film.kind == com.sonorama.app.core.model.MediaKind.SERIES) "分享这部剧" else "分享",
                            false
                        ) {
                            shareItem(
                                context,
                                film,
                                if (film.kind == com.sonorama.app.core.model.MediaKind.SERIES) " · 第${liveEp}集" else ""
                            )
                        }
                    )
                    add(
                        Option("清空本剧续播点", false) { Library.clearResume(film.id) }
                    )
                },
                onDismiss = { showMore = false }
            )
        }
        if (showSleep) {
            val idle = NowPlaying.sleepRemainingMs == 0L && !NowPlaying.sleepAtTrackEnd
            OptionSheet(
                title = "睡眠定时 · 到点淡出并暂停",
                options = buildList {
                    add(Option("关闭定时", idle) { NowPlaying.cancelSleepTimer() })
                    listOf(1, 5, 15, 30, 45, 60).forEach { minutes ->
                        add(
                            Option(
                                "$minutes 分钟后停止",
                                NowPlaying.sleepMinutes == minutes
                            ) { NowPlaying.setSleepTimer(minutes) }
                        )
                    }
                    add(
                        Option("本集播完停止", NowPlaying.sleepAtTrackEnd) {
                            NowPlaying.sleepUntilTrackEnd()
                        }
                    )
                },
                onDismiss = { showSleep = false }
            )
        }
        if (showIntro) {
            val cur = Settings.introSecOf(film.id)
            OptionSheet(
                title = buildString {
                    append("跳过片头 · ${film.title}")
                    append(if (Settings.hasFilmSkip(film.id)) "（本剧单独设置）" else "（跟随默认 ${Settings.skipIntroSec} 秒）")
                },
                options = Settings.SKIP_CHOICES.map { sec ->
                    Option(
                        if (sec == 0) "不跳片头" else "跳过前 $sec 秒",
                        sec == cur
                    ) {
                        Settings.setFilmSkip(film.id, sec, Settings.outroSecOf(film.id))
                    }
                },
                onDismiss = { showIntro = false }
            )
        }
        if (showOutro) {
            val cur = Settings.outroSecOf(film.id)
            OptionSheet(
                title = buildString {
                    append("跳过片尾 · ${film.title}")
                    append(if (Settings.hasFilmSkip(film.id)) "（本剧单独设置）" else "（跟随默认 ${Settings.skipOutroSec} 秒）")
                },
                options = Settings.SKIP_CHOICES.map { sec ->
                    Option(
                        if (sec == 0) "不跳片尾" else "提前 $sec 秒收尾，直接接下一集",
                        sec == cur
                    ) {
                        Settings.setFilmSkip(film.id, Settings.introSecOf(film.id), sec)
                    }
                },
                onDismiss = { showOutro = false }
            )
        }
        if (showPicker) {
            PlaylistPickerSheet(
                item = film,
                onDismiss = { showPicker = false },
                onOpenPlaylists = onOpenPlaylists
            )
        }
    }
}

/** 清晰度文案：渠道返回的 quality 有时是「第N集」这种非画质串，只有 xxxP 才当画质用。 */
private fun qualityLabelOf(film: MediaItem, quality: String): String =
    quality.takeIf { it.endsWith("P") } ?: if (film.source.id == "bili-video") "720P" else "1080P"

/** 倍速显示文案：1.0 显示成「1.0x」，整数也带一位小数，视觉上和其他 App 一致。 */
private fun speedLabel(speed: Float): String {
    val text = if (speed == speed.toInt().toFloat()) "${speed.toInt()}.0" else speed.toString()
    return "${text}x"
}

/** 弹层里的一行选项。 */
private class Option(
    val label: String,
    val selected: Boolean,
    val onClick: () -> Unit
)

/** 底部选项弹层：倍速、清晰度共用。 */
@Composable
private fun OptionSheet(title: String, options: List<Option>, onDismiss: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable { onDismiss() },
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
            Text(
                title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = C.Text,
                modifier = Modifier.padding(start = 18.dp, bottom = 8.dp)
            )
            options.forEach { option ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            option.onClick()
                            onDismiss()
                        }
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        option.label,
                        fontSize = 13.sp,
                        color = if (option.selected) C.Red else C.Text
                    )
                    Spacer(Modifier.weight(1f))
                    if (option.selected) {
                        Text("当前", fontSize = 10.5.sp, color = C.Red)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

/** 影视进度条：点击任意位置跳转，松手即落盘。 */
@Composable
private fun VideoSeekBar(progress: Float, onSeek: (Float) -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(18.dp)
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
                .height(2.5.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color.White.copy(alpha = 0.22f))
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
    }
}

/** 毫秒 → m:ss / h:mm:ss，影视时间轴用。 */
internal fun formatMs(ms: Long): String {
    val total = (ms.coerceAtLeast(0L) / 1000L)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}