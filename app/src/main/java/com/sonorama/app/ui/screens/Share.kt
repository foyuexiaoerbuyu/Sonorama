package com.sonorama.app.ui.screens

import android.content.Context
import android.content.Intent
import com.sonorama.app.core.model.MediaItem

/**
 * 这条内容在原始站点的页面地址。
 *
 * 只返回「渠道真的给得出来」的地址：B 站视频页、网易云/QQ 的单曲页。
 * PPNix 没有稳定的单集链接，就返回 null，宁可不带链接也不编一个。
 */
fun MediaItem.webUrl(): String? {
    val raw = id.substringAfter(':', id)
    return when (source.id) {
        "bili-video", "bili-music" ->
            raw.takeIf { it.startsWith("BV") }?.let { "https://www.bilibili.com/video/$it" }
        "netease" -> raw.takeIf { it.isNotBlank() }?.let { "https://music.163.com/song?id=$it" }
        "qqmusic" -> raw.takeIf { it.isNotBlank() }?.let { "https://y.qq.com/n/ryqq/songDetail/$it" }
        else -> null
    }
}

/**
 * 交给系统分享面板，不经过任何服务端。
 * 有真实页面地址就附上，没有就只发标题和来源。
 */
fun shareItem(context: Context, item: MediaItem, extra: String = "") {
    val body = buildString {
        append(item.title)
        if (item.author.isNotBlank() && item.author != item.source.name) {
            append(" - ").append(item.author)
        }
        append(extra)
        append("\n").append(item.source.name)
        val url = item.webUrl()
        if (url != null) append("\n").append(url)
    }
    runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, body)
        }
        context.startActivity(Intent.createChooser(intent, "分享"))
    }
}
