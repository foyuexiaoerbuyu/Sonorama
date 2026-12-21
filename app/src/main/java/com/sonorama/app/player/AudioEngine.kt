package com.sonorama.app.player

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory

/** 与渠道适配层保持一致，部分源（B 站等）不认空 UA。 */
internal const val STREAM_UA =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"

/**
 * 真实播放内核（ExoPlayer，音频）。
 *
 * 支持 https 直链、mp3/m4a、HLS(m3u8)，并按渠道附加 Referer / UA 请求头。
 */
class AudioEngine(
    context: Context,
    private val onEnded: () -> Unit,
    /** 播放器自己按下的暂停（断蓝牙 / 拔耳机 / 被别的 App 抢走音频焦点），要回报给上层。 */
    private val onExternalPause: () -> Unit = {}
) : PlaybackEngine {

    private val httpFactory = DefaultHttpDataSource.Factory()
        .setUserAgent(STREAM_UA)
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(8_000)
        .setReadTimeoutMs(15_000)

    private val player: ExoPlayer = ExoPlayer.Builder(context)
        .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, httpFactory)))
        // 交给 ExoPlayer 处理音频焦点：来电 / 别的 App 抢焦点时自动让路，锁屏也不会被静默压掉
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            true
        )
        // 拔耳机自动暂停
        .setHandleAudioBecomingNoisy(true)
        .build()
        .apply {
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) onEnded()
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                    // 断蓝牙 / 拔耳机 / 来电抢焦点时，ExoPlayer 会自己把 playWhenReady 置 false。
                    // 这时上层还以为是「播放中」，进度条和通知都是错的，必须回报。
                    if (!playWhenReady && reason != Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) {
                        onExternalPause()
                    }
                }
            })
        }

    override val isActive: Boolean get() = player.mediaItemCount > 0

    override val positionMs: Long get() = player.currentPosition.coerceAtLeast(0L)

    override val durationMs: Long get() = player.duration.let { if (it > 0) it else 0L }

    override fun play(url: String, referer: String?) {
        applyHeaders(referer)
        // 熄屏后网络下载还要继续，唤醒锁由前台服务持有，这里让 player 也保持网络唤醒
        player.setWakeMode(C.WAKE_MODE_NETWORK)
        player.setMediaItem(ExoMediaItem.fromUri(url))
        player.prepare()
        player.playWhenReady = true
    }

    override fun pause() {
        player.playWhenReady = false
    }

    override fun resume() {
        player.playWhenReady = true
    }

    override fun seekTo(ms: Long) {
        player.seekTo(ms)
    }

    override fun setSpeed(speed: Float) {
        player.setPlaybackSpeed(speed)
    }

    override fun setVolume(volume: Float) {
        player.volume = volume.coerceIn(0f, 1f)
    }

    override fun stop() {
        player.stop()
        player.clearMediaItems()
    }

    override fun release() {
        player.release()
    }

    private fun applyHeaders(referer: String?) {
        val headers = mutableMapOf<String, String>()
        headers["User-Agent"] = STREAM_UA
        referer?.let { headers["Referer"] = it }
        httpFactory.setDefaultRequestProperties(headers)
    }
}
