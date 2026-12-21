package com.sonorama.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.core.model.MediaKind
import com.sonorama.app.data.MediaAggregator
import com.sonorama.app.data.source.SourceRegistry
import com.sonorama.app.ui.components.GradientCover
import com.sonorama.app.ui.components.IconCircle
import com.sonorama.app.ui.components.Pill
import com.sonorama.app.ui.components.SourceBadge
import com.sonorama.app.ui.theme.C
import kotlinx.coroutines.delay

/**
 * 一个分类：要么是「按类型过滤渠道 feed」（如 剧集 / 电影），要么是真的把词发给渠道搜（如 华语 / 纪录片）。
 * 两种都只用渠道真返回的数据，绝不在本地编内容。
 */
data class BrowseCategory(
    val label: String,
    val query: String = "",
    val onlyKind: MediaKind? = null
)

enum class BrowseKind(
    val key: String,
    val title: String,
    val kinds: List<MediaKind>,
    val categories: List<BrowseCategory>
) {
    MUSIC(
        "music", "音乐",
        listOf(MediaKind.MUSIC),
        listOf(
            BrowseCategory("推荐"),
            BrowseCategory("华语", query = "华语"),
            BrowseCategory("欧美", query = "欧美"),
            BrowseCategory("粤语", query = "粤语"),
            BrowseCategory("古风", query = "古风"),
            BrowseCategory("摇滚", query = "摇滚"),
            BrowseCategory("纯音乐", query = "纯音乐")
        )
    ),
    FILM(
        "film", "长视频",
        listOf(MediaKind.SERIES, MediaKind.MOVIE),
        // 剧集 / 电影 不是搜索词，而是按类型过滤渠道 feed —— 这两个词在渠道标题里根本搜不到
        listOf(
            BrowseCategory("推荐"),
            BrowseCategory("剧集", onlyKind = MediaKind.SERIES),
            BrowseCategory("电影", onlyKind = MediaKind.MOVIE),
            BrowseCategory("纪录片", query = "纪录片"),
            BrowseCategory("悬疑", query = "悬疑"),
            BrowseCategory("古装", query = "古装")
        )
    ),
    SHORT(
        "short", "短视频",
        listOf(MediaKind.SHORT_VIDEO),
        listOf(
            BrowseCategory("推荐"),
            BrowseCategory("科普", query = "科普"),
            BrowseCategory("美食", query = "美食"),
            BrowseCategory("旅行", query = "旅行"),
            BrowseCategory("纪录片", query = "纪录片")
        )
    );

    companion object {
        fun of(key: String): BrowseKind = entries.firstOrNull { it.key == key } ?: MUSIC
    }
}

/** 当前分类对应要发给渠道的词：推荐 = 空（走 feed），其他分类 = 分类自带的词。 */
private fun BrowseKind.categoryOf(index: Int): BrowseCategory =
    categories.getOrElse(index) { categories.first() }

/** 取一页：有关键词就真搜（搜索接口不分页），没关键词就取该类型的渠道 feed（可按类型再收窄）。 */
private suspend fun loadPage(kind: BrowseKind, category: BrowseCategory, page: Int): List<MediaItem> {
    val q = category.query.trim()
    if (q.isNotEmpty()) {
        if (page > 0) return emptyList()
        return MediaAggregator.search(q).items
            .filter { it.kind in kind.kinds }
            .filter { category.onlyKind == null || it.kind == category.onlyKind }
    }
    val sourceKinds = listOfNotNull(category.onlyKind).ifEmpty { kind.kinds }
    // 第二页起放宽超时：影视渠道一页要先抓列表页再补 6 个详情（集数），6 秒会被掐掉，
    // 结果就是「滑到底永远不加载」；这里给它 15 秒，掐掉的风险交给下面的兜底逻辑。
    val budget = if (page == 0) 6_000L else 15_000L
    return sourceKinds
        .flatMap { MediaAggregator.feed(it, limit = 12, page = page, timeoutMs = budget) }
        .distinctBy { it.kind to it.dedupeKey }
}

@Composable
fun BrowseScreen(
    kind: BrowseKind,
    onBack: () -> Unit,
    onOpenDetail: (MediaItem) -> Unit,
    onPlayMusic: (List<MediaItem>, Int) -> Unit,
    onOpenShort: () -> Unit
) {
    var category by remember { mutableStateOf(0) }
    var keyword by remember { mutableStateOf("") }
    var searchInput by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var items by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf(0) }
    var noMore by remember { mutableStateOf(false) }
    var reloadTick by remember { mutableStateOf(0) }
    var loadingMore by remember { mutableStateOf(false) }
    val gridState = rememberLazyStaggeredGridState()
    val keyboard = LocalSoftwareKeyboardController.current

    val channelCount = remember(kind) {
        kind.kinds.sumOf { SourceRegistry.activeAdapters(it).size }
    }
    val cat = kind.categoryOf(category)
    val label = if (keyword.isNotBlank()) keyword else cat.label

    // 换类型 / 换分类 / 提交搜索 / 重试：都从第一页重取
    LaunchedEffect(kind, category, keyword, reloadTick) {
        loading = true
        loaded = false
        page = 0
        noMore = false
        items = emptyList()
        items = loadPage(kind, if (keyword.isBlank()) cat else BrowseCategory("", query = keyword.trim()), 0)
        loaded = true
        loading = false
    }

    // 真正滚到底就自动续取下一页。
    // 这里用 snapshotFlow 监听「最后一个可见格子」而不是把它做成 LaunchedEffect 的 key：
    // 手指滑动时这个布尔值会反复 true/false 抖动，一旦当 key，正在飞的请求会被反复取消，
    // 表现出来就是「滑到底一直转圈/一直不加载」。
    LaunchedEffect(kind, category, keyword) {
        snapshotFlow {
            val lastVisible = gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            Triple(lastVisible, items.size, items.isNotEmpty() && !noMore && !loading)
        }.collect { (lastVisible, size, ready) ->
            if (!ready || loadingMore || size == 0 || lastVisible < size - 3) return@collect
            loadingMore = true
            try {
                val next = page + 1
                val more = loadPage(kind, if (keyword.isBlank()) cat else BrowseCategory("", query = keyword.trim()), next)
                val fresh = more.filter { candidate ->
                    items.none { it.kind == candidate.kind && it.dedupeKey == candidate.dedupeKey }
                }
                if (fresh.isEmpty()) noMore = true else { items = items + fresh; page = next }
            } finally {
                loadingMore = false
            }
        }
    }

    Column(Modifier.fillMaxSize().background(C.Bg).navigationBarsPadding()) {
        // 顶栏：返回 / 标题 / 页内搜索开关
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconCircle(Icons.Filled.ArrowBack, "返回", size = 30.dp, iconSize = 17.dp, onClick = onBack)
            Spacer(Modifier.width(10.dp))
            Text(
                if (keyword.isBlank()) kind.title else "「$keyword」",
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = C.Text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconCircle(
                Icons.Filled.Search,
                if (searchOpen) "收起搜索" else "搜索",
                size = 30.dp,
                iconSize = 17.dp
            ) {
                searchOpen = !searchOpen
                if (!searchOpen) {
                    searchInput = ""
                    keyword = ""
                }
            }
        }

        // 页内搜索：只在这个类型里搜，按回车才发请求
        if (searchOpen) {
            TextField(
                value = searchInput,
                onValueChange = { searchInput = it },
                singleLine = true,
                placeholder = { Text("在${kind.title}里搜，回车确认", fontSize = 13.sp, color = C.Muted) },
                leadingIcon = {
                    Icon(Icons.Filled.Search, null, tint = C.Muted, modifier = Modifier.size(16.dp))
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    keyword = searchInput.trim()
                    keyboard?.hide()
                }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.White.copy(alpha = 0.07f),
                    unfocusedContainerColor = Color.White.copy(alpha = 0.07f),
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    focusedTextColor = C.Text,
                    unfocusedTextColor = C.Text,
                    cursorColor = C.Red
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(48.dp)
            )
            Spacer(Modifier.height(10.dp))
        }

        // 分类：第一项「推荐」走 feed，其余是真搜出去的关键词
        if (keyword.isBlank()) {
            LazyRow(
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                kind.categories.forEachIndexed { index, c ->
                    item(key = c.label) {
                        Pill(c.label, category == index, Modifier.width(66.dp)) { category = index }
                    }
                }
            }
        }

        // 真实状态行：几个渠道、现在多少条
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                when {
                    loading && items.isEmpty() -> "正在从 $channelCount 个渠道取…"
                    keyword.isNotBlank() || cat.query.isNotBlank() || cat.onlyKind != null -> "$channelCount 个渠道 · 「$label」${items.size} 条"
                    else -> "$channelCount 个渠道 · 已取 ${items.size} 条"
                },
                fontSize = 11.sp,
                color = C.Muted2,
                modifier = Modifier.weight(1f)
            )
            if (loaded && items.isNotEmpty()) {
                Text(if (noMore) "到底了" else if (loadingMore) "正在加载…" else "继续下滑加载", fontSize = 11.sp, color = C.Muted2)
            }
        }

        Box(Modifier.fillMaxWidth().weight(1f)) {
            if (loaded && items.isEmpty()) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 22.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.04f))
                        .padding(16.dp)
                ) {
                    Text(
                        if (keyword.isNotBlank() || cat.query.isNotBlank() || cat.onlyKind != null) "「$label」在 $channelCount 个渠道里都没有结果"
                        else "$channelCount 个渠道这次都没有返回内容",
                        fontSize = 12.sp,
                        color = C.Muted
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "重试",
                        fontSize = 12.sp,
                        color = C.Gold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(C.Gold.copy(alpha = 0.12f))
                            .clickable { reloadTick++ }
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            } else {
                LazyVerticalStaggeredGrid(
                    columns = StaggeredGridCells.Fixed(2),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalItemSpacing = 10.dp
                ) {
                    itemsIndexed(items) { index, item ->
                        StaggerCard(item, index) {
                            when (item.kind) {
                                MediaKind.MUSIC ->
                                    onPlayMusic(items.filter { it.kind == MediaKind.MUSIC }, index)
                                MediaKind.SHORT_VIDEO -> onOpenShort()
                                else -> onOpenDetail(item)
                            }
                        }
                    }
                    // 底部状态：还在取 / 已经到底，只有真正取不到下一页时才结束
                    item {
                        Box(
                            Modifier.fillMaxWidth().padding(vertical = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                when {
                                    noMore -> "到底了"
                                    loadingMore -> "正在加载…"
                                    else -> ""
                                },
                                fontSize = 11.sp,
                                color = C.Muted2
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 瀑布流卡片：封面高度按位置错开，信息全是渠道真给的。 */
@Composable
private fun StaggerCard(item: MediaItem, index: Int, onClick: () -> Unit) {
    val ratio = remember(index) { listOf(0.72f, 1.0f, 0.82f, 1.12f, 0.92f)[index % 5] }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.035f))
            .clickable(onClick = onClick)
    ) {
        GradientCover(
            item.gradient,
            Modifier.fillMaxWidth().aspectRatio(ratio),
            corner = 0.dp,
            ring = item.kind == MediaKind.MUSIC,
            coverUrl = item.coverUrl
        ) {
            if (item.locked) {
                Text(
                    "需会员",
                    fontSize = 9.sp,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(C.Red.copy(alpha = 0.85f))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
            item.badge?.let { badge ->
                Text(
                    badge,
                    fontSize = 9.sp,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }
        Column(Modifier.padding(horizontal = 8.dp, vertical = 7.dp)) {
            Text(
                item.title,
                fontSize = 12.5.sp,
                color = C.Text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                listOfNotNull(
                    item.author.ifBlank { null },
                    item.score?.let { "$it 分" },
                    if (item.episodeCount > 0) "${item.episodeCount} 集" else null
                ).joinToString(" · ").ifBlank { item.source.name },
                fontSize = 10.sp,
                color = C.Muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(5.dp))
            SourceBadge(item.source)
        }
    }
}
