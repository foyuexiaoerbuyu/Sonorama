package com.sonorama.app.core.model

/**
 * 统一媒体类型。所有第三方渠道的返回都会被适配层映射成这四种类型之一。
 */
enum class MediaKind(val label: String) {
    MUSIC("音乐"),
    SHORT_VIDEO("短视频"),
    MOVIE("电影"),
    SERIES("剧集")
}

/**
 * 封面渐变。核心层不依赖 Compose，只存 ARGB 数值，由 UI 层转成 Brush。
 */
data class Gradient(val start: Long, val end: Long)

/**
 * 渠道来源信息。任何一条内容都必须携带来源，界面上要明确标出来。
 */
data class SourceInfo(
    val id: String,
    val name: String,
    val accent: Long
)

/**
 * 适配层输出的统一媒体模型。
 * 上层 UI 只认这个模型，不关心数据来自哪个第三方、字段原本叫什么。
 */
data class MediaItem(
    val id: String,
    val kind: MediaKind,
    val title: String,
    val subtitle: String = "",
    val author: String = "",
    val description: String = "",
    val source: SourceInfo,
    val gradient: Gradient,
    /** 第三方返回的播放地址；为空表示该渠道只给了元数据，需要另外 resolve。 */
    val playUrl: String? = null,
    val durationMs: Long = 0L,
    val badge: String? = null,
    val score: String? = null,
    val likes: String = "",
    val comments: String = "",
    val episodeCount: Int = 0,
    val updatedEpisodes: Int = 0,
    /** 第三方封面地址；为空时 UI 退回渐变色块，保证任何渠道都能出图。 */
    val coverUrl: String? = null,
    /** 该条需要用会员/付费才能播（列表里标出来，避免点了没声音）。 */
    val locked: Boolean = false,
    /** 用于跨渠道去重：同名 + 同时长视为同一条。 */
    val dedupeKey: String = "$title|$durationMs"
)

/** 渠道健康状态。 */
enum class Health(val label: String) {
    OK("正常"),
    THROTTLED("限流中"),
    AUTH_EXPIRED("授权已过期"),
    DOWN("不可用")
}

/** 一个第三方渠道的运行态。 */
data class Channel(
    val id: String,
    val name: String,
    val kinds: List<MediaKind>,
    val accent: Long,
    val enabled: Boolean = true,
    val health: Health = Health.OK,
    val statusText: String = "",
    val latencyMs: Int = 0
)

/** resolve 之后拿到的可播放信息。 */
data class PlaybackInfo(
    val itemId: String,
    val url: String?,
    val mimeType: String? = null,
    val quality: String = "标准"
) {
    val hasStream: Boolean get() = !url.isNullOrBlank()
}

/** 适配层归一化后的错误，UI 只处理这几种。 */
sealed class AppError(val display: String) {
    data object Timeout : AppError("渠道响应超时")
    data object Throttled : AppError("渠道触发限流，稍后再试")
    data object AuthExpired : AppError("渠道授权已过期，请重新授权")
    data object NotFound : AppError("内容已下架")
    data class Unknown(val message: String) : AppError(message)
}

/** 渠道调用结果：要么拿到数据，要么拿到归一化错误。 */
sealed class SourceResult<out T> {
    data class Success<T>(val data: T, val latencyMs: Int = 0) : SourceResult<T>()
    data class Failure(val error: AppError) : SourceResult<Nothing>()

    fun dataOrNull(): T? = (this as? Success)?.data
}

/** 单个渠道这一次的真实状态：拿到了 / 超时 / 出错。界面点开「已聚合 N/M」时逐条如实显示。 */
enum class ChannelStatus { OK, TIMEOUT, ERROR }

data class ChannelState(
    val name: String,
    val count: Int,
    val status: ChannelStatus,
    val elapsedMs: Int
)

/** 聚合结果：附上每个渠道的耗时与状态，界面可以显示「已聚合 N 个渠道」。 */
data class AggregateResult(
    val items: List<MediaItem>,
    val channelHits: Int,
    val channelTotal: Int,
    val elapsedMs: Long,
    val channels: List<ChannelState> = emptyList()
)