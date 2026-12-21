package com.sonorama.app.data

import com.sonorama.app.core.model.MediaItem
import java.util.concurrent.ConcurrentHashMap

/**
 * 进程内内容缓存。
 *
 * 没有后端就没有「内容详情接口」可查，列表页拿到的 MediaItem 一旦离开页面就没了，
 * 所以凡是经过聚合层/播放层的内容都往这里存一份：
 *  - 详情页、追剧页靠 id 回查；
 *  - 「继续观看」靠 id 找回封面、集数、来源，再去续播。
 * 只放内存，进程重启后由首屏 feed 重新填充（续播点本身在 SharedPreferences 里，不受影响）。
 */
object Catalog {

    private val items = ConcurrentHashMap<String, MediaItem>()

    fun remember(list: List<MediaItem>) {
        list.forEach { items[it.id] = it }
    }

    fun remember(item: MediaItem) {
        items[item.id] = item
    }

    fun find(id: String?): MediaItem? = id?.let { items[it] }

    fun all(): List<MediaItem> = items.values.toList()

    fun films(): List<MediaItem> =
        items.values.filter {
            it.kind == com.sonorama.app.core.model.MediaKind.MOVIE ||
                it.kind == com.sonorama.app.core.model.MediaKind.SERIES
        }
}
