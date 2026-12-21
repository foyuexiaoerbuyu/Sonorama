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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.data.DownloadStore
import com.sonorama.app.ui.components.GradientCover
import com.sonorama.app.ui.components.IconCircle
import com.sonorama.app.ui.theme.C

/**
 * 离线缓存页。
 *
 * 这里列出的每一条都是磁盘上真存在一个文件，删除就是真删文件，
 * 空间占用是按文件实际字节加起来算的，不是估的。
 */
@Composable
fun DownloadsScreen(
    onBack: () -> Unit,
    onPlay: (MediaItem, Int) -> Unit
) {
    val records = DownloadStore.records
    val totalBytes = DownloadStore.totalBytes()

    Column(Modifier.fillMaxSize().background(C.Bg)) {
        Row(
            Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconCircle(Icons.Filled.ArrowBack, "返回", size = 30.dp, iconSize = 17.dp, onClick = onBack)
            Spacer(Modifier.width(10.dp))
            Text("离线缓存", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = C.Text)
            Spacer(Modifier.weight(1f))
            Text(
                if (records.isEmpty()) "空" else "${records.size} 个 · ${formatBytes(totalBytes)}",
                fontSize = 10.5.sp,
                color = C.Muted2
            )
        }

        if (records.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "还没有离线内容。播放页点「缓存」、影视更多面板点「缓存本集到本地」，\n下完就能断网播。",
                    fontSize = 12.sp,
                    lineHeight = 20.sp,
                    color = C.Muted2,
                    modifier = Modifier.padding(horizontal = 36.dp)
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
            items(records, key = { it.key }) { rec ->
                val item = DownloadStore.toMediaItem(rec)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(C.Card)
                        .border(1.dp, C.Line, RoundedCornerShape(12.dp))
                        .clickable { onPlay(item, rec.episode) }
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
                            rec.title,
                            fontSize = 13.sp,
                            color = C.Text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            listOfNotNull(
                                rec.subtitle.takeIf { it.isNotBlank() },
                                if (rec.kind == "SERIES") "EP${rec.episode.toString().padStart(2, '0')}" else null,
                                rec.quality.takeIf { it.isNotBlank() },
                                formatBytes(rec.bytes)
                            ).joinToString(" · "),
                            fontSize = 10.sp,
                            color = C.Muted2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        "删除",
                        fontSize = 11.5.sp,
                        color = C.Red,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { DownloadStore.delete(rec) }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> String.format("%.2f GB", bytes / 1024.0 / 1024 / 1024)
    bytes >= 1024L * 1024 -> String.format("%.1f MB", bytes / 1024.0 / 1024)
    bytes >= 1024L -> String.format("%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
