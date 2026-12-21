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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonorama.app.player.LoopMode
import com.sonorama.app.player.NowPlaying
import com.sonorama.app.ui.components.GradientCover
import com.sonorama.app.ui.components.IconCircle
import com.sonorama.app.ui.components.dragToReorder
import com.sonorama.app.ui.components.rememberDragReorderState
import com.sonorama.app.ui.theme.C

/**
 * 播放队列页。
 *
 * 队列就是 NowPlaying.queue（搜索、歌单、首页点进来时的整批内容），
 * 这里能看到全部、跳到任意一首、单首移除或整体清空。影视不走这里，按集推进。
 */
@Composable
fun QueueScreen(onBack: () -> Unit) {
    val queue = NowPlaying.queue
    val listState = rememberLazyListState()
    var confirmClear by remember { mutableStateOf(false) }
    val dragState = rememberDragReorderState()
    // 队列里可能有同名同 id 的两首，key 要唯一且重排后不变
    val rowKeys = remember(queue) {
        val seen = HashMap<String, Int>()
        queue.map { item ->
            val n = seen[item.id] ?: 0
            seen[item.id] = n + 1
            "${item.id}#$n"
        }
    }

    LaunchedEffect(NowPlaying.index, dragState.isDragging) {
        // 拖动排序时不自动跳，否则手一动列表就被拉回正在播放那首
        if (dragState.isDragging) return@LaunchedEffect
        if (NowPlaying.index in queue.indices) {
            runCatching { listState.animateScrollToItem(NowPlaying.index) }
        }
    }

    Column(Modifier.fillMaxSize().background(C.Bg)) {
        Row(
            Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconCircle(Icons.Filled.ArrowBack, "返回", size = 30.dp, iconSize = 17.dp, onClick = onBack)
            Spacer(Modifier.width(10.dp))
            Text("播放队列", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Text)
            Spacer(Modifier.weight(1f))
            Text("${queue.size} 首", fontSize = 10.5.sp, color = C.Muted2)
            if (queue.isNotEmpty()) {
                Spacer(Modifier.width(12.dp))
                Text(
                    "清空",
                    fontSize = 11.5.sp,
                    color = C.Muted,
                    modifier = Modifier.clickable { confirmClear = true }
                )
            }
        }

        // 循环方式 + 当前曲目信息
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val loopLabel = when (NowPlaying.loopMode) {
                LoopMode.ONE -> "单曲循环"
                LoopMode.SHUFFLE -> "随机播放"
                LoopMode.LIST -> "列表循环"
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .clickable { NowPlaying.toggleLoopMode() }
                    .padding(horizontal = 10.dp, vertical = 7.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        when (NowPlaying.loopMode) {
                            LoopMode.ONE -> Icons.Filled.RepeatOne
                            LoopMode.SHUFFLE -> Icons.Filled.Shuffle
                            LoopMode.LIST -> Icons.Filled.Repeat
                        },
                        null,
                        tint = C.Red,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(loopLabel, fontSize = 11.sp, color = C.Text)
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                NowPlaying.current?.let { "正在播放 · ${it.title}" } ?: "队列为空",
                fontSize = 10.5.sp,
                color = C.Muted2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (queue.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("队列是空的，去首页或歌单挑一首", fontSize = 12.sp, color = C.Muted2)
            }
            return@Column
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            userScrollEnabled = !dragState.isDragging
        ) {
            itemsIndexed(queue, key = { i, _ -> rowKeys.getOrElse(i) { "$i" } }) { index, item ->
                val active = index == NowPlaying.index
                Row(
                    Modifier
                        .fillMaxWidth()
                        .dragToReorder(
                            key = rowKeys.getOrElse(index) { "$index" },
                            index = index,
                            state = dragState,
                            listState = listState
                        ) { from, to -> NowPlaying.moveQueueItem(from, to) }
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) C.Red.copy(alpha = 0.12f) else C.Card)
                        .border(1.dp, if (active) C.Red.copy(alpha = 0.4f) else C.Line, RoundedCornerShape(10.dp))
                        .clickable {
                            // 刚拖动完的那一下松手不算点击，不然会顺手切歌
                            if (!dragState.shouldIgnoreClick()) NowPlaying.playAt(index)
                        }
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GradientCover(
                        item.gradient,
                        Modifier.size(44.dp),
                        corner = 7.dp,
                        coverUrl = item.coverUrl
                    ) {
                        if (active) {
                            Box(
                                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    if (NowPlaying.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                    null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            item.title,
                            fontSize = 12.5.sp,
                            color = if (active) C.Red else C.Text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(3.dp))
                        Text(
                            listOf(item.author.ifBlank { item.subtitle }, item.source.name)
                                .filter { it.isNotBlank() }.joinToString(" · "),
                            fontSize = 10.sp,
                            color = C.Muted2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconCircle(Icons.Filled.Close, "从队列移除", size = 28.dp, iconSize = 14.dp) {
                        NowPlaying.removeAt(index)
                    }
                }
            }
        }
    }

    if (confirmClear) {
        ConfirmDialog(
            message = "清空播放队列？当前播放会停止，播放进度已经保存。",
            onDismiss = { confirmClear = false },
            onConfirm = {
                confirmClear = false
                NowPlaying.clearQueue()
                onBack()
            }
        )
    }
}
