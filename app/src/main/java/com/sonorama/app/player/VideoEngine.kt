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

/**
 * 视频播放内核：和音频同一个 ExoPlayer 用法，只是多暴露一个 [player] 给 PlayerView 绑画面。
 *
 * 追剧页的 HLS（PPNix）和 B 站的 mp4 都走这里；
 * PlayerView 在 Compose 里用 AndroidView 绑定，[player] 为空说明还没 attach。
 */
class VideoEngine(
    context: Context,
    private val onEnded: () -> Unit,
    /** 断蓝牙 / 拔耳机 / 要点被抢时播放器自己暂停，回报上层同步状态。 */
    private val onExternalPause: () -> Unit = {}
) : PlaybackEngine {

    private val httpFactory = DefaultHttpDataSource.Factory()
        .setUserAgent(STREAM_UA)
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(8_000)
        .setReadTimeoutMs(20_000)

    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultDataSource.Factory(context, httpFactory)))
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true
        )
        .setHandleAudioBecomingNoisy(true)
        .build()
        .apply {
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) onEnded()
                }

                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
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
