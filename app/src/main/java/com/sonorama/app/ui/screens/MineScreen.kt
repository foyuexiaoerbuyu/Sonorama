package com.sonorama.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.CheckCircle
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonorama.app.data.local.Library
import com.sonorama.app.data.local.Playlist
import com.sonorama.app.data.local.Settings
import com.sonorama.app.data.DownloadStore
import com.sonorama.app.data.source.SourceRegistry
import com.sonorama.app.ui.components.IconCircle
import com.sonorama.app.ui.theme.C

/**
 * 我的：全部是本地数据，明确告诉用户「不上云」。
 */
@Composable
fun MineScreen(
    onOpenSources: () -> Unit,
    onOpenLibrary: (LibraryKind) -> Unit = {},
    onOpenPlaylists: (String) -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenDownloads: () -> Unit = {}
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    .size(58.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(Color(0xFFFF6B84), Color(0xFF8B2BFF)))),
                contentAlignment = Alignment.Center
            ) { Text("泽", fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = Color.White) }

            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text("阿泽", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Text)
                Spacer(Modifier.height(5.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.CheckCircle, null, tint = C.Green, modifier = Modifier.size(12.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("本地账号 · 数据不上云", fontSize = 10.5.sp, color = C.Muted)
                }
            }
            IconCircle(Icons.Filled.Settings, "设置", size = 34.dp, iconSize = 18.dp, onClick = onOpenSettings)
        }

        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(C.Card)
                .border(1.dp, C.Line, RoundedCornerShape(14.dp))
                .padding(vertical = 14.dp)
        ) {
            StatCell(Library.favoriteCount.toString(), "收藏", Modifier.weight(1f))
            StatCell(Library.historyCount.toString(), "历史", Modifier.weight(1f))
            StatCell(Library.subscriptionCount.toString(), "追剧", Modifier.weight(1f))
        }

        Spacer(Modifier.height(16.dp))

        GroupCard {
            MenuRow(
                Icons.Filled.List,
                "我的歌单",
                "${Library.playlistCount(Playlist.KIND_MUSIC)} 个",
                Color(0xFF7FE3C6),
                Color(0x263ED598)
            ) { onOpenPlaylists(Playlist.KIND_MUSIC) }
            MenuRow(
                Icons.Filled.Movie,
                "我的片单",
                "${Library.playlistCount(Playlist.KIND_VIDEO)} 个",
                Color(0xFFFFC46B),
                Color(0x26E7B15B)
            ) { onOpenPlaylists(Playlist.KIND_VIDEO) }
            MenuRow(Icons.Filled.Favorite, "我的收藏", "${Library.favoriteCount} 首", Color(0xFFFF8B9E), Color(0x26FF3D5E)) {
                onOpenLibrary(LibraryKind.FAVORITES)
            }
            MenuRow(Icons.Filled.History, "播放历史", "${Library.historyCount} 条", Color(0xFFA8BEFF), Color(0x264E7BFF)) {
                onOpenLibrary(LibraryKind.HISTORY)
            }
            MenuRow(Icons.Filled.Subscriptions, "追剧清单", "${Library.subscriptionCount} 部", Color(0xFFB98BFF), Color(0x268B2BFF)) {
                onOpenLibrary(LibraryKind.SUBSCRIPTIONS)
            }
            MenuRow(
                Icons.Filled.Download,
                "离线缓存",
                if (DownloadStore.records.isEmpty()) "空" else "${DownloadStore.records.size} 个",
                Color(0xFF8FE0B0),
                Color(0x263ED598),
                onClick = onOpenDownloads
            )
        }

        Spacer(Modifier.height(14.dp))

        GroupCard {
            MenuRow(
                Icons.Filled.CloudOff,
                "渠道与源管理",
                "${SourceRegistry.availableCount()}/${SourceRegistry.totalCount()} 可用",
                C.Green,
                Color(0x263ED598),
                onClick = onOpenSources
            )
            MenuRow(
                Icons.Filled.Settings,
                "音质与清晰度",
                "${Settings.audioQuality.label} · ${Settings.filmQualityLabel}",
                C.Text,
                Color(0x12FFFFFF),
                onClick = onOpenSettings
            )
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
            Text(
                "音乐、短视频、影视内容均来自第三方开放接口，在线播放不落盘；" +
                    "只有你手动点「缓存」的内容才会存到本机（离线缓存页可删）。" +
                    "收藏、历史与播放进度仅保存在本机。",
                fontSize = 10.5.sp,
                lineHeight = 18.sp,
                color = C.Muted2
            )
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun StatCell(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = C.Text)
        Spacer(Modifier.height(3.dp))
        Text(label, fontSize = 10.sp, color = C.Muted2)
    }
}

@Composable
private fun GroupCard(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(C.Card)
            .border(1.dp, C.Line, RoundedCornerShape(14.dp))
    ) { content() }
}

@Composable
private fun MenuRow(
    icon: ImageVector,
    title: String,
    trailing: String,
    tint: Color,
    tintBg: Color,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(tintBg),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, tint = tint, modifier = Modifier.size(15.dp)) }
        Spacer(Modifier.width(12.dp))
        Text(title, fontSize = 13.sp, color = C.Text, modifier = Modifier.weight(1f))
        Text(trailing, fontSize = 11.sp, color = C.Muted2)
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Filled.ChevronRight, null, tint = C.Muted2, modifier = Modifier.size(15.dp))
    }
}