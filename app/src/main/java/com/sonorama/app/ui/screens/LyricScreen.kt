package com.sonorama.app.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonorama.app.core.model.LyricLine
import kotlinx.coroutines.delay
import com.sonorama.app.data.source.SourceRegistry
import com.sonorama.app.player.NowPlaying
import com.sonorama.app.ui.components.IconCircle
import com.sonorama.app.ui.theme.C

/**
 * 全屏歌词。
 *
 * 歌词来自渠道本身（网易云 / QQ 音乐的 LRC 接口），没有时间轴的纯文本会退化成静态滚动；
 * 渠道没给歌词就如实说「暂无歌词」，不拿占位文案凑数。
 */
@Composable
fun LyricScreen(onBack: () -> Unit) {
    val item = NowPlaying.current
    val listState = rememberLazyListState()
    var lines by remember(item?.id) { mutableStateOf<List<LyricLine>>(emptyList()) }
    var loading by remember(item?.id) { mutableStateOf(true) }
    var provider by remember(item?.id) { mutableStateOf("") }
    var wordTimed by remember(item?.id) { mutableStateOf(false) }

    LaunchedEffect(item?.id) {
        val current = item ?: return@LaunchedEffect
        loading = true
        val lyric = SourceRegistry.lyricOf(current)
        lines = lyric?.lines.orEmpty()
        provider = lyric?.provider.orEmpty()
        wordTimed = lyric?.hasWordTiming == true
        loading = false
    }

    // 逐字高亮要跟着「秒级跳动」的进度走不顺滑，本地按 33ms 自己往前推，
    // 每 500ms 拿到新的真实进度就重新对齐一次，不会漂。
    val anchorMs = NowPlaying.positionMs
    val playing = NowPlaying.isPlaying
    var smoothMs by remember(item?.id) { mutableLongStateOf(anchorMs) }
    LaunchedEffect(item?.id, anchorMs, playing) {
        smoothMs = anchorMs
        if (!playing) return@LaunchedEffect
        val t0 = SystemClock.elapsedRealtime()
        while (true) {
            smoothMs = anchorMs + (SystemClock.elapsedRealtime() - t0)
            delay(33L)
        }
    }

    val activeIndex = indexAt(lines, NowPlaying.positionMs)
    // 当前行变化才滚，避免每 500ms 心跳都去驱动列表
    LaunchedEffect(item?.id, activeIndex) {
        if (activeIndex in lines.indices) {
            runCatching { listState.animateScrollToItem(activeIndex, -260) }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(item?.gradient?.start ?: 0xFF2A1338L).copy(alpha = 0.5f),
                        C.Bg,
                        C.Bg
                    )
                )
            )
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 26.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconCircle(Icons.Filled.ArrowBack, "返回", size = 34.dp, iconSize = 18.dp, onClick = onBack)
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        item?.title ?: "未播放",
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.75f),
                        maxLines = 1
                    )
                    if (provider.isNotBlank()) {
                        Text(
                            if (wordTimed) "歌词来自 $provider · 逐字" else "歌词来自 $provider · 逐行",
                            fontSize = 9.sp,
                            color = if (wordTimed) C.Gold.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.35f)
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                IconCircle(Icons.Filled.Album, "回到唱片", size = 34.dp, iconSize = 18.dp, onClick = onBack)
            }

            when {
                loading -> CenterHint("正在取歌词…")
                lines.isEmpty() -> CenterHint(
                    if (item == null) "还没有在播放的内容" else "这条渠道没有给歌词（纯音乐或未开放接口）"
                )
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    item { Spacer(Modifier.height(200.dp)) }
                    items(lines.size) { index ->
                        val line = lines[index]
                        val active = index == activeIndex
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clickable { NowPlaying.seekTo(line.timeMs) }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                if (active && line.karaoke) {
                                    // 逐字：已唱的字亮白，正在唱的字金色，还没唱的半透明
                                    Text(
                                        karaokeAnnotated(line, smoothMs),
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        textAlign = TextAlign.Center
                                    )
                                } else {
                                    Text(
                                        line.text,
                                        fontSize = if (active) 17.sp else 15.sp,
                                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (active) Color.White else Color.White.copy(alpha = 0.32f),
                                        textAlign = TextAlign.Center
                                    )
                                }
                                if (line.trans.isNotBlank()) {
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        line.trans,
                                        fontSize = if (active) 12.sp else 10.5.sp,
                                        color = if (active) Color.White.copy(alpha = 0.7f)
                                        else Color.White.copy(alpha = 0.22f),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(200.dp)) }
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 22.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                LyricAction(Icons.Filled.Repeat, "循环") { NowPlaying.toggleLoopMode() }
                Box(
                    Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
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
                Text(
                    lyricTime(NowPlaying.positionMs),
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.5f)
                )
            }
        }
    }
}

/**
 * 把一句逐字歌词拼成 AnnotatedString：
 * 已经唱过的字提亮，正在唱的这一个字用金色，剩下的保持半透明。
 * 字级时间完全来自渠道，界面不做「按字数平均分」的假动画。
 */
private fun karaokeAnnotated(line: LyricLine, positionMs: Long): AnnotatedString {
    val builder = AnnotatedString.Builder()
    var cursor = 0
    line.words.forEach { word ->
        if (cursor > 0) {
            // 渠道给的字之间常省略空格，按原句补回来，避免显示成连在一起
            val found = line.text.indexOf(word.text, cursor)
            val gapEnd = if (found >= 0) found else cursor
            if (gapEnd > cursor) {
                builder.withStyle(SpanStyle(color = Color.White.copy(alpha = 0.45f))) {
                    append(line.text.substring(cursor, gapEnd))
                }
                cursor = gapEnd
            }
        }
        val end = word.timeMs + word.durationMs
        val color = when {
            positionMs >= end -> Color.White
            positionMs >= word.timeMs -> C.Gold
            else -> Color.White.copy(alpha = 0.42f)
        }
        builder.withStyle(SpanStyle(color = color)) { append(word.text) }
        cursor = (cursor + word.text.length).coerceAtMost(line.text.length)
    }
    if (cursor < line.text.length) {
        builder.withStyle(SpanStyle(color = Color.White.copy(alpha = 0.42f))) {
            append(line.text.substring(cursor))
        }
    }
    return builder.toAnnotatedString()
}

/** 当前播放到第几句：找最后一个时间点 <= 当前进度的行。 */private fun indexAt(lines: List<LyricLine>, positionMs: Long): Int {
    if (lines.isEmpty()) return -1
    var result = 0
    for (i in lines.indices) {
        if (lines[i].timeMs <= positionMs) result = i else break
    }
    return result
}

private fun lyricTime(ms: Long): String {
    val total = (ms / 1000).toInt()
    return "%d:%02d".format(total / 60, total % 60)
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.CenterHint(text: String) {
    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 12.5.sp, color = Color.White.copy(alpha = 0.45f), textAlign = TextAlign.Center)
    }
}

@Composable
private fun LyricAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(onClick = onClick)) {
        Icon(icon, label, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(18.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, fontSize = 9.sp, color = Color.White.copy(alpha = 0.5f))
    }
}
