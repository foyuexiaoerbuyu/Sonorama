package com.sonorama.app.player

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.exoplayer.ExoPlayer
import com.sonorama.app.core.model.MediaItem
import com.sonorama.app.core.model.MediaKind
import com.sonorama.app.core.model.SourceResult
import com.sonorama.app.data.Catalog
import com.sonorama.app.data.DownloadStore
import com.sonorama.app.data.local.Library
import com.sonorama.app.data.local.Settings
import com.sonorama.app.data.source.SourceRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class LoopMode(val label: String) {
    LIST("列表循环"),
    ONE("单曲循环"),
    SHUFFLE("随机播放")
}

/**
 * 全局播放状态。
 *
 * 音乐、短视频、影视共用一套播放态：谁在播、播到哪、下一首是谁。
 * 真实第三方源都是「先给元数据、播放时再换流」，所以这里多了一步异步 resolve；
 * 切歌 / 切集时先把上一首停掉，界面显示「正在解析音源」，拿到地址再起播，
 * 失败就把原因回显到播放页。
 */
object NowPlaying {

    /** 极少数拿不到时长时（剧集接口不给）的单集时长占位。 */
    const val DEFAULT_EPISODE_MS = 42 * 60_000L

    /** 续播落盘间隔：太频繁写盘没必要，太稀疏杀进程就丢得多。 */
    private const val SAVE_INTERVAL_MS = 2_000L

    /** 一集播完后留给用户反应的时间：到点自动接下一集，中途可取消。 */
    private const val COUNTDOWN_MS = 3_000L

    var queue by mutableStateOf<List<MediaItem>>(emptyList())
        private set
    var index by mutableStateOf(0)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    var positionMs by mutableStateOf(0L)
        private set
    var durationMs by mutableStateOf(0L)
        private set
    var loopMode by mutableStateOf(LoopMode.LIST)
    var qualityText by mutableStateOf("")

    /** 播放倍速，1.0 是原速。切集 / 切歌后会再套用一次。 */
    var playbackSpeed by mutableStateOf(1f)
        private set

    /** 清晰度（B 站 qn：80=1080P / 64=720P / 32=480P），null 表示用渠道默认档。 */
    var qualityQn by mutableStateOf<Int?>(null)
        private set

    /**
     * qualityQn 是在哪一条内容上手动选的。
     * 不记下来的话，上一部剧选的 480P 会跟着跑去短视频和别的剧里——那不是"记住"，是串台。
     */
    private var qualityQnOwner: String? = null

    /**
     * 本集播完后的连播倒计时：倒计时结束时自动播的集数，null 表示没有倒计时。
     * 这段时间用户可以直接取消，停在片尾，不硬塞下一集。
     */
    var upcomingEpisode by mutableStateOf<Int?>(null)
        private set

    /** 连播倒计时剩余毫秒。 */
    var upcomingRemainingMs by mutableStateOf(0L)
        private set

    private var countdownJob: Job? = null

    /** 片尾跳过是否已触发（每集只触发一次，否则会反复进 onTrackEnded）。 */
    private var outroSkipped = false

    /** 影视专用：当前播到第几集。音乐恒为 1。 */
    var episode by mutableStateOf(1)
        private set

    /** 正在向第三方换取流地址（B 站要先查 cid、PPNix 要先读详情页）。 */
    var isResolving by mutableStateOf(false)
        private set

    /** 取流失败的原文提示，比如「该曲目需要 QQ 音乐会员」。 */
    var streamError by mutableStateOf<String?>(null)
        private set

    /**
     * 清晰度降级的如实提示。
     * B 站未登录时请求 1080P 会被静默降成 720P，界面上如果还写 1080P 就是骗人，
     * 所以这里把「要的是几档、实际给了几档」说出来。
     */
    var qualityNotice by mutableStateOf<String?>(null)
        private set

    /** 主渠道播不了、换了别的源时这里的说明；界面如实标出来，不冒充原渠道。 */
    var sourceNote by mutableStateOf<String?>(null)
        private set

    /**
     * 睡眠定时剩余毫秒，0 表示没开。
     * 按墙钟递减（暂停也照走），到 0 淡出音量再暂停，适合听视频睡着的情况。
     */
    var sleepRemainingMs by mutableStateOf(0L)
        private set

    /** 定时选的是多少分钟（用于弹层高亮「当前」），0 表示没开。 */
    var sleepMinutes by mutableStateOf(0)
        private set

    /** 「这一集播完就停」模式：不给自动连播，播到结尾直接停。 */
    var sleepAtTrackEnd by mutableStateOf(false)
        private set

    private var sleepJob: Job? = null

    private var audio: AudioEngine? = null
    private var video: VideoEngine? = null
    private var resolveJob: Job? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Application context，给前台服务/通知用；没有它就没法在锁屏后继续播。 */
    private var appContext: Context? = null

    /** 正在运行的前台播放服务；它在，系统才不会把进程冻掉。 */
    private var service: PlaybackService? = null

    /** 上次推给通知栏的内容指纹，只有变化才刷新，避免通知每半秒闪一次。 */
    private var lastNotificationKey = ""

    /** 上次落盘的播放位置，用来做节流。 */
    private var lastSavedMs = -1L

    /**
     * 播放器是否已经报出真实总时长。
     * 影视接口常常不给单集时长，只能先拿 42 分钟占位；在拿到真实值之前，
     * 续播点只更新位置、不写时长，免得 42:00 这种假时长污染本地库。
     */
    private var durationConfirmed = false

    /** 时长是否已经被播放器确认；通知栏进度条只在确认后才画，免得先画一个假进度。 */
    val durationReady: Boolean get() = durationConfirmed

    val current: MediaItem? get() = queue.getOrNull(index)
    val hasQueue: Boolean get() = queue.isNotEmpty()
    val progress: Float
        get() = if (durationMs <= 0L) 0f else (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)

    val isFilm: Boolean
        get() = current?.let { it.kind == MediaKind.SERIES || it.kind == MediaKind.MOVIE } == true

    /** 追剧页把 PlayerView 绑到这个 player 上就能出画面。 */
    fun videoPlayer(context: Context): ExoPlayer? {
        attach(context)
        return video?.player
    }

    fun attach(context: Context) {
        appContext = context.applicationContext
        if (audio == null) {
            audio = AudioEngine(
                context.applicationContext,
                onEnded = { onTrackEnded() },
                onExternalPause = { onEnginePausedExternally() }
            )
        }
        if (video == null) {
            video = VideoEngine(
                context.applicationContext,
                onEnded = { onTrackEnded() },
                onExternalPause = { onEnginePausedExternally() }
            )
        }
        startTicker()
    }

    // ---------- 后台存活 ----------

    /**
     * 播放心跳从这里跑，不再依赖界面。
     * 以前靠 AppRoot 的 Compose LaunchedEffect 每 500ms 调 [advance]，
     * 一旦锁屏、Activity 进后台，Compose 停了 → 进度不落盘、定时不生效。
     * 现在心跳放在单例里，顺便负责拉起 / 关闭前台服务。
     */
    private var tickerStarted = false

    private fun startTicker() {
        if (tickerStarted) return
        tickerStarted = true
        scope.launch {
            while (true) {
                delay(500L)
                val playing = isPlaying
                if (playing) advance(500L)
                syncForegroundService(playing)
            }
        }
    }

    /** 暂停后通知要保留多久（ticker 每 500ms 一次，600 次 = 5 分钟）。 */
    private var pausedTicks = 0

    private fun syncForegroundService(playing: Boolean) {
        val ctx = appContext ?: return
        // 有内容就保持前台服务：暂停时通知也留着，锁屏上还能点「播放」接着听
        if (current != null && service == null) {
            PlaybackService.start(ctx)
        } else if (current == null && service != null) {
            PlaybackService.stop(ctx)
            lastNotificationKey = ""
            return
        }
        val svc = service ?: return
        if (playing) {
            pausedTicks = 0
        } else {
            pausedTicks++
            // 停了 5 分钟还没动静就收起通知，别让前台服务一直挂着耗电
            if (pausedTicks > 600) {
                pausedTicks = 0
                PlaybackService.stop(ctx)
                lastNotificationKey = ""
                return
            }
        }
        // 进度桶：每 5 秒算一次变化，通知栏进度条才会走，而不是一直停在起播那一刻
        val bucket = if (playing && durationConfirmed && durationMs > 0L) positionMs / 5_000L else 0L
        val key = "${current?.id}|$episode|$playing|$bucket"
        if (key != lastNotificationKey) {
            lastNotificationKey = key
            svc.refresh()
        }
    }

    internal fun onServiceCreated(svc: PlaybackService) {
        service = svc
        lastNotificationKey = ""
        svc.refresh()
    }

    internal fun onServiceDestroyed(svc: PlaybackService) {
        if (service === svc) service = null
    }

    /** 通知栏标题：剧集写成「剧名 · EP03」，音乐就是歌名。 */
    internal fun notificationTitle(): String {
        val item = current ?: return "声影 Sonorama"
        return if (isFilm) "${item.title} · EP${episode.toString().padStart(2, '0')}" else item.title
    }

    internal fun notificationText(): String {
        val item = current ?: return "没有正在播放的内容"
        val source = item.source.name
        val author = item.author.ifBlank { item.subtitle }
        // 作者名和渠道名经常重复（PPNix / PPNix 影视），重复就不叠一遍
        val head = when {
            author.isBlank() -> source
            source.contains(author, ignoreCase = true) -> source
            else -> "$author · $source"
        }
        return "$head · ${if (isPlaying) "播放中" else "已暂停"}"
    }

    /** 锁屏 / 车机显示的副标题（作者 · 渠道，重复的只在换行里出现一次）。 */
    internal fun sessionArtist(): String {
        val item = current ?: return ""
        val author = item.author.ifBlank { item.subtitle }
        return when {
            author.isBlank() -> item.source.name
            item.source.name.contains(author, ignoreCase = true) -> item.source.name
            else -> "$author · ${item.source.name}"
        }
    }

    // ---------- 音乐 / 短视频 ----------

    fun play(items: List<MediaItem>, startIndex: Int = 0) {
        if (items.isEmpty()) return
        persistProgress()
        Catalog.remember(items)
        queue = items
        index = startIndex.coerceIn(0, items.lastIndex)
        episode = 1
        loadCurrent(autoPlay = true)
    }

    fun playSingle(item: MediaItem) = play(listOf(item), 0)

    /** 跳到队列里的某一首（播放页上下滑切歌用），不重置队列。 */
    fun playAt(newIndex: Int) {
        if (queue.isEmpty()) return
        val target = newIndex.coerceIn(0, queue.lastIndex)
        if (target == index) return
        persistProgress()
        index = target
        episode = 1
        loadCurrent(autoPlay = true)
    }

    /**
     * 从队列里删掉一首（播放队列页用）。
     * 删的是正在播的那首，就顺位接上下一首；删到空则停下。
     */
    fun removeAt(target: Int) {
        if (queue.isEmpty() || target !in queue.indices) return
        if (queue.size == 1) {
            engineOf(current)?.pause()
            persistProgress()
            queue = emptyList()
            index = 0
            isPlaying = false
            return
        }
        val wasPlaying = isPlaying
        val playing = target == index
        val list = queue.toMutableList().also { it.removeAt(target) }
        if (playing) persistProgress()
        queue = list
        when {
            playing -> {
                index = target.coerceAtMost(list.lastIndex)
                loadCurrent(autoPlay = wasPlaying)
            }
            target < index -> index -= 1
        }
    }

    /**
     * 队列内重排（长按拖动）。正在播的那首跟着自己的位置走，
     * 所以 index 也要同步挪，否则会跳到别的歌上去。
     */
    fun moveQueueItem(from: Int, to: Int) {
        if (from !in queue.indices || to !in queue.indices || from == to) return
        val list = queue.toMutableList()
        val moving = list.removeAt(from)
        list.add(to, moving)
        val playing = queue[index]
        queue = list
        index = list.indexOfFirst { it.id == playing.id && it.title == playing.title }
            .takeIf { it >= 0 } ?: index.coerceIn(0, list.lastIndex)
    }

    /** 清空队列（播放队列页「清空」）。 */
    fun clearQueue() {
        engineOf(current)?.pause()
        persistProgress()
        queue = emptyList()
        index = 0
        isPlaying = false
    }

    // ---------- 影视 ----------
    /**
     * 播某一集的某一秒。startMs 传 -1 表示「用本地续播点」，
     * 传具体值表示从这一秒开始（比如拖动进度条后重开）。
     */
    fun playFilm(film: MediaItem, ep: Int, startMs: Long = -1L) {
        cancelUpcoming()
        persistProgress()
        Catalog.remember(film)

        val dur = if (film.durationMs > 0) film.durationMs else DEFAULT_EPISODE_MS
        val episodeNo = ep.coerceAtLeast(1)
        val saved = Library.resumeOf(film.id)?.takeIf { it.episode == episodeNo }?.positionMs ?: 0L
        var start = if (startMs >= 0L) startMs else saved
        // 没有续播点（第一次看这一集）才跳片头：已经有进度就尊重进度，不再往前推
        if (start <= 0L) {
            val intro = Settings.introSecOf(film.id) * 1000L
            if (intro > 0L) start = intro.coerceAtMost((dur - 5_000L).coerceAtLeast(0L))
        }

        queue = listOf(film.copy(durationMs = dur))
        index = 0
        episode = episodeNo
        durationMs = dur
        positionMs = start.coerceIn(0L, (dur - 1_000L).coerceAtLeast(0L))
        lastSavedMs = -1L
        outroSkipped = false
        // 这里的 dur 可能只是接口占位（42 分钟），真实时长以播放器为准
        durationConfirmed = film.durationMs > 0L

        isPlaying = true
        startStream(film, episodeNo, start)
        Library.recordPlay(film)
    }

    /**
     * 播放器自己把 playWhenReady 置了 false：断蓝牙、拔耳机、来电或别的 App 抢焦点。
     * 这里只同步状态、落盘，不再去调 engine.pause()（它已经停了，再调会陷入循环）。
     */
    internal fun onEnginePausedExternally() {
        if (!isPlaying) return
        isPlaying = false
        persistProgress()
        lastSavedMs = positionMs
        // 让通知和 MediaSession 立刻变成「已暂停」
        lastNotificationKey = ""
        service?.refresh()
    }

    /** 通知栏「关闭」用：停下来并立刻落盘，随后服务会自己收起。 */
    fun pauseFromNotification() {
        if (!isPlaying) return
        isPlaying = false
        engineOf(current)?.pause()
        persistProgress()
        lastSavedMs = positionMs
    }

    fun togglePlay() {
        val item = current ?: return
        // 倒计时期间点播放键 = 立刻接下一集（而不是在片尾原地空转）
        if (upcomingEpisode != null) {
            playUpcomingNow()
            return
        }
        if (isPlaying) {
            isPlaying = false
            engineOf(item)?.pause()
            persistProgress()
        } else {
            isPlaying = true
            val e = engineOf(item)
            if (e != null && e.isActive) e.resume() else startStream(item, episode, positionMs)
        }
    }

    fun next() {
        if (queue.isEmpty()) return
        val item = current ?: return
        if (isFilm) {
            // 影视按集推进，不是按队列
            playFilm(item.copy(durationMs = durationMs), episode + 1, 0L)
            return
        }
        val nextIndex = when (loopMode) {
            LoopMode.SHUFFLE -> queue.indices.filter { it != index }.randomOrNull() ?: index
            else -> (index + 1) % queue.size
        }
        if (nextIndex == index) loadCurrent(autoPlay = true) else playAt(nextIndex)
    }

    fun previous() {
        if (queue.isEmpty()) return
        val item = current ?: return
        if (isFilm) {
            playFilm(item.copy(durationMs = durationMs), (episode - 1).coerceAtLeast(1), 0L)
            return
        }
        val prevIndex = if (index - 1 < 0) queue.lastIndex else index - 1
        if (prevIndex == index) loadCurrent(autoPlay = true) else playAt(prevIndex)
    }

    fun seekToFraction(fraction: Float) {
        val target = (durationMs * fraction.coerceIn(0f, 1f)).toLong()
        positionMs = target
        engineOf(current)?.seekTo(target)
        persistProgress()
        lastSavedMs = target
    }

    /** 直接跳到某一秒（续播提示点「从上次位置继续」会用）。 */
    fun seekTo(ms: Long) {
        val target = ms.coerceIn(0L, durationMs.coerceAtLeast(0L))
        positionMs = target
        engineOf(current)?.seekTo(target)
        persistProgress()
        lastSavedMs = target
    }

    fun toggleLoopMode() {
        loopMode = when (loopMode) {
            LoopMode.LIST -> LoopMode.ONE
            LoopMode.ONE -> LoopMode.SHUFFLE
            LoopMode.SHUFFLE -> LoopMode.LIST
        }
    }

    /** 倍速立即生效；换流 / 换集后会重新套用。 */
    fun setSpeed(value: Float) {
        playbackSpeed = value.coerceIn(0.5f, 3f)
        engineOf(current)?.setSpeed(playbackSpeed)
    }

    /**
     * 音质设置变了：正在播的这首立刻按新档位重新换流，不用等下一首。
     * 影视不走这里（清晰度是另一个开关，见 setQuality）。
     */
    fun reloadMusicStream() {
        val item = current ?: return
        if (item.kind != MediaKind.MUSIC) return
        startStream(item, episode, positionMs)
    }

    /**
     * 换清晰度：只对支持多档位的渠道（B 站）有意义，
     * 会从当前位置重新换一次流，播放状态保持不变。
     * 影视选的档位记在这部剧名下，下次点开还是这一档。
     */
    fun setQuality(qn: Int?) {
        val item = current
        if (item != null && qualityQn == qn && qualityQnOwner == item.id) return
        qualityQn = qn
        qualityQnOwner = item?.id
        if (item != null && (item.kind == MediaKind.SERIES || item.kind == MediaKind.MOVIE) && qn != null) {
            Settings.rememberFilmQn(item.id, qn)
        }
        if (item == null) return
        startStream(item, episode, positionMs)
    }

    /** 当前实际生效的清晰度档位，界面高亮「当前」用（每部剧可能不一样）。 */
    val effectiveQn: Int?
        get() = current?.let { qnFor(it) }

    /** 连播倒计时里点「立即播放」。 */
    fun playUpcomingNow() {
        val next = upcomingEpisode ?: return
        val item = current ?: return
        playFilm(item.copy(durationMs = durationMs), next, 0L)
    }

    /** 倒计时里点「取消」：停在片尾，不自动接下一集。 */
    fun cancelUpcoming() {
        countdownJob?.cancel()
        countdownJob = null
        if (upcomingEpisode != null) {
            upcomingEpisode = null
            upcomingRemainingMs = 0L
        }
    }

    /**
     * 睡眠定时：minutes <= 0 表示取消。
     *
     * 到点不是硬切：先 2 秒把音量从 1 拉到 0 再暂停，睡着的耳朵不会被「咔」的一声弄醒。
     */
    fun setSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        sleepJob = null
        sleepAtTrackEnd = false
        if (minutes <= 0) {
            sleepRemainingMs = 0L
            sleepMinutes = 0
            engineOf(current)?.setVolume(1f)
            return
        }
        sleepMinutes = minutes
        sleepRemainingMs = minutes * 60_000L
        sleepJob = scope.launch {
            while (sleepRemainingMs > 0L) {
                delay(1_000L)
                sleepRemainingMs = (sleepRemainingMs - 1_000L).coerceAtLeast(0L)
            }
            sleepJob = null
            fadeOutAndPause()
        }
    }

    /** 「本集播完停止」：一次性的，触发后自动清掉。 */
    fun sleepUntilTrackEnd() {
        sleepJob?.cancel()
        sleepJob = null
        sleepRemainingMs = 0L
        sleepMinutes = 0
        sleepAtTrackEnd = true
    }

    fun cancelSleepTimer() {
        sleepJob?.cancel()
        sleepJob = null
        sleepRemainingMs = 0L
        sleepMinutes = 0
        sleepAtTrackEnd = false
        engineOf(current)?.setVolume(1f)
    }

    /** 定时到点：音量 10 档降到 0（约 2 秒），再暂停并落盘。 */
    private fun fadeOutAndPause() {
        val engine = engineOf(current)
        if (engine == null) {
            isPlaying = false
            return
        }
        scope.launch {
            for (step in 10 downTo 0) {
                engine.setVolume(step / 10f)
                delay(180L)
            }
            isPlaying = false
            engine.pause()
            engine.setVolume(1f)
            sleepMinutes = 0
            persistProgress()
            lastSavedMs = positionMs
        }
    }

    /** 由界面层的 500ms 心跳驱动；真实流以 ExoPlayer 的位置为准。 */
    fun advance(deltaMs: Long) {
        if (!isPlaying) return
        val item = current ?: return
        val activeEngine = engineOf(item)

        if (activeEngine != null && activeEngine.isActive) {
            positionMs = activeEngine.positionMs
            val realDur = activeEngine.durationMs
            if (realDur > 0L && (!durationConfirmed || realDur != durationMs)) {
                val changed = realDur != durationMs
                durationMs = realDur
                durationConfirmed = true
                positionMs = positionMs.coerceAtMost((realDur - 500L).coerceAtLeast(0L))
                // 时长刚从占位值变成真实值：立刻落盘，续播点里存的就是播放器真实时长
                if (changed) {
                    persistProgress()
                    lastSavedMs = positionMs
                }
            }
            if (durationMs > 0 && positionMs >= durationMs) {
                onTrackEnded()
                return
            }
        } else {
            positionMs += deltaMs
            if (durationMs > 0 && positionMs >= durationMs) {
                onTrackEnded()
                return
            }
        }

        // 跳片尾：时长确认过、用户在设置里开了，且已经走到「总时长 - 片尾」，
        // 就当这集看完了直接进连播流程，不用干等演职员表。
        if (isFilm && durationConfirmed && !outroSkipped) {
            val outro = Settings.outroSecOf(item.id) * 1000L
            if (outro > 0L && durationMs > outro + 10_000L && positionMs >= durationMs - outro) {
                outroSkipped = true
                onTrackEnded()
                return
            }
        }

        // 节流落盘：真实续播体验的关键，杀进程 / 关机也不会退回开头
        if (positionMs - lastSavedMs >= SAVE_INTERVAL_MS) {
            persistProgress()
            lastSavedMs = positionMs
        }
    }

    /** 离开播放页 / 切集 / 进后台时，把当前位置立刻写进本地库。 */
    fun flushProgress() {
        persistProgress()
        lastSavedMs = positionMs
    }

    private fun persistProgress() {
        val item = current ?: return
        if (item.kind == MediaKind.SERIES || item.kind == MediaKind.MOVIE) {
            // 还没拿到播放器真实时长时传 0，Library 会沿用旧值，不会把占位时长写进去
            Library.saveResume(item.id, episode, positionMs, if (durationConfirmed) durationMs else 0L)
        } else if (positionMs > 0L) {
            Library.saveProgress(item.id, positionMs)
        }
    }

    private fun loadCurrent(autoPlay: Boolean) {
        val item = current ?: return
        positionMs = Library.progressOf(item.id).coerceAtMost((item.durationMs - 1000L).coerceAtLeast(0L))
        durationMs = item.durationMs
        durationConfirmed = false
        lastSavedMs = -1L

        if (autoPlay) {
            isPlaying = true
            Library.recordPlay(item)
        }
        startStream(item, 1, positionMs)
    }

    // ---------- 取流 ----------

    /** 影视和短视频走视频内核，音乐走音频内核。 */
    private fun engineOf(item: MediaItem?): PlaybackEngine? = when (item?.kind) {
        MediaKind.SERIES, MediaKind.MOVIE, MediaKind.SHORT_VIDEO -> video
        MediaKind.MUSIC -> audio
        null -> null
    }

    /**
     * 统一开机流程：先停另一个内核，能直接用 playUrl 就直接播，
     * 否则异步向渠道换流，成功再起播、失败把原因留在 [streamError]。
     */
    private fun startStream(item: MediaItem, ep: Int, startMs: Long) {
        resolveJob?.cancel()
        streamError = null
        qualityNotice = null
        sourceNote = null
        val target = engineOf(item) ?: return
        val other = if (target === audio) video else audio
        if (other?.isActive == true) other.stop()

        // 先看本地缓存：有缓存就不联网，断网也能播
        val local = DownloadStore.localUri(item, ep)
        if (!local.isNullOrBlank()) {
            isResolving = false
            qualityText = "离线缓存"
            target.play(local, null)
            target.setSpeed(playbackSpeed)
            if (startMs > 0) target.seekTo(startMs)
            if (!isPlaying) target.pause()
            return
        }

        val direct = item.playUrl
        if (!direct.isNullOrBlank()) {
            isResolving = false
            // 网易云是 outer 直链，只有一档，如实标出来（不要留空让界面顶着渠道名）
            qualityText = if (item.source.id == "netease") "标准音质" else ""
            target.play(direct, SourceRegistry.refererOf(item.source.id))
            target.setSpeed(playbackSpeed)
            if (startMs > 0) target.seekTo(startMs)
            if (!isPlaying) target.pause()
            return
        }

        target.stop()
        isResolving = true
        resolveJob = scope.launch {
            // 清晰度：本页手动选过的优先（只认选在它自己身上的），影视再退回这部剧记住的档位，
            // 都没有才用设置里的默认档。短视频沿用默认档——同一个 B 站账号，档位一样会被降。
            val qn = qnFor(item)
            val result = runCatching { SourceRegistry.resolveResult(item, ep, qn) }.getOrNull()
            isResolving = false
            val url = (result as? SourceResult.Success)?.data?.url
            if (url.isNullOrBlank()) {
                // 主渠道拿不到流：音乐再试一次换源（会员曲、下架、接口抽风都能救回来一部分）
                val alt = if (item.kind == MediaKind.MUSIC) {
                    runCatching { SourceRegistry.resolveFallback(item, ep, qn) }.getOrNull()
                } else null
                if (alt != null) {
                    val (hit, info) = alt
                    qualityText = info.quality.orEmpty()
                    sourceNote = "已换源：${hit.source.name}"
                    target.play(info.url!!, SourceRegistry.refererOf(hit.source.id))
                    target.setSpeed(playbackSpeed)
                    if (startMs > 0) target.seekTo(startMs)
                    if (!isPlaying) target.pause()
                    return@launch
                }
                streamError = (result as? SourceResult.Failure)?.error?.display ?: "拿不到播放地址"
                isPlaying = false
                return@launch
            }
            qualityText = (result as? SourceResult.Success)?.data?.quality ?: ""
            // B 站会把请求的清晰度静默降档（未登录常见 1080P→720P），这里如实提一句
            if (item.source.id == "bili-video" || item.source.id == "bili-music") {
                val asked = qnLabel(qn)
                val got = qualityText
                if (asked != null && got.isNotBlank() && asked != got) {
                    qualityNotice = "要 ${asked}，B 站实际只给了 ${got}（未登录一般最高 720P）"
                }
            }
            target.play(url, SourceRegistry.refererOf(item.source.id))
            target.setSpeed(playbackSpeed)
            if (startMs > 0) target.seekTo(startMs)
            if (!isPlaying) target.pause()
        }
    }

    /** B 站 qn 档位文案，跟适配层 qnLabel 保持一致。 */
    private fun qnLabel(qn: Int?): String? = when (qn) {
        80 -> "1080P"
        64 -> "720P"
        32 -> "480P"
        16 -> "360P"
        6 -> "240P"
        else -> null
    }

    /**
     * 这一条内容该用哪个清晰度档。
     * 手动选的档只对它自己那条内容有效；影视没有手动选过就用这部剧记住的档；
     * 短视频没有记忆，用全局默认；音乐不需要（走音质档）。
     */
    private fun qnFor(item: MediaItem): Int? = when (item.kind) {
        MediaKind.SERIES, MediaKind.MOVIE ->
            qualityQn.takeIf { qualityQnOwner == item.id } ?: Settings.filmQnOf(item.id)
        MediaKind.SHORT_VIDEO -> qualityQn.takeIf { qualityQnOwner == item.id } ?: Settings.filmQn
        MediaKind.MUSIC -> null
    }

    /**
     * 本集播完 → 3 秒倒计时再接下一集。
     *
     * 不直接跳是因为一集结束往往正是用户在拿遥控/找水的时候，
     * 突然切走会让人不知道播到哪了；给 3 秒能取消，比"硬连播"更不打扰。
     */
    private fun startUpcomingCountdown(item: MediaItem, nextEpisode: Int) {
        countdownJob?.cancel()
        upcomingEpisode = nextEpisode
        upcomingRemainingMs = COUNTDOWN_MS
        isPlaying = false
        engineOf(item)?.pause()
        positionMs = durationMs
        persistProgress()
        lastSavedMs = positionMs
        countdownJob = scope.launch {
            while (upcomingRemainingMs > 0L) {
                delay(100L)
                upcomingRemainingMs = (upcomingRemainingMs - 100L).coerceAtLeast(0L)
            }
            val target = upcomingEpisode
            upcomingEpisode = null
            upcomingRemainingMs = 0L
            countdownJob = null
            if (target != null) {
                val film = current ?: return@launch
                playFilm(film.copy(durationMs = durationMs), target, 0L)
            }
        }
    }

    private fun onTrackEnded() {
        val item = current
        // 睡眠定时的「本集播完停止」：停在片尾，不自动连播下一集
        if (sleepAtTrackEnd) {
            sleepAtTrackEnd = false
            isPlaying = false
            engineOf(item)?.pause()
            persistProgress()
            return
        }
        if (isFilm && item != null) {
            // 这一集看完：清掉本集续播点，还有下一集就倒计时接上
            Library.clearResume(item.id)
            if (episode < item.episodeCount) {
                startUpcomingCountdown(item, episode + 1)
            } else {
                isPlaying = false
                positionMs = durationMs
            }
            return
        }
        if (loopMode == LoopMode.ONE) {
            positionMs = 0L
            engineOf(item)?.seekTo(0L)
        } else {
            next()
        }
    }
}
