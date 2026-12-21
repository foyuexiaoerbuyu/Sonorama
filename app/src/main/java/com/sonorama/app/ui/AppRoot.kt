package com.sonorama.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.core.model.MediaKind
import com.sonorama.app.data.Catalog
import com.sonorama.app.data.local.Library
import com.sonorama.app.data.MetaBackfill
import com.sonorama.app.data.DownloadStore
import com.sonorama.app.data.backup.LibraryBackup
import com.sonorama.app.data.local.Settings
import com.sonorama.app.data.source.SourceRegistry
import com.sonorama.app.player.NowPlaying
import com.sonorama.app.ui.components.BottomTabs
import com.sonorama.app.ui.components.MiniPlayer
import com.sonorama.app.ui.nav.Navigator
import com.sonorama.app.ui.nav.Route
import com.sonorama.app.ui.nav.Tab
import com.sonorama.app.ui.screens.BrowseKind
import com.sonorama.app.ui.screens.BrowseScreen
import com.sonorama.app.ui.screens.FilmDetailScreen
import com.sonorama.app.ui.screens.HomeScreen
import com.sonorama.app.ui.screens.LibraryKind
import com.sonorama.app.ui.screens.LibraryListScreen
import com.sonorama.app.ui.screens.DownloadsScreen
import com.sonorama.app.ui.screens.LyricScreen
import com.sonorama.app.ui.screens.MineScreen
import com.sonorama.app.ui.screens.PlayerScreen
import com.sonorama.app.ui.screens.QueueScreen
import com.sonorama.app.ui.screens.PlaylistDetailScreen
import com.sonorama.app.ui.screens.PlaylistsScreen
import com.sonorama.app.ui.screens.SearchScreen
import com.sonorama.app.ui.screens.SettingsScreen
import com.sonorama.app.ui.screens.ShortVideoScreen
import com.sonorama.app.ui.screens.SourcesScreen
import com.sonorama.app.ui.screens.VideoPlayerScreen
import com.sonorama.app.ui.theme.C
import kotlinx.coroutines.delay

/**
 * 应用根节点：路由 + 全局播放心跳。
 * 这里没有引 navigation 库，一个栈 + when 就能覆盖全部页面。
 */
@Composable
fun SonoramaApp() {
    val context = LocalContext.current
    val nav = remember { Navigator() }

    LaunchedEffect(Unit) {
        Library.init(context)
        Settings.init(context)
        DownloadStore.init(context)
        LibraryBackup.init(context)
        NowPlaying.attach(context)
        SourceRegistry.init(context)
        // 真实渠道：启动时并发探一次健康度，「渠道管理」里的小圆点就是真实状态
        SourceRegistry.refreshHealth()
    }

    // 老历史补封面走后台：先让首屏出来，再一条条问渠道，别跟首屏抢网络
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(2000)
        MetaBackfill.run()
    }

    // 播放心跳已经移到 NowPlaying 内部（锁屏后界面不跑，但心跳必须继续），
    // 这里不再驱动 advance，只保留启动时的一次性初始化。

    BackHandler(enabled = nav.stack.size > 1) { nav.pop() }

    fun openItem(item: MediaItem, context: List<MediaItem> = emptyList()) {
        if (item.kind == MediaKind.MUSIC) {
            // 点搜索结果不是只播这一首：把同屏其它音乐一起塞进队列，
            // 播放页才能整页上下滑切歌
            val queue = context.filter { it.kind == MediaKind.MUSIC }.ifEmpty { listOf(item) }
            val start = queue.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
            NowPlaying.play(queue, start)
            nav.push(Route.Player)
        } else {
            nav.push(Route.Detail(item.id))
        }
    }

    // 迷你播放器：放的是影视就回追剧页，放的是音乐才进音乐播放页
    fun openNowPlaying() {
        val item = NowPlaying.current ?: return
        if (NowPlaying.isFilm) {
            nav.push(Route.VideoPlayer(item.id, NowPlaying.episode))
        } else {
            nav.push(Route.Player)
        }
    }

    Box(Modifier.fillMaxSize().background(C.Bg)) {
        when (val route = nav.current) {
            is Route.Home -> Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    HomeScreen(
                        onSearch = { nav.push(Route.Search) },
                        onPlayMusic = { list, index ->
                            NowPlaying.play(list, index)
                            nav.push(Route.Player)
                        },
                        onOpenItem = { openItem(it) },
                        onOpenShort = { nav.switchTab(Tab.Video) },
                        onResumeFilm = { film, ep -> nav.push(Route.VideoPlayer(film.id, ep)) },
                        onOpenHistory = { nav.push(Route.MineLibrary(LibraryKind.HISTORY)) },
                        onOpenBrowse = { key -> nav.push(Route.Browse(key)) }
                    )
                }
                MiniPlayer(onOpen = { openNowPlaying() })
                BottomTabs(Tab.Home) { nav.switchTab(it) }
            }

            is Route.Mine -> Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) {
                    MineScreen(
                        onOpenSources = { nav.push(Route.Sources) },
                        onOpenLibrary = { kind -> nav.push(Route.MineLibrary(kind)) },
                        onOpenPlaylists = { kind -> nav.push(Route.Playlists(kind)) },
                        onOpenSettings = { nav.push(Route.Settings) },
                        onOpenDownloads = { nav.push(Route.Downloads) }
                    )
                }
                MiniPlayer(onOpen = { openNowPlaying() })
                BottomTabs(Tab.Mine) { nav.switchTab(it) }
            }

            is Route.Browse -> BrowseScreen(
                kind = BrowseKind.of(route.key),
                onBack = { nav.pop() },
                onOpenDetail = { item -> openItem(item) },
                onPlayMusic = { list, index ->
                    NowPlaying.play(list, index)
                    nav.push(Route.Player)
                },
                onOpenShort = { nav.switchTab(Tab.Video) }
            )

            is Route.MineLibrary -> LibraryListScreen(
                kind = route.kind,
                onBack = { nav.pop() },
                onOpenItem = { item ->
                    // 收藏 / 历史里的条目可能来自很久以前，进内存索引再跳转，避免详情页找不到
                    Catalog.remember(item)
                    when (item.kind) {
                        MediaKind.MUSIC -> {
                            NowPlaying.playSingle(item)
                            nav.push(Route.Player)
                        }
                        MediaKind.SERIES, MediaKind.MOVIE -> {
                            // 集数已知就直接续播到那一集；未知（老记录没存集数）先进详情页，
                            // 让详情页从渠道把集数补齐，免得播放页的选集条只剩一集、切不了集
                            if (item.episodeCount > 0) {
                                val ep = Library.resumeOf(item.id)?.episode ?: 1
                                nav.push(Route.VideoPlayer(item.id, ep))
                            } else {
                                nav.push(Route.Detail(item.id))
                            }
                        }
                        MediaKind.SHORT_VIDEO -> nav.push(Route.Detail(item.id))
                    }
                }
            )

            is Route.Downloads -> DownloadsScreen(
                onBack = { nav.pop() },
                onPlay = { item, episode ->
                    Catalog.remember(item)
                    when (item.kind) {
                        MediaKind.MUSIC -> {
                            NowPlaying.playSingle(item)
                            nav.push(Route.Player)
                        }
                        MediaKind.SERIES, MediaKind.MOVIE -> nav.push(Route.VideoPlayer(item.id, episode))
                        MediaKind.SHORT_VIDEO -> nav.push(Route.Detail(item.id))
                    }
                }
            )

            is Route.Playlists -> PlaylistsScreen(                kind = route.kind,
                onBack = { nav.pop() },
                onOpenPlaylist = { nav.push(Route.PlaylistDetail(it)) }
            )

            is Route.PlaylistDetail -> PlaylistDetailScreen(
                playlistId = route.id,
                onBack = { nav.pop() },
                onPlay = { items, index ->
                    items.forEach { Catalog.remember(it) }
                    NowPlaying.play(items, index)
                    nav.push(Route.Player)
                },
                onOpenItem = { item ->
                    // 片单里的条目可能很久没打开过，先进索引再跳，免得详情页找不到
                    Catalog.remember(item)
                    when (item.kind) {
                        MediaKind.MUSIC -> {
                            NowPlaying.playSingle(item)
                            nav.push(Route.Player)
                        }
                        MediaKind.SHORT_VIDEO -> nav.push(Route.Detail(item.id))
                        else -> {
                            if (item.episodeCount > 0) {
                                val ep = Library.resumeOf(item.id)?.episode ?: 1
                                nav.push(Route.VideoPlayer(item.id, ep))
                            } else {
                                nav.push(Route.Detail(item.id))
                            }
                        }
                    }
                }
            )

            is Route.ShortVideo -> Column(Modifier.fillMaxSize()) {                Box(Modifier.weight(1f)) { ShortVideoScreen() }
                BottomTabs(Tab.Video) { nav.switchTab(it) }
            }

            is Route.Search -> SearchScreen(
                onBack = { nav.pop() },
                onOpenItem = { item, list -> openItem(item, list) },
                onOpenPlaylists = { kind -> nav.push(Route.Playlists(kind)) }
            )

            is Route.Player -> PlayerScreen(
                onBack = { nav.pop() },
                onOpenLyric = { nav.push(Route.Lyric) },
                onOpenPlaylists = { kind -> nav.push(Route.Playlists(kind)) },
                onOpenQueue = { nav.push(Route.Queue) }
            )

            is Route.Queue -> QueueScreen(onBack = { nav.pop() })

            is Route.Lyric -> LyricScreen(onBack = { nav.pop() })

            is Route.Detail -> FilmDetailScreen(
                filmId = route.id,
                onBack = { nav.pop() },
                onPlay = { film, episode ->
                    // 播放状态交给播放页自己初始化，这里只负责跳转，
                    // 否则会先起播第 1 集、再由播放页覆盖，续播点就被跳过了
                    nav.push(Route.VideoPlayer(film.id, episode))
                },
                onOpenPlaylists = { kind -> nav.push(Route.Playlists(kind)) },
                onOpenFilm = { id -> nav.push(Route.Detail(id)) }
            )

            is Route.VideoPlayer -> VideoPlayerScreen(
                filmId = route.filmId,
                episode = route.episode,
                onBack = { nav.pop() },
                onOpenFilm = { nav.push(Route.Detail(it.id)) },
                onSelectEpisode = { film, ep -> nav.replaceTop(Route.VideoPlayer(film.id, ep)) },
                onOpenPlaylists = { kind -> nav.push(Route.Playlists(kind)) }
            )

            is Route.Sources -> SourcesScreen(onBack = { nav.pop() })

            is Route.Settings -> SettingsScreen(
                onBack = { nav.pop() },
                onOpenSources = { nav.push(Route.Sources) }
            )
        }
    }
}
