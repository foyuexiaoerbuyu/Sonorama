package com.sonorama.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonorama.app.core.model.Channel
import com.sonorama.app.core.model.Health
import com.sonorama.app.core.model.MediaKind
import com.sonorama.app.data.source.SourceRegistry
import com.sonorama.app.ui.components.TopBar
import com.sonorama.app.ui.theme.C

/**
 * 渠道与源管理：客户端直连，所以开关、健康度都在这里配。
 */
@Composable
fun SourcesScreen(onBack: () -> Unit) {
    val channels: List<Channel> = SourceRegistry.channels()
    val available = SourceRegistry.availableCount()
    val total = SourceRegistry.totalCount()

    Column(
        Modifier
            .fillMaxSize()
            .background(C.Bg)
            .verticalScroll(rememberScrollState())
    ) {
        TopBar("渠道与源管理", onBack)

        Column(Modifier.padding(horizontal = 18.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("已连接 $available / $total 个渠道", fontSize = 10.5.sp, color = C.Muted2)
                Spacer(Modifier.weight(1f))
                Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    channels.forEach { channel ->
                        Box(
                            Modifier
                                .width(14.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(
                                    when {
                                        !channel.enabled -> Color.White.copy(alpha = 0.14f)
                                        channel.health == Health.OK -> C.Green
                                        channel.health == Health.THROTTLED -> C.Gold
                                        else -> C.Red
                                    }
                                )
                        )
                    }
                }
            }

            GroupCard {
                channels.forEach { channel ->
                    ChannelRow(channel) { enabled ->
                        SourceRegistry.setEnabled(channel.id, enabled)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.03f))
                    .border(1.dp, C.Line, RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Text(
                    "渠道请求由客户端直接发起，密钥存放在系统安全存储；任一渠道异常只会影响它自己返回的数据，" +
                        "其它渠道照常可用。这也是没有后端时唯一的容错手段。",
                    fontSize = 10.5.sp,
                    lineHeight = 18.sp,
                    color = C.Muted2
                )
            }

            Spacer(Modifier.height(18.dp))
            Text("聚合策略", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
            Spacer(Modifier.height(10.dp))

            GroupCard {
                StrategyRow("结果排序", "按类型 + 相关度合并")
                StrategyRow("单渠道超时", "800ms 后丢弃该渠道")
                StrategyRow("去重规则", "同名 + 同时长视为同一条")
                StrategyRow("失败处理", "错误码归一化后提示")
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ChannelRow(channel: Channel, onToggle: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 13.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color(channel.accent).copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                channel.name.take(1),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color(channel.accent)
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(channel.name, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(
                            when (channel.health) {
                                Health.OK -> C.Green
                                Health.THROTTLED -> C.Gold
                                else -> C.Red
                            }
                        )
                )
                Spacer(Modifier.width(6.dp))
                Text(channel.statusText, fontSize = 10.sp, color = C.Muted2)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                channel.kinds.joinToString(" / ") { kindLabel(it) },
                fontSize = 10.sp,
                color = Color(0xFF4E4E5A)
            )
        }
        Switch(
            checked = channel.enabled,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = C.Red,
                checkedBorderColor = Color.Transparent,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = Color(0xFF2B2B34),
                uncheckedBorderColor = Color.Transparent
            )
        )
    }
}

@Composable
private fun StrategyRow(title: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontSize = 13.sp, color = C.Text, modifier = Modifier.weight(1f))
        Text(value, fontSize = 11.sp, color = C.Muted2)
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

private fun kindLabel(kind: MediaKind): String = when (kind) {
    MediaKind.MUSIC -> "音乐"
    MediaKind.SHORT_VIDEO -> "短视频"
    MediaKind.MOVIE -> "电影"
    MediaKind.SERIES -> "剧集"
}