package com.sonorama.app.player

/**
 * 播放内核的最小接口。
 *
 * 音频走 [AudioEngine]，视频走 [VideoEngine]，上层（NowPlaying / 各播放页）只认这几个方法，
 * 这样「音乐页上下滑切歌」和「追剧页选集」可以共用同一套进度、续播、心跳逻辑。
 */
interface PlaybackEngine {

    val isActive: Boolean
    val positionMs: Long
    val durationMs: Long

    /** [referer] 是必需的：B 站、PPNix 的流都有防盗链，不带 Referer 直接 403。 */
    fun play(url: String, referer: String?)

    fun pause()
    fun resume()
    fun seekTo(ms: Long)

    /** 倍速；1.0 是原速。ExoPlayer 的 setPlaybackSpeed，音频视频都认。 */
    fun setSpeed(speed: Float)

    /** 音量 0..1。睡眠定时到点时用来做淡出，别在睡着的人耳边「咔」一下停。 */
    fun setVolume(volume: Float)

    fun stop()
    fun release()
}
