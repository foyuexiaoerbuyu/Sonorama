package com.sonorama.app.ui.nav

import androidx.compose.runtime.mutableStateListOf
import com.sonorama.app.ui.screens.LibraryKind

/** 页面路由。没有引 navigation 库，一个栈就够了，也少一层依赖。 */
sealed interface Route {
    data object Home : Route
    data object Search : Route
    data object Player : Route
    data object Queue : Route
    data object Lyric : Route
    data object ShortVideo : Route
    data class Detail(val id: String) : Route
    data class VideoPlayer(val filmId: String, val episode: Int = 1) : Route
    data object Mine : Route
    data object Sources : Route

    /** 设置（音质 / 清晰度 / 本地数据）。 */
    data object Settings : Route

    /** 首页各分区的落地页：分类 + 页内搜索 + 瀑布流推荐，key 见 BrowseKind。 */
    data class Browse(val key: String) : Route

    /** 我的收藏 / 播放历史 / 追剧清单。 */
    data class MineLibrary(val kind: LibraryKind) : Route

    /** 我的歌单 / 我的片单（本机自建，kind 区分用途）。 */
    data class Playlists(val kind: String = "music") : Route
    data class PlaylistDetail(val id: String) : Route

    /** 离线缓存（本机真实下载的文件）。 */
    data object Downloads : Route
}

enum class Tab(val route: Route, val label: String) {
    Home(Route.Home, "首页"),
    Video(Route.ShortVideo, "短视频"),
    Mine(Route.Mine, "我的")
}

class Navigator {
    val stack = mutableStateListOf<Route>(Route.Home)
    val current: Route get() = stack.last()

    fun push(route: Route) {
        if (stack.lastOrNull() == route) return
        stack.add(route)
    }

    fun pop(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        return true
    }

    /** 换掉栈顶，不新增层级（切集用，返回键还是回上一页）。 */
    fun replaceTop(route: Route) {
        if (stack.isEmpty()) {
            stack.add(route)
            return
        }
        if (stack.last() == route) return
        stack[stack.lastIndex] = route
    }

    fun switchTab(tab: Tab) {
        stack.clear()
        stack.add(tab.route)
    }

    fun tabOf(route: Route): Tab? = when (route) {
        Route.Home -> Tab.Home
        Route.ShortVideo -> Tab.Video
        Route.Mine -> Tab.Mine
        else -> null
    }
}