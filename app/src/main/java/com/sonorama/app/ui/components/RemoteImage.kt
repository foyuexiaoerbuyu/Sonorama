package com.sonorama.app.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sonorama.app.data.source.real.Remote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 极简封面加载器。
 *
 * 故意不引 Coil/Glide：整个 App 只用到「按 URL 拉一张方形封面」这一种能力，
 * OkHttp + 内存 LRU 就够，少一个依赖也少一层版本冲突。
 * 封面是纯装饰，失败就静默退回渐变，不阻塞任何交互。
 */
object CoverCache {

    private val cache = object : LruCache<String, ImageBitmap>(60) {}

    fun peek(url: String): ImageBitmap? = cache.get(url)

    suspend fun load(url: String): ImageBitmap? {
        cache.get(url)?.let { return it }
        val bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val referer = when {
                    url.contains("hdslb.com") || url.contains("bilibili") -> "https://www.bilibili.com/"
                    url.contains("meituan.net") || url.contains("ppnix") -> "https://www.ppnix.com/cn/"
                    url.contains("qq.com") || url.contains("qqmusic") -> "https://y.qq.com/"
                    else -> "https://music.163.com/"
                }
                val bytes = Remote.client.newCall(
                    okhttp3.Request.Builder()
                        .url(url)
                        .header("User-Agent", Remote.UA)
                        .header("Referer", referer)
                        .build()
                ).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.bytes() else null
                } ?: return@runCatching null
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
        bitmap?.let { cache.put(url, it) }
        return bitmap
    }
}

/** 单张远程封面；下载失败就是一块深色底，绝不闪白。 */
@Composable
fun RemoteImage(url: String, modifier: Modifier = Modifier, corner: Dp = 12.dp) {
    var bitmap by remember(url) { mutableStateOf(CoverCache.peek(url)) }
    LaunchedEffect(url) {
        if (bitmap == null) bitmap = CoverCache.load(url)
    }
    Box(modifier.clip(RoundedCornerShape(corner)).background(Color(0xFF16161C))) {
        bitmap?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}
