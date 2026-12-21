package com.sonorama.app.data.source

import com.sonorama.app.core.model.AppError
import com.sonorama.app.core.model.Lyric
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.core.model.MediaKind
import com.sonorama.app.core.model.PlaybackInfo
import com.sonorama.app.core.model.SourceInfo
import com.sonorama.app.core.model.SourceResult

/**
 * 第三方渠道适配器。
 *
 * 整个 App 没有后端，所有数据都靠客户端直连第三方开放接口；
 * 每个渠道实现一个 Adapter，把该渠道的私有字段翻译成统一的 MediaItem。
 * 业务层与 UI 层永远只依赖这个接口，新增渠道 = 新增一个实现类 + 注册。
 */
interface MediaSourceAdapter {

    /** 渠道标识信息，用于界面上的来源标记。 */
    val info: SourceInfo

    /** 这个渠道能提供哪几类内容。 */
    val kinds: Set<MediaKind>

    /** 关键词搜索。 */
    suspend fun search(query: String): SourceResult<List<MediaItem>>

    /** 首页/分类内容流。 */
    suspend fun feed(kind: MediaKind, page: Int = 0): SourceResult<List<MediaItem>>

    /**
     * 把一条内容换成真正可播放的地址。
     * 很多平台的列表接口只给元数据，播放地址要单独换一次，这一步同样在客户端完成。
     */
    suspend fun resolve(item: MediaItem): SourceResult<PlaybackInfo>

    /**
     * 带集数的取流（只有剧集渠道需要重写）：影视源的第 N 集是独立的播放列表，
     * 默认实现直接复用单条 resolve。
     */
    suspend fun resolve(item: MediaItem, episode: Int): SourceResult<PlaybackInfo> = resolve(item)

    /**
     * 带清晰度的取流：只有支持多档位的渠道（当前是 B 站，qn 80/64/32）需要重写，
     * 其余渠道忽略 [qualityQn] 返回它唯一的流。
     */
    suspend fun resolve(item: MediaItem, episode: Int, qualityQn: Int?): SourceResult<PlaybackInfo> =
        resolve(item, episode)

    /**
     * 补全条目元数据（集数 / 标题 / 封面）。
     * 只有需要单独读详情页的渠道才有意义（当前是 PPNix 剧集）；
     * 默认返回 null 表示「这条渠道的列表数据已经够了」。
     */
    suspend fun enrich(item: MediaItem): MediaItem? = null

    /**
     * 歌词。只有音乐渠道有意义，拿不到就返回 null，界面如实提示而不是编歌词。
     */
    suspend fun lyric(item: MediaItem): Lyric? = null

    /** 渠道自检，启动时跑一次，用于在「渠道管理」里显示健康度。 */
    suspend fun healthCheck(): SourceResult<Unit> =
        SourceResult.Success(Unit)
}

/** 小工具：把耗时包装成一个统一结果。 */
internal inline fun <T> timed(block: () -> T): SourceResult<T> {
    val start = System.currentTimeMillis()
    return try {
        SourceResult.Success(block(), (System.currentTimeMillis() - start).toInt())
    } catch (e: Exception) {
        SourceResult.Failure(AppError.Unknown(e.message ?: "渠道异常"))
    }
}