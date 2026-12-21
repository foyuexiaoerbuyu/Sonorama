package com.sonorama.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sonorama.app.data.local.Library
import com.sonorama.app.data.local.toMediaItem
import com.sonorama.app.data.source.SourceRegistry

/**
 * 老记录补封面 / 补集数。
 *
 * 早期版本记历史时只存了标题，没存封面；这些条目在列表里就是一块黑框。
 * 这里在启动后悄悄逐条回渠道问一次详情，拿到封面和集数就写回本地快照，
 * 之后就不用再问了。拿不到就跳过——不拿别的图糊上去。
 */
object MetaBackfill {

    /** 这一轮总共要补多少条、已经补完多少条（界面可显示进度）。 */
    var total by mutableStateOf(0)
        private set
    var done by mutableStateOf(0)
        private set
    var running by mutableStateOf(false)
        private set

    private var started = false

    suspend fun run() {
        if (started) return
        started = true
        val todo = Library.historyMissingCover()
        if (todo.isEmpty()) return
        running = true
        total = todo.size
        done = 0
        try {
            for (entry in todo) {
                val item = entry.toMediaItem()
                // 假源已经没有适配器了，enrich 直接返回 null，这里自然跳过
                val fresh = runCatching { SourceRegistry.enrichItem(item) }.getOrNull()
                if (fresh != null && (!fresh.coverUrl.isNullOrBlank() || fresh.episodeCount > 0)) {
                    Library.patchSaved(fresh)
                }
                done++
            }
        } finally {
            running = false
        }
    }
}
