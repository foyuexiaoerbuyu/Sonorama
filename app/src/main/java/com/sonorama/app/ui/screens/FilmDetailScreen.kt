package com.sonorama.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.core.model.MediaKind
import com.sonorama.app.data.local.Library
import com.sonorama.app.data.Catalog
import com.sonorama.app.player.NowPlaying
import com.sonorama.app.ui.components.GradientCover
import com.sonorama.app.ui.components.IconCircle
import com.sonorama.app.ui.components.RemoteImage
import com.sonorama.app.ui.components.SectionHeader
import com.sonorama.app.ui.components.SourceBadge
import com.sonorama.app.ui.theme.C

/**
 * 影视详情：头部大图 + 评分 + 选集。
 * 剧集列表由渠道返回，这里只负责渲染与「第几集」的本地记录。
 */
@Composable
fun FilmDetailScreen(
    filmId: String,
    onBack: () -> Unit,
    onPlay: (MediaItem, Int) -> Unit,
    onOpenPlaylists: (String) -> Unit = {},
    onOpenFilm: (String) -> Unit = {}
) {
    // 真实渠道没有「详情接口」，所以先从进程内缓存按 id 找回这条内容；
    // 找不回来就明说失效，绝不拿别的剧顶上
    val film = remember(filmId) {
        Catalog.find(filmId) ?: NowPlaying.current?.takeIf { it.id == filmId }
    }
    if (film == null) {
        Box(Modifier.fillMaxSize().background(C.Bg), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("这条内容的详情已经失效了", color = C.Text, fontSize = 14.sp)
                Spacer(Modifier.height(10.dp))
                Text("可能是进程重启后缓存被清掉了，回去重新选一次", color = C.Muted, fontSize = 11.5.sp)
                Spacer(Modifier.height(18.dp))
                Text("返回", fontSize = 13.sp, color = C.Red, modifier = Modifier.clickable { onBack() })
            }
        }
        return
    }
    var subscribed by remember { mutableStateOf(Library.isSubscribed(film.id)) }
    var showPicker by remember { mutableStateOf(false) }
    val resume = Library.resumeOf(film.id)
    // 有续播点就停在上次那一集，没有才从第 1 集开始
    var currentEpisode by remember(film.id) { mutableStateOf(resume?.episode ?: 1) }

    Column(Modifier.fillMaxSize().background(C.Bg).navigationBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {

            // 头部
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(250.dp)
                    .background(Brush.verticalGradient(listOf(Color(film.gradient.start), Color(film.gradient.end))))
            ) {
                // 有真实封面就拿它当背景，没有才只用渐变；两种都不会闪白
                film.coverUrl?.takeIf { it.isNotBlank() }?.let { url ->
                    RemoteImage(url, Modifier.fillMaxSize(), corner = 0.dp)
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color.Black.copy(alpha = 0.30f),
                                        Color.Black.copy(alpha = 0.15f),
                                        Color(0xFF0C0C11).copy(alpha = 0.92f)
                                    )
                                )
                            )
                    )
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color(0xFF0C0C11).copy(alpha = 0.96f))
                            )
                        )
                )
                // 一张柔和的径向光晕，避免头部大图过于空旷（不用文字底纹，像骨架屏）
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                listOf(
                                    Color(film.gradient.end).copy(alpha = 0.55f),
                                    Color.Transparent
                                )
                            )
                        )
                )
                Box(Modifier.align(Alignment.TopStart).padding(16.dp)) {
                    IconCircle(
                        Icons.Filled.ArrowBack, "返回", size = 32.dp, iconSize = 17.dp,
                        background = Color.Black.copy(alpha = 0.35f), tint = Color.White,
                        onClick = onBack
                    )
                }
                Row(
                    Modifier.align(Alignment.BottomStart).padding(18.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            film.title,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            film.score?.let {
                                Text(it, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFFD166))
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(film.subtitle, fontSize = 11.sp, color = Color.White.copy(alpha = 0.7f))
                        }
                        Spacer(Modifier.height(8.dp))
                        SourceBadge(film.source)
                    }
                    Spacer(Modifier.width(12.dp))
                    // 竖版海报位：接真实渠道后换成 cover 图
                    GradientCover(
                        film.gradient,
                        Modifier.width(86.dp).height(118.dp),
                        corner = 10.dp,
                        coverUrl = film.coverUrl
                    ) {
                        Text(
                            film.title,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.BottomStart).padding(8.dp)
                        )
                    }
                }
            }

            Column(Modifier.padding(horizontal = 18.dp)) {
                Spacer(Modifier.height(14.dp))
                if (resume != null && resume.episode == currentEpisode) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.04f))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.History, null, tint = C.Red, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(7.dp))
                        Text(
                            "上次看到 EP${resume.episode.toString().padStart(2, '0')} " +
                                "${formatClock(resume.positionMs)}，" +
                                "还剩 ${formatClock(resume.durationMs - resume.positionMs)}",
                            fontSize = 10.5.sp,
                            color = C.Muted,
                            modifier = Modifier.weight(1f)
                        )
                        Text("${(resume.fraction * 100).toInt()}%", fontSize = 10.5.sp, color = C.Text)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Row(
                        Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(Color.White)
                            .clickable { onPlay(film, currentEpisode) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Filled.PlayArrow, null, tint = Color(0xFF111111), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (resume != null && resume.episode == currentEpisode) {
                                "继续看 EP${currentEpisode.toString().padStart(2, '0')}"
                            } else {
                                "播放 EP${currentEpisode.toString().padStart(2, '0')}"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF111111)
                        )
                    }
                    Row(
                        Modifier
                            .width(108.dp)
                            .height(42.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(1.dp, C.Line, RoundedCornerShape(11.dp))
                            .clickable {
                                subscribed = Library.toggleSubscription(film)
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            if (subscribed) Icons.Filled.Check else Icons.Filled.Add,
                            null,
                            tint = C.Text,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (subscribed) "已追剧" else "追剧",
                            fontSize = 13.sp,
                            color = C.Text
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    // 加入片单：装的是这部影视本身，点开就回到这一部
                    Box(
                        Modifier
                            .width(88.dp)
                            .height(42.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(1.dp, C.Line, RoundedCornerShape(11.dp))
                            .clickable { showPicker = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Filled.PlaylistAdd,
                                null,
                                tint = C.Text,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(3.dp))
                            Text("片单", fontSize = 13.sp, color = C.Text)
                        }
                    }
                }

                // 同名不同源的版本：主源挂了可以换一部同名的，没有就整块不显示
                val sameTitle = remember(film.id) {
                    Catalog.all().filter {
                        it.id != film.id &&
                            it.title.trim() == film.title.trim() &&
                            (it.kind == MediaKind.MOVIE || it.kind == MediaKind.SERIES) &&
                            it.source.name != film.source.name
                    }
                }
                if (sameTitle.isNotEmpty()) {
                    SectionHeader("其他来源", trailing = "${sameTitle.size} 个")
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        sameTitle.forEach { other ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White.copy(alpha = 0.05f))
                                    .border(1.dp, C.Line, RoundedCornerShape(10.dp))
                                    .clickable { onOpenFilm(other.id) }
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SourceBadge(other.source)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    other.subtitle.ifBlank { "${other.episodeCount} 集" },
                                    fontSize = 11.sp,
                                    color = C.Muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text("换到这部", fontSize = 11.sp, color = C.Text)
                            }
                        }
                    }
                }

                SectionHeader(
                    "选集",
                    trailing = if (film.episodeCount > 1) "共 ${film.episodeCount} 集" else "单片"
                )

                var descEp by remember(film.id) { mutableStateOf(false) }
                var expanded by remember(film.id) { mutableStateOf(false) }
                val allEpisodes = (1..(film.episodeCount.coerceAtLeast(1))).toList()
                val ordered = if (descEp) allEpisodes.reversed() else allEpisodes
                val folded = ordered.size > EPISODE_FOLD
                val shownEpisodes = if (folded && !expanded) ordered.take(EPISODE_FOLD) else ordered

                if (allEpisodes.size > 1) {
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (descEp) "倒序（最新在前）" else "正序（从第一集开始）",
                            fontSize = 10.5.sp,
                            color = C.Muted,
                            modifier = Modifier.clickable { descEp = !descEp }
                        )
                        Spacer(Modifier.weight(1f))
                        if (folded) {
                            Text(
                                if (expanded) "收起" else "展开全部 ${allEpisodes.size} 集",
                                fontSize = 10.5.sp,
                                color = C.Text,
                                modifier = Modifier.clickable { expanded = !expanded }
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    shownEpisodes.chunked(5).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { ep ->
                                // 渠道没给更新进度时默认全部可点，否则整排都是灰的
                                val available = film.updatedEpisodes == 0 || ep <= film.updatedEpisodes
                                val active = ep == currentEpisode
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .height(38.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(
                                            if (active) Color(0x29FF3D5E) else Color.White.copy(alpha = 0.06f)
                                        )
                                        .border(
                                            1.dp,
                                            if (active) Color(0x80FF3D5E) else C.Line,
                                            RoundedCornerShape(9.dp)
                                        )
                                        .clickable(enabled = available) {
                                            currentEpisode = ep
                                            onPlay(film, ep)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "EP${ep.toString().padStart(2, '0')}",
                                        fontSize = 11.5.sp,
                                        color = when {
                                            active -> Color(0xFFFF8B9E)
                                            available -> Color(0xFFC9C9D6)
                                            else -> C.Muted2
                                        },
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                }
                            }
                            repeat(5 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }

                // 渠道没给简介就整块不显示，不留「暂无简介」这种像占位的空块
                if (film.description.isNotBlank()) {
                    SectionHeader("简介")
                    Text(
                        film.description,
                        fontSize = 12.sp,
                        lineHeight = 22.sp,
                        color = Color(0xFFA6A6B5)
                    )
                }

                // 演职员只能从渠道给的 author 里拆；PPNix 这类源会把来源名塞在 author 里，
                // 不能把它当演员显示，拆不出真人就整块不显示，不留空标题和假「全部」
                val cast = film.author.split("/")
                    .map { it.trim() }
                    .filter { it.isNotBlank() && !it.equals(film.source.name, ignoreCase = true) }
                    .filterNot { it.contains("ppnix", ignoreCase = true) }
                    .take(5)
                if (cast.isNotEmpty()) {
                    SectionHeader("演职员")
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        cast.forEach { name ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                        .background(C.Card2)
                                        .border(1.dp, C.Line, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(name.take(1), fontSize = 13.sp, color = Color(0xFFB9B9C8))
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(name, fontSize = 10.sp, color = C.Muted, maxLines = 1)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(18.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.03f))
                        .border(1.dp, C.Line, RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        "剧集列表与播放地址由「${film.source.name}」返回，客户端适配层转换成统一模型；观看进度只保存在本机。",
                        fontSize = 10.5.sp,
                        lineHeight = 18.sp,
                        color = C.Muted2
                    )
                }
                Spacer(Modifier.height(22.dp))
            }
        }
    }

    if (showPicker) {
        PlaylistPickerSheet(
            item = film,
            onDismiss = { showPicker = false },
            onOpenPlaylists = onOpenPlaylists
        )
    }
}

/** 集数超过这个数就先折起来，避免一屏几百个按钮。 */
private const val EPISODE_FOLD = 15