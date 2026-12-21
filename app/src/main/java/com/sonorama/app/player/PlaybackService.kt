package com.sonorama.app.player

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.sonorama.app.MainActivity
import com.sonorama.app.R

/**
 * 前台播放服务：锁屏 / 后台续播的唯一保障。
 *
 * 没有它的时候，进程在后台几分钟就会被系统判定为空闲冻住，音频直接断。
 * 有了 foregroundServiceType=mediaPlayback 的前台服务 + PARTIAL_WAKE_LOCK，
 * 进程拿到前台优先级，CPU 也不会在熄屏后睡着，定时停止才能真的跑满 45 分钟。
 *
 * 播放内核仍然在 [NowPlaying] 里（同一个进程），这个服务只负责：
 * 一条常驻通知、一把唤醒锁、以及通知上的播放 / 暂停 / 关闭按钮。
 */
class PlaybackService : Service() {

    companion object {
        private const val CHANNEL_ID = "sonorama_playback"
        private const val CHANNEL_NAME = "后台播放"
        private const val NOTI_ID = 1001
        const val ACTION_PLAY_PAUSE = "com.sonorama.app.action.PLAY_PAUSE"
        const val ACTION_PREV = "com.sonorama.app.action.PREV"
        const val ACTION_NEXT = "com.sonorama.app.action.NEXT"
        const val ACTION_STOP = "com.sonorama.app.action.STOP"

        /** 只在这两种情况下才会失败：系统禁止后台启动 FGS，权限没声明。 */
        fun start(context: Context) {
            runCatching {
                val intent = Intent(context, PlaybackService::class.java)
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, PlaybackService::class.java)) }
        }
    }

    private var wakeLock: PowerManager.WakeLock? = null

    /**
     * 系统 MediaSession：蓝牙耳机 / 车机的上一曲、下一曲、播放暂停、进度都靠它。
     *
     * 用平台自带的 android.media.session.MediaSession（不用再引 androidx.media 依赖），
     * 只要服务活着且会话 isActive，AVRCP 的按键就会直接回调到这里，
     * 车机（蓝牙 AVRCP）和锁屏媒体控件读的也是它。
     */
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
        acquireWakeLock()
        createSession()
        NowPlaying.onServiceCreated(this)
    }

    private fun createSession() {
        if (session != null) return
        val s = MediaSession(this, "sonorama")
        s.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS)
        s.setCallback(object : MediaSession.Callback() {
            override fun onPlay() {
                if (!NowPlaying.isPlaying) NowPlaying.togglePlay()
                refresh()
            }

            override fun onPause() {
                if (NowPlaying.isPlaying) NowPlaying.togglePlay()
                refresh()
            }

            // 影视会自动按「上一集 / 下一集」走，判断在 NowPlaying 里做
            override fun onSkipToNext() {
                NowPlaying.next()
                refresh()
            }

            override fun onSkipToPrevious() {
                NowPlaying.previous()
                refresh()
            }

            override fun onSeekTo(pos: Long) {
                NowPlaying.seekTo(pos)
                refresh()
            }

            override fun onStop() {
                NowPlaying.pauseFromNotification()
                stopSelf()
            }
        })
        s.isActive = true
        session = s
    }

    /** 把当前在播什么、播到哪推给系统（锁屏 / 车机会显示并支持拖进度）。 */
    private fun updateSession() {
        val s = session ?: return
        val item = NowPlaying.current
        if (item == null) {
            s.isActive = false
            return
        }
        s.isActive = true
        val duration = if (NowPlaying.durationReady) NowPlaying.durationMs else 0L
        s.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, NowPlaying.notificationTitle())
                .putString(MediaMetadata.METADATA_KEY_ARTIST, NowPlaying.sessionArtist())
                .putLong(MediaMetadata.METADATA_KEY_DURATION, duration)
                .build()
        )
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or
            PlaybackState.ACTION_SEEK_TO or
            PlaybackState.ACTION_STOP
        s.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(
                    if (NowPlaying.isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                    NowPlaying.positionMs,
                    if (NowPlaying.isPlaying) 1f else 0f
                )
                .build()
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> NowPlaying.togglePlay()
            // 音乐 = 上一首 / 下一首；影视 = 上一集 / 下一集（NowPlaying 内部按 isFilm 分流）
            ACTION_PREV -> NowPlaying.previous()
            ACTION_NEXT -> NowPlaying.next()
            ACTION_STOP -> {
                NowPlaying.pauseFromNotification()
                stopSelf()
                return START_NOT_STICKY
            }
        }
        pushForeground()
        return START_STICKY
    }

    /** 内容变了（切集 / 播放暂停）时由 [NowPlaying] 调过来刷新。 */
    fun refresh() {
        if (NowPlaying.current == null) return
        pushForeground()
    }

    private fun pushForeground() {
        updateSession()
        val notification = buildNotification()
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceCompat.startForeground(
                    this,
                    NOTI_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTI_ID, notification)
            }
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val film = NowPlaying.isFilm
        val prevLabel = if (film) "上一集" else "上一首"
        val nextLabel = if (film) "下一集" else "下一首"

        // 用平台 Notification.Builder + MediaStyle：锁屏和车机才会把它当媒体通知，
        // 并且能把按钮直接放进折叠态（setShowActionsInCompactView）。
        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(NowPlaying.notificationTitle())
            .setContentText(NowPlaying.notificationText())
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .addAction(action(android.R.drawable.ic_media_previous, prevLabel, ACTION_PREV))
            .addAction(
                action(
                    if (NowPlaying.isPlaying) android.R.drawable.ic_media_pause
                    else android.R.drawable.ic_media_play,
                    if (NowPlaying.isPlaying) "暂停" else "播放",
                    ACTION_PLAY_PAUSE
                )
            )
            .addAction(action(android.R.drawable.ic_media_next, nextLabel, ACTION_NEXT))

        // 进度条：只有拿到播放器真实时长才画，避免出现一个假的满格/空格
        val duration = NowPlaying.durationMs
        if (NowPlaying.durationReady && duration > 0L) {
            val permille = (NowPlaying.positionMs * 1000 / duration).toInt().coerceIn(0, 1000)
            builder.setProgress(1000, permille, false)
            builder.setSubText("${clock(NowPlaying.positionMs)} / ${clock(duration)}")
        } else {
            builder.setProgress(0, 0, false)
        }

        session?.let { s ->
            builder.setStyle(
                Notification.MediaStyle()
                    .setMediaSession(s.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
        }

        return builder.build()
    }

    /** 平台 Notification.Action 需要 Icon，包一层省点重复代码。 */
    private fun action(iconRes: Int, title: String, actionName: String): Notification.Action =
        Notification.Action.Builder(
            Icon.createWithResource(this, iconRes),
            title,
            PendingIntent.getService(
                this,
                actionName.hashCode(),
                Intent(this, PlaybackService::class.java).setAction(actionName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        ).build()

    private fun clock(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "锁屏 / 后台继续播放时显示的常驻通知"
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(PowerManager::class.java) ?: return
        val lock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sonorama:playback")
        lock.setReferenceCounted(false)
        // 兜底 8 小时：正常由 stopService 释放，异常退出也不会永久占着锁
        lock.acquire(8 * 60 * 60 * 1000L)
        wakeLock = lock
    }

    override fun onDestroy() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        wakeLock = null
        runCatching { session?.isActive = false; session?.release() }
        session = null
        NowPlaying.onServiceDestroyed(this)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
