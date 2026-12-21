package com.sonorama.app.data.source

import com.sonorama.app.core.model.Gradient
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.core.model.MediaKind
import com.sonorama.app.core.model.PlaybackInfo
import com.sonorama.app.core.model.SourceInfo
import com.sonorama.app.core.model.SourceResult
import kotlinx.coroutines.delay

/**
 * 演示内容库。
 *
 * 真实开发时这个文件会被删掉：内容全部来自各第三方渠道的 open api。
 * 现在用它让整条链路（适配 → 聚合 → 渲染 → 播放）先跑通。
 */
object DemoCatalog {

    val CLOUD_MUSIC = SourceInfo("cloud-music", "云音乐", 0xFFFF3D5EL)
    val SODA_MUSIC = SourceInfo("soda-music", "汽水音乐", 0xFF4E7BFFL)
    val SHORT_VIDEO = SourceInfo("short-video", "短视频开放平台", 0xFFE7B15BL)
    val LONG_VIDEO = SourceInfo("long-video", "长视频开放平台", 0xFF4E7BFFL)

    val songs: List<MediaItem> = listOf(
        MediaItem(
            id = "cm-1001", kind = MediaKind.MUSIC, title = "晴天", subtitle = "周杰伦 · 叶惠美",
            author = "周杰伦", source = CLOUD_MUSIC,
            gradient = Gradient(0xFFF3A65CL, 0xFFE0583FL),
            durationMs = 269_000L, badge = "无损 Hi-Res"
        ),
        MediaItem(
            id = "cm-1002", kind = MediaKind.MUSIC, title = "夜曲", subtitle = "周杰伦 · 十一月的萧邦",
            author = "周杰伦", source = CLOUD_MUSIC,
            gradient = Gradient(0xFFEE4A6BL, 0xFF4E1030L),
            durationMs = 227_000L
        ),
        MediaItem(
            id = "cm-1003", kind = MediaKind.MUSIC, title = "富士山下", subtitle = "陈奕迅 · What's Going On",
            author = "陈奕迅", source = CLOUD_MUSIC,
            gradient = Gradient(0xFF3E729FL, 0xFF0E2130L),
            durationMs = 259_000L
        ),
        MediaItem(
            id = "cm-1004", kind = MediaKind.MUSIC, title = "平凡之路", subtitle = "朴树 · 猎户星座",
            author = "朴树", source = CLOUD_MUSIC,
            gradient = Gradient(0xFF8CAA79L, 0xFF28351FL),
            durationMs = 302_000L
        ),
        MediaItem(
            id = "sm-2001", kind = MediaKind.MUSIC, title = "起风了", subtitle = "买辣椒也用券 · 单曲",
            author = "买辣椒也用券", source = SODA_MUSIC,
            gradient = Gradient(0xFF7B6BF0L, 0xFF37BEF0L),
            durationMs = 325_000L
        ),
        MediaItem(
            id = "sm-2002", kind = MediaKind.MUSIC, title = "海阔天空", subtitle = "Beyond · 乐与怒",
            author = "Beyond", source = SODA_MUSIC,
            gradient = Gradient(0xFFEFC152L, 0xFF7C4E12L),
            durationMs = 326_000L
        ),
        MediaItem(
            id = "sm-2003", kind = MediaKind.MUSIC, title = "爱在西元前", subtitle = "周杰伦 · 范特西",
            author = "周杰伦", source = SODA_MUSIC,
            gradient = Gradient(0xFFC084FCL, 0xFF3B0764L),
            durationMs = 234_000L
        ),
        MediaItem(
            id = "sm-2004", kind = MediaKind.MUSIC, title = "光年之外", subtitle = "邓紫棋 · 光年之外",
            author = "邓紫棋", source = SODA_MUSIC,
            gradient = Gradient(0xFF38BDF8L, 0xFF0C2A45L),
            durationMs = 235_000L
        )
    )

    val films: List<MediaItem> = listOf(
        MediaItem(
            id = "lv-3001", kind = MediaKind.SERIES, title = "三体", subtitle = "2023 · 科幻 · 30 集",
            description = "纳米材料专家汪淼受邀调查一系列科学家离奇死亡事件，逐步接触到一个名为「三体」的虚拟世界游戏，背后指向一场跨越四百年的人类与外星文明博弈。",
            author = "张鲁一 / 于和伟 / 陈瑾", source = LONG_VIDEO,
            gradient = Gradient(0xFF1E3157L, 0xFF080B14L),
            badge = "更新至 30 集", score = "8.7", episodeCount = 30, updatedEpisodes = 30
        ),
        MediaItem(
            id = "lv-3002", kind = MediaKind.SERIES, title = "漫长的季节", subtitle = "2023 · 悬疑 · 12 集",
            description = "一起跨越二十年的碎尸案，把一个东北小城的三个老人重新绑在一起。",
            author = "范伟 / 秦昊 / 陈明昊", source = LONG_VIDEO,
            gradient = Gradient(0xFF4A3620L, 0xFF100C07L),
            badge = "全 12 集", score = "9.4", episodeCount = 12, updatedEpisodes = 12
        ),
        MediaItem(
            id = "lv-3003", kind = MediaKind.MOVIE, title = "流浪地球 2", subtitle = "2023 · 科幻 · 173 分钟",
            description = "太阳危机来临之前，人类为寻找新家园所做的最后努力。",
            author = "吴京 / 刘德华 / 李雪健", source = LONG_VIDEO,
            gradient = Gradient(0xFF134455L, 0xFF060F13L),
            badge = "电影", score = "8.3", durationMs = 10_380_000L
        ),
        MediaItem(
            id = "lv-3004", kind = MediaKind.SERIES, title = "狂飙", subtitle = "2023 · 犯罪 · 39 集",
            description = "一名基层刑警与一个鱼贩子，二十年缠斗与沉浮。",
            author = "张译 / 张颂文", source = LONG_VIDEO,
            gradient = Gradient(0xFF3A1E2AL, 0xFF0E070BL),
            badge = "全 39 集", score = "8.5", episodeCount = 39, updatedEpisodes = 39
        )
    )

    val shorts: List<MediaItem> = listOf(
        MediaItem(
            id = "sv-4001", kind = MediaKind.SHORT_VIDEO, title = "凌晨四点的城市",
            author = "@夜行者", description = "凌晨四点的城市，只有环卫工和便利店还醒着。#城市夜景 #治愈",
            source = SHORT_VIDEO, gradient = Gradient(0xFF2C1C52L, 0xFF0A0812L),
            durationMs = 72_000L, likes = "18.2w", comments = "3241"
        ),
        MediaItem(
            id = "sv-4002", kind = MediaKind.SHORT_VIDEO, title = "手冲咖啡 30 秒",
            author = "@豆子日记", description = "水温 92 度，闷蒸 30 秒，慢一点更好喝。",
            source = SHORT_VIDEO, gradient = Gradient(0xFF4E2E1BL, 0xFF130A05L),
            durationMs = 34_000L, likes = "7.6w", comments = "892"
        ),
        MediaItem(
            id = "sv-4003", kind = MediaKind.SHORT_VIDEO, title = "雨后的老街",
            author = "@胶片日常", description = "下过雨的石板路，反光比滤镜好看。",
            source = SHORT_VIDEO, gradient = Gradient(0xFF1B3B3AL, 0xFF06100FL),
            durationMs = 51_000L, likes = "23.1w", comments = "5120"
        ),
        MediaItem(
            id = "sm-2005", kind = MediaKind.SHORT_VIDEO, title = "歌手彩排花絮",
            author = "@汽水现场", description = "副歌部分唱了七遍才过，但他自己还在挑。",
            source = SODA_MUSIC, gradient = Gradient(0xFF7A2B4FL, 0xFF14060BL),
            durationMs = 46_000L, likes = "9.4w", comments = "1203"
        )
    )

    val all: List<MediaItem> = songs + films + shorts
}

/** 云音乐渠道：只提供音乐。 */
class CloudMusicAdapter : MediaSourceAdapter {
    override val info = DemoCatalog.CLOUD_MUSIC
    override val kinds = setOf(MediaKind.MUSIC)

    override suspend fun search(query: String): SourceResult<List<MediaItem>> {
        delay(120)
        val hit = DemoCatalog.songs.filter { it.source.id == info.id && it.matches(query) }
        return SourceResult.Success(hit, 120)
    }

    override suspend fun feed(kind: MediaKind, page: Int): SourceResult<List<MediaItem>> {
        delay(90)
        return SourceResult.Success(DemoCatalog.songs.filter { it.source.id == info.id }, 90)
    }

    override suspend fun resolve(item: MediaItem): SourceResult<PlaybackInfo> {
        delay(60)
        // 真实实现：拿到该渠道返回的播放地址与鉴权 token
        return SourceResult.Success(PlaybackInfo(item.id, item.playUrl, quality = "无损"))
    }
}

/** 汽水音乐渠道：音乐 + 短视频。 */
class SodaMusicAdapter : MediaSourceAdapter {
    override val info = DemoCatalog.SODA_MUSIC
    override val kinds = setOf(MediaKind.MUSIC, MediaKind.SHORT_VIDEO)

    override suspend fun search(query: String): SourceResult<List<MediaItem>> {
        delay(210)
        val hit = DemoCatalog.all.filter { it.source.id == info.id && it.matches(query) }
        return SourceResult.Success(hit, 210)
    }

    override suspend fun feed(kind: MediaKind, page: Int): SourceResult<List<MediaItem>> {
        delay(180)
        return SourceResult.Success(DemoCatalog.all.filter { it.source.id == info.id && it.kind == kind }, 180)
    }

    override suspend fun resolve(item: MediaItem): SourceResult<PlaybackInfo> {
        delay(70)
        return SourceResult.Success(PlaybackInfo(item.id, item.playUrl, quality = "高清"))
    }
}

/** 短视频渠道：只提供短视频。 */
class ShortVideoAdapter : MediaSourceAdapter {
    override val info = DemoCatalog.SHORT_VIDEO
    override val kinds = setOf(MediaKind.SHORT_VIDEO)

    override suspend fun search(query: String): SourceResult<List<MediaItem>> {
        delay(160)
        return SourceResult.Success(DemoCatalog.shorts.filter { it.source.id == info.id && it.matches(query) }, 160)
    }

    override suspend fun feed(kind: MediaKind, page: Int): SourceResult<List<MediaItem>> {
        delay(140)
        return SourceResult.Success(DemoCatalog.shorts.filter { it.source.id == info.id }, 140)
    }

    override suspend fun resolve(item: MediaItem): SourceResult<PlaybackInfo> {
        delay(50)
        return SourceResult.Success(PlaybackInfo(item.id, item.playUrl, quality = "720P"))
    }
}

/** 长视频渠道：电影 + 剧集。 */
class LongVideoAdapter : MediaSourceAdapter {
    override val info = DemoCatalog.LONG_VIDEO
    override val kinds = setOf(MediaKind.MOVIE, MediaKind.SERIES)

    override suspend fun search(query: String): SourceResult<List<MediaItem>> {
        delay(240)
        return SourceResult.Success(DemoCatalog.films.filter { it.matches(query) }, 240)
    }

    override suspend fun feed(kind: MediaKind, page: Int): SourceResult<List<MediaItem>> {
        delay(200)
        return SourceResult.Success(DemoCatalog.films.filter { it.kind == kind }, 200)
    }

    override suspend fun resolve(item: MediaItem): SourceResult<PlaybackInfo> {
        delay(80)
        return SourceResult.Success(PlaybackInfo(item.id, item.playUrl, quality = "1080P"))
    }
}

/** 演示用：标题或副标题命中即算搜到。 */
internal fun MediaItem.matches(query: String): Boolean {
    if (query.isBlank()) return true
    val q = query.trim()
    return title.contains(q, true) ||
        subtitle.contains(q, true) ||
        author.contains(q, true)
}