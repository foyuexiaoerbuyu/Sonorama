# 声影 Sonorama

影音一体客户端：音乐 + 短视频 + 电影 + 追剧，**无自建后端**，客户端直连第三方开放接口，在 App 内做数据适配。

- 包名：`com.sonorama.app`
- 技术栈：Kotlin + Jetpack Compose（Material3）+ Media3/ExoPlayer + OkHttp + kotlinx.serialization
- 版本：AGP 8.2.2 / Kotlin 1.9.24 / Compose BOM 2024.06.00 / compileSdk 34 / minSdk 26
- 开源协议：[MIT License](LICENSE)

## 界面截图

> 真机实拍（一加 MT2110 / Android 14），全部为真实渠道返回的内容，无演示数据。截图存放在 [`pic/`](pic)。

| | | |
|:---:|:---:|:---:|
| <img src="pic/01-home.png" width="240"><br>首页 · 为你推荐 | <img src="pic/02-browse-music.png" width="240"><br>音乐页 · 分类瀑布流 | <img src="pic/03-browse-film.png" width="240"><br>长视频页 · 剧集 |
| <img src="pic/04-browse-short.png" width="240"><br>短视频页 · 推荐 | <img src="pic/10-short-video.png" width="240"><br>短视频播放 · 上滑切换 | <img src="pic/09-video-player.png" width="240"><br>影视播放 · 自动连播 |
| <img src="pic/08-detail.png" width="240"><br>影视详情 · 续播与选集 | <img src="pic/07-search.png" width="240"><br>多源聚合搜索 | <img src="pic/05-player.png" width="240"><br>音乐播放 · 整页上下滑切歌 |
| <img src="pic/06-lyric.png" width="240"><br>逐行歌词 | <img src="pic/11-mine.png" width="240"><br>我的 · 本地库 | <img src="pic/12-settings.png" width="240"><br>设置 · 音质与清晰度 |

## 构建

> 需要 JDK 17 与 Android SDK（compileSdk 34），`local.properties` 里写好 `sdk.dir`。

```powershell
$env:JAVA_HOME='<你的 JDK 17 目录>'
$env:Path="$env:JAVA_HOME\bin;$env:Path"
.\gradlew.bat assembleDebug
```

产物：`app/build/outputs/apk/debug/app-debug.apk`

安装：`adb install -r app/build/outputs/apk/debug/app-debug.apk`

## 目录结构

```
app/src/main/java/com/sonorama/app/
├── core/model/          # 统一数据模型：MediaItem / MediaKind / SourceInfo / Channel / AppError / AggregateResult
├── data/
│   ├── source/          # 渠道适配层：MediaSourceAdapter 接口、SourceRegistry 注册表
│   │   └── real/        # 真实渠道实现（见下节）
│   ├── Catalog.kt       # 进程内内容缓存：详情页/追剧页/继续观看靠它回查
│   ├── MediaAggregator.kt   # 多渠并发聚合：超时丢弃、去重、排序
│   └── local/Library.kt     # 本地库：收藏 / 历史 / 追剧 / 播放进度（SharedPreferences + JSON）
├── player/
│   ├── PlaybackEngine.kt / AudioEngine.kt / VideoEngine.kt   # 音乐与视频两个 ExoPlayer 内核
│   └── NowPlaying.kt    # 全局播放态：队列、进度、循环模式、异步取流
└── ui/
    ├── theme/           # 色板与字体
    ├── components/      # GradientCover / RemoteImage / SourceBadge / MiniPlayer / BottomTabs
    ├── nav/             # Route + Navigator 手写导航栈
    ├── screens/         # 9 个页面
    └── AppRoot.kt       # 根组件：状态装配、返回键、页面分发
```

## 真实渠道（当前全部内容都来自这 5 个源）

| id | 渠道 | 类型 | 关键接口 |
|---|---|---|---|
| `netease` | 网易云音乐 | 音乐 | `music.163.com/api/search/get/web` + `song/detail`；只保留 `fee==0/8` 的免费曲；播放走 `song/media/outer/url?id=.mp3`，起播前用 HEAD 复核一次 |
| `qqmusic` | QQ音乐 | 音乐 | 搜索 `u.y.qq.com/cgi-bin/musicu.fcg`（`DoSearchForQQMusicMobile`，列表在 `req_0.data.body.item_song`）；取流同一入口的 `music.vkey.GetVkey/UrlGetVkey`，`purl` 为空即会员曲 |
| `bili-music` | B站音乐 | 音乐 | 搜索/榜单用 B站 web 接口，播放取 `dash.audio` 里带宽最大的一条（纯音频） |
| `bili-video` | B站视频 | 短视频 | 全站排行 `ranking/v2?rid=0`，播放取 `playurl?fnval=1` 的 `durl[0].url`（音画合一） |
| `ppnix` | PPNix 影视 | 电影 / 剧集 | 站方只有 HTML，正则解析列表、详情与 `m3u8 = [...]` 集数；播放走本机解密代理 |

要点：

- **风控**：B站搜索会 412，`Remote` 里带全局内存 CookieJar + 首次预热 `bilibili.com` 拿游客 Cookie + 412 重试；同词 15 秒搜索缓存，避免音乐/视频两个适配器重复打。所有 B站 流都必须带 `Referer: https://www.bilibili.com/`。
- **免费优先**：网易云按 `fee` 直接过滤会员曲；QQ 的 `pay_play==1` 只标「会员」徽章不过滤——匿名 vkey 常仍可取到流，播放时以 vkey 结果为准，取不到就提示「该曲目需要 QQ 音乐会员」。
- **热更新开关**：渠道开关落盘在 `sonorama_sources`，重启后保留；关掉的渠道不参与聚合，也不影响其它渠道。
- **无后端的内容缓存**：`Catalog` 是进程内 `ConcurrentHashMap`，搜索/feed 结果都 remember 进去，详情页、追剧页、「继续观看」都从它回查——所以离开页面不会丢详情。

### PPNix 的 HLS 解密代理

站方分片是 AES-128 加密的 IPFS 资源，而且 `/info/m3u8/key` 返回的是 **32 字节十六进制字符串**，播放器按 16 字节二进制 key 解会失败（ExoPlayer 报 `Cannot find sync byte`）。实测真正密钥 = 该字符串**前 16 个字符的 ASCII 值**，AES-128-CBC + 零 IV。

所以 App 内起了一个迷你 HTTP 代理（`PpnixProxy`，`127.0.0.1` 随机端口，6 线程池）：

- `GET /live.m3u8?u=<base64url>` → 下载原始 playlist，删掉 `EXT-X-KEY` 行，分片改写成 `/seg.ts?iv=..&u=..`
- `GET /seg.ts?...` → 代理下载分片、AES 解密、返回 `video/mp2t`（LRU 缓存 12 片）
- 路径必须带 `.m3u8` / `.ts` 后缀，否则 ExoPlayer 会当作 progressive 处理并报 `No suitable media source factory`。


## 数据流

```
界面 → MediaAggregator.search/feed(kind)
        ├─ 并发调用各已启用渠道 adapter.search(...)
        ├─ 单渠道 6s 超时 → 丢弃该渠道结果，不影响其它渠道
        ├─ 各渠道返回原始数据 → 各自 mapper 转成统一的 MediaItem，并 Catalog.remember
        └─ 去重（dedupeKey）+ 按类型/相关度排序 → AggregateResult(items, channelStats, elapsedMs)
```

`AggregateResult.channelStats` 就是搜索页「已聚合 5/5 个渠道 · 94 条结果 · 1223ms」那行文案的来源。点搜索结果里的歌，会把**整套筛选后的音乐列表**塞进播放队列（不是只播一首），播放页才能整页上下滑切歌。

## 播放页：整页上下滑切歌

`PlayerScreen` 用 `VerticalPager` 把整个播放页做成可翻的页面（不是只滑封面）：

- 上滑 = 下一首，下滑 = 上一首；封面、歌名、歌词、进度条、控制键都在页面里，跟着一起滑动。
- 只有返回按钮、右上角「2 / 8」和右侧竖排页码点是固定层。
- 双向同步：手滑停稳（`pagerState.settledPage`）→ `NowPlaying.playAt(page)`；点上一首/下一首或播完自动切歌（`NowPlaying.index` 变化）→ `pagerState.animateScrollToPage`。两边都用页号比对，不会互相触发死循环。
- 非当前页只是同一套布局的暗色版本，控件禁用（`enabled = active`），不会误点到别的歌。
- 播到一首歌的续播点时，进度条会从上次位置起播（`Library.progressOf`）。

## 续播进度是怎么算的

影视的续播点是一条 `ResumePoint(itemId, episode, positionMs, durationMs, updatedAt)`，存在本地库的 `resume` 表里，一部剧只保留最新一条 —— 所以「继续观看」里一部剧只出现一张卡，指向你最后看的那一集。

- **写入时机**：播放中每 2 秒落一次盘（`NowPlaying.advance` 里做节流）；暂停、拖动进度条、切集、退出播放页（`DisposableEffect.onDispose`）都会立刻写。
- **不记的情况**：看到 3 秒以内不记，避免点开就多一条 0% 的卡；离结尾 8 秒内视为看完，直接清掉该条，卡片消失。
- **读取时机**：进播放页时 `playFilm(film, ep)` 用同一集的续播点作为起播位置；详情页顶部显示「上次看到 EP03 27:43，还剩 14:02」；首页卡片显示「第 3 集 · 看到 27:57」+ 真实进度条，点卡片直接跳到那一集的续播点，不用再点详情页。
- **音乐**：走 `progress` 表的毫秒数，逻辑相同但不分集。

换集时用 `Navigator.replaceTop` 替换栈顶，返回键仍然是回到详情页，不会越点越深。

## 接入一个真实渠道（三步）

1. **写适配器**：实现 `MediaSourceAdapter`。最省事的做法是照抄 `data/source/real/` 里任意一个，比如 `NeteaseSource.kt`——它们都只用 `Remote.get/postJson/head` 这几个方法，不引入新依赖。

```kotlin
val cfg = SourceConfig(
    id = "my-channel",
    displayName = "某平台",
    baseUrl = "https://api.example.com",
    searchPath = "/v1/search?kw={keyword}&limit={limit}",
    headers = mapOf("Authorization" to "Bearer <token>")
)
SourceRegistry.register(HttpJsonSourceAdapter(cfg, StandardJsonMapper()))
```

2. **改 mapper**：`StandardJsonMapper` 认的是 `{ items:[{id,title,subtitle,cover,playUrl,durationMs,kind,author}] }` 这种结构；真实接口字段不同就在这里做字段映射，同时把 `kind` 转成 `MediaKind`（MUSIC / SHORT_VIDEO / FILM / SERIES）。
3. **错误归一化**：`HttpJsonSourceAdapter` 已把 401→`AuthExpired`、429→`Throttled`、超时→`Timeout` 统一成 `AppError`，渠道管理页的状态灯直接读这个结果，不需要额外错误处理。

## 无后端带来的必然约束

- 密钥在客户端：即使放 `EncryptedSharedPreferences`，root 设备仍可提取，别用高价值凭证。
- 接口限流只能靠客户端退避 + 渠道级降级，`SourceRegistry` 的开关就是手动降级入口。
- 接口字段随时可能变，改字段映射要发版 → mapper 尽量做成「字段缺失就降级」而不是抛异常。
- 播放地址多为短时效 token，`PlaybackInfo` 里的 url 过期后需重新 resolve，建议播放失败时自动重取一次。

## 演示数据

`data/source/DemoSources.kt` 里的 16 条演示内容已不再注册，仅当所有真实渠道都挂掉时留作字段参考。真实渠道全部关闭时，首页会空，这是预期行为。

## 免责声明与许可

- 本项目以 [MIT License](LICENSE) 开源：可自由使用、修改、分发，软件按「现状」提供，不附带任何明示或暗示的担保，作者不对使用本软件产生的任何后果承担责任。
- App 不提供任何内容存储，所有音乐、视频、封面与文本均来自网易云音乐、QQ音乐、哔哩哔哩、PPNix 等第三方公开接口，版权归原平台及权利人所有；本项目仅作个人学习与技术交流之用，请勿用于商业用途。
- 第三方接口可能随时变更或失效，由此导致的功能不可用不属于本项目责任范围。