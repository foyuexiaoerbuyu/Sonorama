package com.sonorama.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sonorama.app.core.model.AppError
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.core.model.MediaKind
import com.sonorama.app.core.model.SourceResult
import com.sonorama.app.data.source.SourceRegistry
import com.sonorama.app.data.local.Settings
import com.sonorama.app.data.local.toMediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * 离线缓存。
 *
 * 全客户端直连，所以「下载」就是把渠道换出来的播放地址真拉成本地文件，
 * 播的时候优先用这个文件（[localUri]），删的时候连文件一起删。
 *
 * 只支持直链媒体（mp3 / m4a / mp4）。B 站音画分离、PPNix 是 HLS 分片，
 * 这两种不硬凑——直接如实告诉用户「这类流暂不支持离线」，绝不留个假的下完标记。
 */
object DownloadStore {

    private const val PREF = "sonorama_downloads"
    private const val KEY = "records"

    private const val UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"

    @Serializable
    data class Record(
        val key: String,
        val itemId: String,
        val episode: Int = 1,
        val title: String,
        val subtitle: String = "",
        val kind: String,
        val sourceId: String,
        val coverUrl: String? = null,
        val fileName: String,
        val bytes: Long = 0L,
        val quality: String = "",
        val durationMs: Long = 0L,
        val createdAt: Long = 0L
    )

    /** 进行中的下载：key → 已完成字节 / 总字节（总字节为 0 表示服务器没给 Content-Length）。 */
    data class Progress(val done: Long, val total: Long)

    var records by mutableStateOf<List<Record>>(emptyList())
        private set

    var progressMap by mutableStateOf<Map<String, Progress>>(emptyMap())
        private set

    var errorText by mutableStateOf<String?>(null)
        private set

    private var prefs: SharedPreferences? = null
    private var dir: File? = null
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun init(context: Context) {
        if (prefs != null) return
        prefs = context.applicationContext.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        dir = File(context.applicationContext.filesDir, "downloads").apply { mkdirs() }
        records = runCatching {
            prefs?.getString(KEY, null)?.let { json.decodeFromString<List<Record>>(it) }
        }.getOrNull().orEmpty()
        // 文件被系统清掉了就别再显示「已缓存」
        records = records.filter { File(dir, it.fileName).exists() }
    }

    private fun persist() {
        runCatching { prefs?.edit()?.putString(KEY, json.encodeToString(records))?.apply() }
    }

    fun keyOf(item: MediaItem, episode: Int): String =
        if (item.kind == MediaKind.SERIES && item.episodeCount > 0) "${item.id}#ep$episode" else item.id

    fun isDownloaded(item: MediaItem, episode: Int): Boolean =
        records.any { it.key == keyOf(item, episode) }

    fun recordOf(item: MediaItem, episode: Int): Record? =
        records.firstOrNull { it.key == keyOf(item, episode) }

    /** 本地文件地址；没有就 null。播放前先问这个方法。 */
    fun localUri(item: MediaItem, episode: Int): String? {
        val rec = recordOf(item, episode) ?: return null
        val file = File(dir, rec.fileName)
        return if (file.exists()) "file://${file.absolutePath}" else null
    }

    fun isDownloading(item: MediaItem, episode: Int): Boolean =
        progressMap.containsKey(keyOf(item, episode))

    fun totalBytes(): Long = records.sumOf { it.bytes }

    fun clearError() {
        errorText = null
    }

    /**
     * 真下载。成功返回 null；失败返回人话原因（同时写进 [errorText]）。
     */
    suspend fun download(item: MediaItem, episode: Int): String? = withContext(Dispatchers.IO) {
        val key = keyOf(item, episode)
        if (records.any { it.key == key }) return@withContext null
        errorText = null

        // 先换流：这一步和在线播放完全一样，拿到什么地址就拉什么
        val qn = if (item.kind == MediaKind.SERIES || item.kind == MediaKind.MOVIE) {
            Settings.filmQn
        } else null
        val resolved = runCatching { SourceRegistry.resolveResult(item, episode, qn) }.getOrNull()
        val data = (resolved as? SourceResult.Success)?.data
        val url = data?.url
        if (url.isNullOrBlank()) {
            val reason = (resolved as? SourceResult.Failure)?.error?.let { it as? AppError }?.display
                ?: "渠道没给出可下载的地址"
            errorText = reason
            return@withContext reason
        }
        if (url.contains(".m3u8")) {
            val reason = "PPNix 这种 HLS 分片流暂不支持离线缓存，只能在线看"
            errorText = reason
            return@withContext reason
        }
        if (item.source.id == "bili-music" && data.mimeType == "audio/mp4") {
            // B 站音乐是 dash 音频轨，直链本身就是完整音轨，能下
        }

        val ext = when {
            data.mimeType?.contains("video") == true -> "mp4"
            data.mimeType?.contains("mpeg") == true -> "mp3"
            url.contains(".mp3") -> "mp3"
            url.contains(".m4a") || url.contains(".mp4") -> "m4a"
            else -> "bin"
        }
        val fileName = "${key.hashCode().toUInt().toString(16)}.$ext"
        val target = File(dir, fileName)
        val temp = File(dir, "$fileName.part")

        progressMap = progressMap + (key to Progress(0, 0))
        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", UA)
                .header("Accept", "*/*")
                .apply { SourceRegistry.refererOf(item.source.id)?.let { header("Referer", it) } }
                .build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("HTTP ${resp.code}")
                }
                val body = resp.body ?: throw IllegalStateException("渠道没有返回内容")
                val total = body.contentLength()
                var done = 0L
                var lastTick = 0L
                body.byteStream().use { input ->
                    FileOutputStream(temp).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            done += read
                            val now = System.currentTimeMillis()
                            if (now - lastTick > 250) {
                                lastTick = now
                                progressMap = progressMap + (key to Progress(done, total))
                            }
                        }
                    }
                }
                if (done <= 0) throw IllegalStateException("下载到的文件是空的")
                if (temp.renameTo(target).not()) {
                    temp.copyTo(target, overwrite = true)
                    temp.delete()
                }
                records = records + Record(
                    key = key,
                    itemId = item.id,
                    episode = episode,
                    title = item.title,
                    subtitle = item.author.ifBlank { item.subtitle },
                    kind = item.kind.name,
                    sourceId = item.source.id,
                    coverUrl = item.coverUrl,
                    fileName = fileName,
                    bytes = done,
                    quality = data.quality,
                    durationMs = item.durationMs,
                    createdAt = System.currentTimeMillis()
                )
                persist()
            }
            progressMap = progressMap - key
            null
        } catch (e: Exception) {
            temp.delete()
            progressMap = progressMap - key
            val reason = "下载失败：${e.message ?: "网络异常"}"
            errorText = reason
            reason
        }
    }

    fun delete(record: Record) {
        File(dir, record.fileName).delete()
        records = records.filterNot { it.key == record.key }
        persist()
    }

    fun clearAll() {
        records.forEach { File(dir, it.fileName).delete() }
        records = emptyList()
        progressMap = emptyMap()
        persist()
    }

    /**
     * 从备份里认回缓存记录：只认本机真有的文件。
     * 备份包里没有音频本身（也不可能随 JSON 走），所以换台机器恢复时这里会是 0 个——
     * 与其列一堆点开播不了的「已缓存」，不如如实不显示。返回真正认回的条数。
     */
    fun importRecords(list: List<Record>): Int {
        val base = dir ?: return 0
        val present = list.filter { File(base, it.fileName).exists() }
        val existing = records.associateBy { it.key }
        val fresh = present.filterNot { existing.containsKey(it.key) }
        if (fresh.isEmpty()) return 0
        records = records + fresh
        persist()
        return fresh.size
    }

    /** 按记录还原成可播条目（离线页点开就是它）。 */
    fun toMediaItem(record: Record): MediaItem {
        val saved = com.sonorama.app.data.local.SavedItem(
            id = record.itemId,
            title = record.title,
            kind = record.kind,
            sourceId = record.sourceId,
            subtitle = record.subtitle,
            coverUrl = record.coverUrl,
            durationMs = record.durationMs
        )
        return saved.toMediaItem()
    }
}
