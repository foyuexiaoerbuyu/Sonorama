package com.sonorama.app.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.core.model.MediaKind
import com.sonorama.app.data.local.Library
import com.sonorama.app.data.local.toMediaItem
import com.sonorama.app.data.source.SourceRegistry

/**
 * 追剧更新检查。
 *
 * 这个 App 没有服务端，所以「更新提醒」不能靠推送，只能在打开首页时
 * 拿追剧清单去各自渠道问一次「现在一共几集」，跟本地记下的集数比。
 * 只有渠道真的多出集数才算更新——查不到、接口没给集数都当作没有更新，
 * 绝不凭时间猜「应该更新了」。
 */
object UpdateCenter {

    data class Update(val item: MediaItem, val oldCount: Int, val newCount: Int)

    var updates by mutableStateOf<List<Update>>(emptyList())
        private set

    /** 这一轮真正问到的剧数（查询失败的不算），用来如实显示「检查了 N 部」。 */
    var checkedCount by mutableStateOf(0)
        private set

    var checking by mutableStateOf(false)
        private set

    var errorText by mutableStateOf<String?>(null)
        private set

    private var lastCheckedAt = 0L

    /** 首页每次进来都会调；60 秒内不重复打渠道接口。 */
    suspend fun refresh(force: Boolean = false) {
        if (checking) return
        if (!force && System.currentTimeMillis() - lastCheckedAt < 60_000L) return
        checking = true
        errorText = null
        val found = mutableListOf<Update>()
        var checked = 0
        try {
            val subs = Library.subscriptionItems { Catalog.find(it) }
            var failed = 0
            for (saved in subs) {
                val item = saved.toMediaItem()
                if (item.kind != MediaKind.SERIES && item.kind != MediaKind.MOVIE) continue
                val fresh = runCatching { SourceRegistry.enrichItem(item) }.getOrNull()
                if (fresh == null) {
                    failed++
                    continue
                }
                checked++
                val newCount = fresh.episodeCount
                if (newCount <= 0) continue
                // 本地快照可能没有集数（老数据），那就先按 0 算，第一次就能发现「有多集」
                val oldCount = saved.episodeCount
                if (newCount > oldCount && newCount > Library.updateSeen(saved.id)) {
                    found.add(Update(fresh, oldCount, newCount))
                }
                // 顺手把本地快照的集数对齐到渠道，老数据缺集数也能自愈
                Library.updateSubscriptionCount(saved.id, newCount)
            }
            if (failed > 0 && checked == 0) {
                errorText = "$failed 部剧的渠道没返回集数，可能是网络或接口限制"
            }
        } finally {
            updates = found
            checkedCount = checked
            lastCheckedAt = System.currentTimeMillis()
            checking = false
        }
    }

    /** 点开某条更新后清掉对应的红点。 */
    fun markSeen(update: Update) {
        Library.markUpdateSeen(update.item.id, update.newCount)
        updates = updates.filterNot { it.item.id == update.item.id }
    }
}
