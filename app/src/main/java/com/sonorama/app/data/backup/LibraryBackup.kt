package com.sonorama.app.data.backup

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sonorama.app.data.DownloadStore
import com.sonorama.app.data.local.Library
import com.sonorama.app.data.local.LibraryState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 本机资料库的备份包。
 *
 * 只有 [library] 是不可少的：收藏 / 历史 / 歌单 / 片单 / 追剧 / 续播点 / 更新提醒全在里面。
 * [downloads] 存的是缓存记录（文件名 + 大小），恢复时会先检查文件在不在本机，
 * 不在的直接丢掉——宁可少一条，也不留一个点开就播不了的「已缓存」。
 */
@Serializable
data class BackupPayload(
    val schema: Int = SCHEMA,
    val app: String = APP,
    val exportedAt: Long = 0L,
    val versionName: String = "",
    val library: LibraryState = LibraryState(),
    val downloads: List<DownloadStore.Record> = emptyList()
) {
    companion object {
        /** 备份格式版本。以后加字段就加号，读到比自己新的直接拒绝，别硬猜。 */
        const val SCHEMA = 1
        const val APP = "sonorama"
        const val MIME = "application/json"
    }

    /** 界面上「这份备份里有什么」用的一行摘要。 */
    fun summary(): String = buildString {
        append("历史 ${library.history.size} 条")
        append(" · 收藏 ${library.favorites.size} 首")
        append(" · 歌单 ${library.playlists.count { it.kind == "music" }} 个")
        append(" · 片单 ${library.playlists.count { it.kind == "video" }} 个")
        append(" · 追剧 ${library.subscriptions.size} 部")
        append(" · 续播点 ${library.resume.size} 个")
    }

    /** 内容条目总数，用来在「上次导出」里显示个规模。 */
    fun itemCount(): Int =
        library.history.size + library.favorites.size + library.subscriptions.size +
            library.resume.size + library.playlists.sumOf { it.items.size }
}

/** 「上次导出到哪、多大、什么时候」，落在本机配置里，重启后还能看见。 */
@Serializable
data class LastExport(
    val fileName: String,
    val at: Long = 0L,
    val bytes: Int = 0,
    val items: Int = 0
)

/**
 * 导出 / 导入的入口。
 *
 * 文件读写走系统的文件选择器（SAF），导出的 JSON 落在用户自己挑的位置，
 * 换机时拷走就行；不经过任何服务器。
 *
 * 存储路径由 [ConfigStore] 抽象：今天是「用户选的本机文件」，
 * 将来要接通用配置存储服务，只需要实现一个 ConfigStore 并把整包 JSON 塞进去，
 * 这里的编解码与合并逻辑都不用动。
 */
object LibraryBackup {

    private const val META_PREF = "sonorama_backup"
    private const val KEY_LAST = "last_export"
    private const val KEY_PAYLOAD = "library"

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private var meta: LocalConfigStore? = null
    private var contextRef: Context? = null

    /** 上次导出记录，界面直接读。 */
    var lastExport by mutableStateOf<LastExport?>(null)
        private set

    fun init(context: Context) {
        if (contextRef != null) return
        val app = context.applicationContext
        contextRef = app
        val store = LocalConfigStore(app, META_PREF)
        meta = store
        lastExport = runCatching {
            app.getSharedPreferences(META_PREF, Context.MODE_PRIVATE)
                .getString(KEY_LAST, null)
                ?.let { json.decodeFromString<LastExport>(it) }
        }.getOrNull()
    }

    /** 默认文件名：带时间，导多次也不会互相覆盖。 */
    fun defaultFileName(): String =
        "sonorama-backup-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".json"

    /** 当前库有多少条目，导出前给用户看一眼。 */
    fun currentSummary(): String = BackupPayload(library = Library.snapshot()).summary()

    /**
     * 真写文件。返回写成功的字节数等信息，失败抛出可读原因（由界面显示）。
     */
    suspend fun exportTo(context: Context, uri: Uri, displayName: String): Result<LastExport> =
        withContext(Dispatchers.IO) {
            runCatching {
                init(context)
                val payload = BackupPayload(
                    exportedAt = System.currentTimeMillis(),
                    versionName = appVersion(context),
                    library = Library.snapshot(),
                    downloads = DownloadStore.records
                )
                val text = json.encodeToString(payload)
                // "wt" = 覆盖写：用户选了已有文件时也应该整份替换，而不是接在后面
                context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                    out.write(text.toByteArray(Charsets.UTF_8))
                    out.flush()
                } ?: throw IllegalStateException("系统没给出可写的文件")
                val info = LastExport(
                    fileName = displayName,
                    at = payload.exportedAt,
                    bytes = text.toByteArray(Charsets.UTF_8).size,
                    items = payload.itemCount()
                )
                meta?.put(KEY_LAST, json.encodeToString(info))
                lastExport = info
                info
            }
        }

    /** 读文件 + 解析。只解析不动数据，等用户在弹层里选「合并」还是「覆盖」。 */
    suspend fun readFrom(context: Context, uri: Uri): Result<BackupPayload> =
        withContext(Dispatchers.IO) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)
                    ?.use { it.readBytes().toString(Charsets.UTF_8) }
                    ?: throw IllegalStateException("读不到这个文件")
                decode(text)
            }
        }

    /** 纯解析 + 校验，文件读写之外的部分（将来从配置存储服务拿到的也是同一段 JSON）。 */
    fun decode(text: String): BackupPayload {
        // 有些编辑器 / Windows 记事本会给 UTF-8 加 BOM，直接喂给 JSON 解析器会报错，
        // 用户根本没改内容却「读不进来」——先掐掉再解析。
        val clean = text.removePrefix("\uFEFF").trim()
        if (clean.isEmpty()) throw IllegalStateException("这个文件是空的")

        // 字段都有默认值，所以随便一个 JSON 对象也能反序列化成功。
        // 必须先在原始 JSON 里确认标记字段真的存在，否则等于谁来都认。
        val root = runCatching { Json.parseToJsonElement(clean) as? JsonObject }.getOrNull()
            ?: throw IllegalStateException("这不是声影的备份文件（不是 JSON 对象）")
        val appTag = (root["app"] as? JsonPrimitive)?.contentOrNull
        if (appTag != BackupPayload.APP) {
            throw IllegalStateException("这不是声影的备份文件（缺少 sonorama 标记）")
        }
        val schemaTag = (root["schema"] as? JsonPrimitive)?.intOrNull
            ?: throw IllegalStateException("这不是声影的备份文件（缺少格式版本号）")
        if (schemaTag > BackupPayload.SCHEMA) {
            throw IllegalStateException("这份备份来自更新的版本（格式 $schemaTag），当前版本读不了")
        }
        if (root["library"] == null) {
            throw IllegalStateException("这份备份里没有资料库数据")
        }

        val payload = runCatching { json.decodeFromString<BackupPayload>(clean) }.getOrElse {
            throw IllegalStateException("这个文件读不出来（内容格式不对）")
        }
        if (payload.app != BackupPayload.APP) {
            throw IllegalStateException("这不是声影的备份文件")
        }
        if (payload.schema > BackupPayload.SCHEMA) {
            throw IllegalStateException("这份备份来自更新的版本（格式 ${payload.schema}），当前版本读不了")
        }
        return payload
    }

    /**
     * 把整包 JSON 存进任意 [ConfigStore]。
     *
     * 这是留给「以后接后台」的口子：那时候写一个 RemoteConfigStore(baseUrl, token)，
     * 调 [push] / [pull] 就能把自己的库同步过去，编码格式、校验、合并逻辑都不用改。
     * 今天只有本机实现，所以界面上没有对应按钮——不放假入口。
     */
    suspend fun push(store: ConfigStore, key: String = KEY_PAYLOAD): Result<LastExport> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = BackupPayload(
                    exportedAt = System.currentTimeMillis(),
                    library = Library.snapshot(),
                    downloads = DownloadStore.records
                )
                val text = json.encodeToString(payload)
                if (!store.put(key, text)) throw IllegalStateException("写入失败：${store.label}")
                LastExport("${store.label}:$key", payload.exportedAt, text.length, payload.itemCount())
            }
        }

    /** 从任意 [ConfigStore] 取回并校验（规则与读文件完全一致）。 */
    suspend fun pull(store: ConfigStore, key: String = KEY_PAYLOAD): Result<BackupPayload?> =
        withContext(Dispatchers.IO) {
            runCatching {
                store.get(key)?.let { decode(it) }
            }
        }

    /**
     * 应用备份。返回恢复后的真实条目数，界面照实报，不写「已恢复全部」这种含糊话。
     */
    fun apply(payload: BackupPayload, merge: Boolean): Result<ApplyResult> = runCatching {
        val summary = Library.applyImport(payload.library, merge)
        val downloaded = DownloadStore.importRecords(payload.downloads)
        ApplyResult(summary = summary, downloadsRestored = downloaded)
    }

    data class ApplyResult(
        val summary: Library.ImportSummary,
        val downloadsRestored: Int
    )

    fun describe(result: ApplyResult): String = buildString {
        append(if (result.summary.merged) "已合并" else "已覆盖")
        append("：历史 ${result.summary.history} 条 · 收藏 ${result.summary.favorites} 首")
        append(" · 歌单/片单 ${result.summary.playlists} 个 · 追剧 ${result.summary.subscriptions} 部")
        append(" · 续播点 ${result.summary.resume} 个")
        if (result.downloadsRestored > 0) append("；认回离线缓存 ${result.downloadsRestored} 个")
    }

    fun formatTime(millis: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(millis))

    fun formatBytes(bytes: Int): String = when {
        bytes >= 1024 * 1024 -> String.format("%.2f MB", bytes / 1024.0 / 1024)
        bytes >= 1024 -> String.format("%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }

    private fun appVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"
    }.getOrDefault("0")
}
