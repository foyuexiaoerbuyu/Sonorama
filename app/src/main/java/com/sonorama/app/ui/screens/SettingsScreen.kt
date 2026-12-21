package com.sonorama.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.sonorama.app.data.backup.BackupPayload
import com.sonorama.app.data.backup.LibraryBackup
import com.sonorama.app.data.local.AudioQuality
import com.sonorama.app.data.DownloadStore
import com.sonorama.app.data.local.FilmQuality
import com.sonorama.app.data.local.Library
import com.sonorama.app.data.local.Playlist
import com.sonorama.app.data.local.Settings
import com.sonorama.app.data.source.SourceRegistry
import com.sonorama.app.player.NowPlaying
import com.sonorama.app.ui.components.TopBar
import com.sonorama.app.ui.theme.C
import kotlinx.coroutines.launch

/**
 * 设置：这里的每一项都必须真的生效，不放假开关。
 *
 *  - 音乐音质：改的是向渠道要的流（QQ 换 filename、B 站按 id 选音频轨）；
 *  - 影视清晰度：改的是 B 站 playurl 的默认 qn；
 *  - 本地数据：历史 / 续播点清空是真的落盘删除。
 *  - 离线缓存：真实文件，统计与删除都按磁盘实际大小来。
 */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onOpenSources: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf<ConfirmKind?>(null) }

    /** 正在挑秒数的那一项：null 不显示，"intro" 片头，"outro" 片尾。 */
    var skipPick by remember { mutableStateOf<String?>(null) }

    // 备份：导出会把内容真写进用户挑的文件；导入先解析，再让用户选合并还是覆盖
    var backupMsg by remember { mutableStateOf<String?>(null) }
    var pendingImport by remember { mutableStateOf<BackupPayload?>(null) }
    var exportName by remember { mutableStateOf("") }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(BackupPayload.MIME)
    ) { uri ->
        if (uri == null) {
            backupMsg = "已取消导出"
            return@rememberLauncherForActivityResult
        }
        val name = exportName
        scope.launch {
            backupMsg = LibraryBackup.exportTo(context, uri, name).fold(
                onSuccess = {
                    "已导出 ${it.fileName} · ${LibraryBackup.formatBytes(it.bytes)} · ${it.items} 条内容"
                },
                onFailure = { "导出失败：${it.message ?: "未知原因"}" }
            )
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) {
            backupMsg = "已取消"
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            LibraryBackup.readFrom(context, uri).fold(
                onSuccess = { payload ->
                    pendingImport = payload
                    backupMsg = null
                },
                onFailure = { backupMsg = "读取失败：${it.message ?: "未知原因"}" }
            )
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(C.Bg)
            .verticalScroll(rememberScrollState())
    ) {
        TopBar("设置", onBack)

        Column(Modifier.padding(horizontal = 18.dp)) {

            // ---------- 音质 ----------
            SectionTitle("音乐音质", "正在播的这首会立即换流")
            CardBox {
                AudioQuality.entries.forEachIndexed { i, q ->
                    if (i > 0) Divider()
                    ChoiceRow(
                        title = q.label,
                        subtitle = q.note,
                        selected = Settings.audioQuality == q,
                        onClick = {
                            Settings.chooseAudioQuality(q)
                            // 正在播的音乐立刻换流，影视不受影响
                            NowPlaying.reloadMusicStream()
                        }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Hint(
                "网易云免费曲只有一档（outer 接口约 128k），选了高码率也不会变，" +
                    "播放页会显示实际拿到的那一档；QQ 的 320k / 无损是会员资源，拿不到会自动降到 128k；" +
                    "B 站音乐按音频轨选 64k / 132k / 192k。"
            )

            Spacer(Modifier.height(20.dp))

            // ---------- 影视清晰度 ----------
            SectionTitle("影视默认清晰度", "只影响 B 站视频；PPNix 单码率")
            CardBox {
                FilmQuality.entries.forEachIndexed { i, q ->
                    if (i > 0) Divider()
                    ChoiceRow(
                        title = q.label,
                        subtitle = if (q == FilmQuality.Q1080) "未登录 B 站会被降到 720P，播放页显示实际档位" else "",
                        selected = Settings.filmQn == q.qn,
                        onClick = { Settings.chooseFilmQuality(q.qn) }
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            // ---------- 影视播放习惯 ----------
            SectionTitle("影视播放习惯", "新剧都按这里的默认值，单部剧可在播放页「更多」里另设")
            CardBox {
                InfoRow("自动连播", "本集播完 3 秒后接下一集，可取消")
                Divider()
                ActionRow(
                    "跳过片头",
                    if (Settings.skipIntroSec > 0) "默认跳过前 ${Settings.skipIntroSec} 秒" else "默认不跳",
                    C.Text
                ) { skipPick = "intro" }
                Divider()
                ActionRow(
                    "跳过片尾",
                    if (Settings.skipOutroSec > 0) "默认提前 ${Settings.skipOutroSec} 秒收尾" else "默认不跳",
                    C.Text
                ) { skipPick = "outro" }
                Divider()
                InfoRow("单部剧设置", "${Settings.filmTunedCount} 部单独调过")
            }
            Spacer(Modifier.height(10.dp))
            Hint(
                "跳过片头只在「这一集没有续播点」时生效：你已经看到一半的那集不会被推回前面。" +
                    "跳过片尾是按播放器报出的真实时长倒算的，时长还没确认时不会误跳。"
            )

            Spacer(Modifier.height(20.dp))

            // ---------- 本地数据 ----------
            SectionTitle("本地数据", "全部存在本机，不上云")
            CardBox {
                InfoRow("播放历史", "${Library.historyCount} 条")
                Divider()
                InfoRow("续播点", "${Library.resumeCount} 个")
                Divider()
                InfoRow("收藏", "${Library.favoriteCount} 首")
                Divider()
                InfoRow("我的歌单", "${Library.playlistCount(Playlist.KIND_MUSIC)} 个")
                Divider()
                InfoRow("我的片单", "${Library.playlistCount(Playlist.KIND_VIDEO)} 个")
                Divider()
                InfoRow("追剧清单", "${Library.subscriptionCount} 部")
                Divider()
                InfoRow("离线缓存", "${DownloadStore.records.size} 个 · ${formatSize(DownloadStore.totalBytes())}")
            }
            Spacer(Modifier.height(10.dp))
            CardBox {
                ActionRow("清空播放历史", "连首页「继续观看」的进度一起清", C.Gold) {
                    confirm = ConfirmKind.HISTORY
                }
                Divider()
                ActionRow("清空全部续播点", "影视的进度归零，历史列表保留", C.Gold) {
                    confirm = ConfirmKind.RESUME
                }
                Divider()
                ActionRow("删除全部离线缓存", "文件真删，空间马上释放", C.Gold) {
                    confirm = ConfirmKind.DOWNLOADS
                }
            }

            Spacer(Modifier.height(20.dp))

            // ---------- 备份与恢复 ----------
            SectionTitle("备份与恢复", "整库写成一份 JSON，换机拷过去")
            CardBox {
                ActionRow(
                    "导出到文件…",
                    "收藏 / 历史 / 歌单 / 片单 / 追剧 / 续播点，都在这份 JSON 里",
                    C.Text
                ) {
                    backupMsg = null
                    exportName = LibraryBackup.defaultFileName()
                    exportLauncher.launch(exportName)
                }
                Divider()
                ActionRow(
                    "从文件恢复…",
                    "先看内容，再选「合并」或「整体覆盖」",
                    C.Text
                ) {
                    backupMsg = null
                    importLauncher.launch(
                        arrayOf(BackupPayload.MIME, "text/plain", "application/octet-stream")
                    )
                }
                LibraryBackup.lastExport?.let { last ->
                    Divider()
                    InfoRow(
                        "上次导出",
                        "${last.fileName} · ${LibraryBackup.formatBytes(last.bytes)} · " +
                            LibraryBackup.formatTime(last.at)
                    )
                }
            }
            backupMsg?.let {
                Spacer(Modifier.height(10.dp))
                Text(it, fontSize = 10.5.sp, lineHeight = 17.sp, color = C.Blue)
            }
            Spacer(Modifier.height(10.dp))
            Hint(
                "导出的文件落在你自己挑的位置，内容就是纯 JSON，不上传任何服务器。" +
                    "里面没有音频本体：离线缓存的音频仍在本机，恢复时按文件名认回，" +
                    "认不回来的不会假装「已缓存」。"
            )

            Spacer(Modifier.height(20.dp))

            // ---------- 关于 ----------
            SectionTitle("关于", "")
            CardBox {
                ActionRow(
                    "渠道与源管理",
                    "${SourceRegistry.availableCount()}/${SourceRegistry.totalCount()} 可用",
                    C.Text,
                    onClick = onOpenSources
                )
                Divider()
                InfoRow("版本", appVersion(context))
                Divider()
                InfoRow("播放内核", "ExoPlayer (media3 1.3.1)")
            }
            Spacer(Modifier.height(10.dp))
            Hint(
                "声影没有自己的服务端：音视频直连网易云 / QQ音乐 / B站 / PPNix 的公开接口，" +
                    "客户端只做数据适配与播放。在线播放不落盘，只有你手动点「缓存」的内容会存到本机，" +
                    "在「我的 → 离线缓存」里能看占用、能删。"
            )
            Spacer(Modifier.height(26.dp))
        }
    }

    when (confirm) {
        ConfirmKind.HISTORY -> ConfirmDialog(
            message = "清空播放历史？首页「继续观看」的进度也会一起清掉，收藏和歌单不受影响。",
            onDismiss = { confirm = null },
            onConfirm = {
                Library.clearHistory()
                confirm = null
            }
        )
        ConfirmKind.RESUME -> ConfirmDialog(
            message = "清空全部续播点？所有影视都会从第 1 集 0 秒开始。",
            onDismiss = { confirm = null },
            onConfirm = {
                Library.clearAllResume()
                confirm = null
            }
        )
        ConfirmKind.DOWNLOADS -> ConfirmDialog(
            message = "删除全部离线缓存？本机这些文件会被真删掉，需要时得重新下载。",
            onDismiss = { confirm = null },
            onConfirm = {
                DownloadStore.clearAll()
                confirm = null
            }
        )
        null -> Unit
    }

    pendingImport?.let { payload ->
        ImportDialog(
            payload = payload,
            onDismiss = { pendingImport = null },
            onApply = { merge ->
                backupMsg = LibraryBackup.apply(payload, merge).fold(
                    onSuccess = { LibraryBackup.describe(it) },
                    onFailure = { "恢复失败：${it.message ?: "未知原因"}" }
                )
                pendingImport = null
            }
        )
    }

    skipPick?.let { which ->
        val isIntro = which == "intro"
        SecondsDialog(
            title = if (isIntro) "默认跳过片头" else "默认跳过片尾",
            note = if (isIntro) {
                "只对这一集还没有续播点的时候生效；已经在看的集不会被推回前面。"
            } else {
                "按播放器报出的真实时长倒算，时长还没确认时不会误跳。"
            },
            current = if (isIntro) Settings.skipIntroSec else Settings.skipOutroSec,
            onDismiss = { skipPick = null },
            onPick = { sec ->
                val nextIntro = if (isIntro) sec else Settings.skipIntroSec
                val nextOutro = if (isIntro) Settings.skipOutroSec else sec
                Settings.chooseSkipDefaults(nextIntro, nextOutro)
                skipPick = null
            }
        )
    }
}

/**
 * 秒数选择：跳过片头 / 片尾共用。选 0 就是关掉，不写「关闭」这种含糊选项。
 */
@Composable
private fun SecondsDialog(
    title: String,
    note: String,
    current: Int,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(C.Card)
                .border(1.dp, C.Line, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
            Spacer(Modifier.height(6.dp))
            Text(note, fontSize = 10.5.sp, lineHeight = 17.sp, color = C.Muted2)
            Spacer(Modifier.height(14.dp))
            Settings.SKIP_CHOICES.forEach { sec ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onPick(sec) }
                        .padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (sec == 0) "不跳" else "跳过 $sec 秒",
                        fontSize = 12.5.sp,
                        color = if (sec == current) C.Red else C.Text
                    )
                    Spacer(Modifier.weight(1f))
                    if (sec == current) Text("当前", fontSize = 10.sp, color = C.Red)
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

/**
 * 导入前先把这份备份的真实内容摆出来（条数、导出时间、来自哪个版本），
 * 再让用户决定合并还是覆盖——覆盖是不可撤销的，不能一键就干。
 */
@Composable
private fun ImportDialog(
    payload: BackupPayload,
    onDismiss: () -> Unit,
    onApply: (merge: Boolean) -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(C.Card)
                .border(1.dp, C.Line, RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Text("这份备份里有", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
            Spacer(Modifier.height(8.dp))
            Text(payload.summary(), fontSize = 11.5.sp, lineHeight = 18.sp, color = C.Muted)
            Spacer(Modifier.height(6.dp))
            Text(
                "导出于 ${LibraryBackup.formatTime(payload.exportedAt)} · 版本 ${payload.versionName.ifBlank { "未知" }}",
                fontSize = 10.sp,
                color = C.Muted2
            )
            Spacer(Modifier.height(14.dp))
            Text(
                "合并：保留本机现有的，只补缺少的（推荐换机找回）。\n覆盖：本机这些数据会被这份备份整个替换，删掉就找不回来。",
                fontSize = 10.5.sp,
                lineHeight = 17.sp,
                color = C.Muted2
            )
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Text(
                    "取消",
                    fontSize = 12.5.sp,
                    color = C.Muted,
                    modifier = Modifier.clickable { onDismiss() }.padding(horizontal = 12.dp, vertical = 6.dp)
                )
                Spacer(Modifier.width(4.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(C.Blue.copy(alpha = 0.18f))
                        .clickable { onApply(true) }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) { Text("合并", fontSize = 12.5.sp, color = C.Blue) }
                Spacer(Modifier.width(6.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(C.Red)
                        .clickable { onApply(false) }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) { Text("覆盖", fontSize = 12.5.sp, color = Color.White) }
            }
        }
    }
}

private enum class ConfirmKind { HISTORY, RESUME, DOWNLOADS }

private fun formatSize(bytes: Long): String = when {
    bytes >= 1024L * 1024 * 1024 -> String.format("%.2f GB", bytes / 1024.0 / 1024 / 1024)
    bytes >= 1024L * 1024 -> String.format("%.1f MB", bytes / 1024.0 / 1024)
    bytes >= 1024L -> String.format("%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}

@Composable
private fun SectionTitle(title: String, subtitle: String) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.Bottom) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = C.Text)
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(subtitle, fontSize = 10.sp, color = C.Muted2, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun CardBox(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(C.Card)
            .border(1.dp, C.Line, RoundedCornerShape(14.dp))
    ) { content() }
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().padding(start = 14.dp).height(1.dp).background(C.Line.copy(alpha = 0.6f)))
}

@Composable
private fun ChoiceRow(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 13.sp,
                color = if (selected) C.Text else C.Muted,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(subtitle, fontSize = 10.sp, lineHeight = 15.sp, color = C.Muted2)
            }
        }
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(if (selected) C.Red else Color.Transparent)
                .border(1.dp, if (selected) C.Red else C.Line, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (selected) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(13.dp))
        }
    }
}

@Composable
private fun InfoRow(title: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontSize = 13.sp, color = C.Text, modifier = Modifier.weight(1f))
        Text(value, fontSize = 11.sp, color = C.Muted2)
    }
}

@Composable
private fun ActionRow(title: String, subtitle: String, tint: Color, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 13.sp, color = tint)
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(subtitle, fontSize = 10.sp, color = C.Muted2)
            }
        }
        Icon(Icons.Filled.ChevronRight, null, tint = C.Muted2, modifier = Modifier.size(15.dp))
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, fontSize = 10.5.sp, lineHeight = 17.sp, color = C.Muted2)
}

private fun appVersion(context: android.content.Context): String = runCatching {
    context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0"
}.getOrDefault("1.0")
