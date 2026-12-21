package com.sonorama.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonorama.app.core.model.Gradient
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.core.model.SourceInfo
import com.sonorama.app.player.NowPlaying
import com.sonorama.app.ui.nav.Tab
import com.sonorama.app.ui.theme.C

/** 封面。有真实封面图就画图，没有（或还没下载完）就退回渠道主题色渐变。 */
@Composable
fun GradientCover(
    gradient: Gradient,
    modifier: Modifier = Modifier,
    corner: Dp = 12.dp,
    ring: Boolean = false,
    coverUrl: String? = null,
    content: @Composable BoxScope.() -> Unit = {}
) {
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(Brush.linearGradient(listOf(Color(gradient.start), Color(gradient.end))))
    ) {
        if (coverUrl != null) {
            RemoteImage(coverUrl, Modifier.fillMaxSize(), corner = corner)
        }
        if (ring) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .fillMaxSize(0.58f)
                    .border(1.dp, Color.White.copy(alpha = 0.26f), CircleShape)
            )
            Box(
                Modifier
                    .align(Alignment.Center)
                    .fillMaxSize(0.2f)
                    .background(Color.Black.copy(alpha = 0.45f), CircleShape)
            )
        }
        content()
    }
}

/** 渠道来源标记，任何一条内容都要带上。 */
@Composable
fun SourceBadge(source: SourceInfo, modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(5.dp))
            .background(Color.White.copy(alpha = 0.08f))
            .border(1.dp, Color.White.copy(alpha = 0.07f), RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(4.dp).background(Color(source.accent), CircleShape))
        Spacer(Modifier.width(4.dp))
        Text(
            text = source.name,
            fontSize = 9.sp,
            color = Color(0xFFB7B7C4),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    onTrailingClick: (() -> Unit)? = null
) {
    Row(
        modifier.fillMaxWidth().padding(top = 18.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
        if (trailing != null) {
            Text(
                trailing,
                fontSize = 11.sp,
                color = C.Muted2,
                modifier = Modifier.clickable(enabled = onTrailingClick != null) { onTrailingClick?.invoke() }
            )
        }
    }
}

/** 细进度条，支持播放进度和剧集进度两种用法。 */
@Composable
fun ThinBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    color: Color = C.Red,
    height: Dp = 3.dp
) {
    Box(
        modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height))
            .background(Color.White.copy(alpha = 0.14f))
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .background(color, RoundedCornerShape(height))
        )
    }
}

@Composable
fun IconCircle(
    icon: ImageVector,
    contentDescription: String? = null,
    size: Dp = 34.dp,
    iconSize: Dp = 18.dp,
    background: Color = Color.White.copy(alpha = 0.08f),
    tint: Color = Color(0xFFE7E7EF),
    onClick: () -> Unit = {}
) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(background)
            .border(1.dp, Color.White.copy(alpha = 0.1f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription, tint = tint, modifier = Modifier.size(iconSize))
    }
}

@Composable
fun Pill(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            fontSize = 12.5.sp,
            color = if (selected) Color(0xFF111111) else C.Muted,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

/** 迷你播放条，首页和「我的」常驻。 */
@Composable
fun MiniPlayer(onOpen: () -> Unit) {
    val item: MediaItem? = NowPlaying.current
    if (item == null) return
    Row(
        Modifier
            .padding(horizontal = 14.dp)
            .padding(bottom = 8.dp)
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(Color.White.copy(alpha = 0.075f))
            .border(1.dp, C.Line, RoundedCornerShape(15.dp))
            .clickable(onClick = onOpen)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GradientCover(item.gradient, Modifier.size(34.dp), corner = 8.dp, coverUrl = item.coverUrl)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.title,
                fontSize = 12.5.sp,
                color = C.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "${item.author.ifBlank { item.source.name }} · ${item.source.name}",
                fontSize = 10.sp,
                color = C.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            Modifier.size(30.dp).clip(CircleShape).clickable { NowPlaying.togglePlay() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (NowPlaying.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = "播放",
                tint = C.Text,
                modifier = Modifier.size(20.dp)
            )
        }
        Box(
            Modifier.size(30.dp).clip(CircleShape).clickable(onClick = onOpen),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Filled.PlaylistPlay,
                contentDescription = "播放列表",
                tint = C.Text,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun BottomTabs(active: Tab, onSelect: (Tab) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(58.dp)
            .background(C.Bg)
            .border(width = 0.dp, color = Color.Transparent),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Tab.entries.forEach { tab ->
            val selected = tab == active
            Column(
                Modifier.weight(1f).clickable { onSelect(tab) },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = when (tab) {
                        Tab.Home -> Icons.Filled.Home
                        Tab.Video -> Icons.Filled.Movie
                        Tab.Mine -> Icons.Filled.Person
                    },
                    contentDescription = tab.label,
                    tint = if (selected) C.Text else Color(0xFF62626E),
                    modifier = Modifier.size(21.dp)
                )
                Spacer(Modifier.height(3.dp))
                Text(tab.label, fontSize = 10.sp, color = if (selected) C.Text else Color(0xFF62626E))
            }
        }
    }
}

/** 统一的返回栏。 */
@Composable
fun TopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Row(
        modifier.fillMaxWidth().height(52.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconCircle(Icons.Filled.ArrowBack, "返回", size = 30.dp, iconSize = 17.dp, onClick = onBack)
        Spacer(Modifier.width(10.dp))
        Text(
            title,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = C.Text,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        action?.invoke()
    }
}

@Composable
fun EmptyHint(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(vertical = 40.dp), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 12.sp, color = C.Muted2)
    }
}