package com.sonorama.app.data.local

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * 取流音质档。这不是界面摆设：设置之后会真的改变向渠道请求的流。
 *
 *  - QQ 音乐：换 filename（M500 / M800 / F000），会员曲拿不到高码率会自动降级；
 *  - B 站音乐：在 dash.audio 里按 id 选 64k / 132k / 192k 那一条；
 *  - 网易云：免费曲只有 outer 接口那一档，选了也还是标准，界面会如实标出来。
 */
enum class AudioQuality(val key: String, val label: String, val note: String) {
    AUTO("auto", "自动", "按渠道最高可用取流"),
    STANDARD("standard", "标准", "128k 左右，最省流量"),
    HIGH("high", "较高", "320k，会员曲会自动降级"),
    LOSSLESS("lossless", "无损", "FLAC，拿不到就逐级降档");

    companion object {
        fun of(key: String?): AudioQuality = entries.firstOrNull { it.key == key } ?: AUTO
    }
}

/** 影视默认清晰度（B 站 qn）。PPNix 是单码率，不受影响。 */
enum class FilmQuality(val qn: Int, val label: String) {
    Q1080(80, "1080P"),
    Q720(64, "720P"),
    Q480(32, "480P"),
    Q360(16, "360P");

    companion object {
        fun of(qn: Int): FilmQuality = entries.firstOrNull { it.qn == qn } ?: Q720
        fun labelOf(qn: Int): String = of(qn).label
    }
}

/**
 * 本机设置（纯本地，不上云，也不跟账号绑）。
 * 用 Compose 的 mutableStateOf 存，改完界面立即响应。
 *
 * 影视这三项都是「全局默认 + 每部剧各自记一份」：
 *  - 默认清晰度：新剧按这里来，某部剧在播放页手动选过就记在那部剧名下；
 *  - 跳过片头 / 片尾：默认秒数，某部剧单独调过就按那部剧的来（0 表示不跳）。
 */
object Settings {

    private const val PREFS = "sonorama_settings"
    private const val K_AUDIO = "audio_quality"
    private const val K_FILM_QN = "film_qn"
    private const val K_FILM_QN_MAP = "film_qn_map"
    private const val K_SKIP_INTRO = "skip_intro_sec"
    private const val K_SKIP_OUTRO = "skip_outro_sec"
    private const val K_FILM_SKIP_MAP = "film_skip_map"
    private const val K_RECENT_SEARCH = "recent_search"

    /** 片头/片尾可选秒数；0 = 不跳。 */
    val SKIP_CHOICES = listOf(0, 30, 60, 90, 120, 180)

    private var prefs: SharedPreferences? = null
    private val json = Json { ignoreUnknownKeys = true }
    private val intMap = MapSerializer(String.serializer(), Int.serializer())
    private val pairMap = MapSerializer(String.serializer(), ListSerializer(Int.serializer()))
    private val stringList = ListSerializer(String.serializer())

    /** 每部剧自己记的清晰度：剧 id → qn。 */
    private var filmQnMap: Map<String, Int> = emptyMap()

    /** 每部剧自己记的跳过秒数：剧 id → [片头, 片尾]。 */
    private var filmSkipMap: Map<String, List<Int>> = emptyMap()

    var audioQuality by mutableStateOf(AudioQuality.AUTO)
        private set

    var filmQn by mutableStateOf(FilmQuality.Q720.qn)
        private set

    var skipIntroSec by mutableStateOf(0)
        private set

    var skipOutroSec by mutableStateOf(0)
        private set

    /** 本机搜索历史：最近 10 条，只在真的点开某条结果时才记，不做「猜你想搜」。 */
    var recentSearches by mutableStateOf<List<String>>(emptyList())
        private set

    fun init(context: Context) {
        if (prefs != null) return
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        audioQuality = AudioQuality.of(p.getString(K_AUDIO, null))
        filmQn = FilmQuality.of(p.getInt(K_FILM_QN, FilmQuality.Q720.qn)).qn
        skipIntroSec = p.getInt(K_SKIP_INTRO, 0).coerceIn(0, 600)
        skipOutroSec = p.getInt(K_SKIP_OUTRO, 0).coerceIn(0, 600)
        filmQnMap = runCatching {
            p.getString(K_FILM_QN_MAP, null)?.let { json.decodeFromString(intMap, it) }
        }.getOrNull().orEmpty()
        filmSkipMap = runCatching {
            p.getString(K_FILM_SKIP_MAP, null)?.let { json.decodeFromString(pairMap, it) }
        }.getOrNull().orEmpty()
        recentSearches = runCatching {
            p.getString(K_RECENT_SEARCH, null)?.let { json.decodeFromString(stringList, it) }
        }.getOrNull().orEmpty()
    }

    // ---------- 搜索历史 ----------

    fun rememberSearch(query: String) {
        val key = query.trim()
        if (key.isEmpty()) return
        recentSearches = (listOf(key) + recentSearches.filterNot { it.equals(key, ignoreCase = true) })
            .take(10)
        persistMap(K_RECENT_SEARCH, json.encodeToString(stringList, recentSearches))
    }

    fun forgetSearch(query: String) {
        recentSearches = recentSearches.filterNot { it == query }
        persistMap(K_RECENT_SEARCH, json.encodeToString(stringList, recentSearches))
    }

    fun clearSearches() {
        recentSearches = emptyList()
        persistMap(K_RECENT_SEARCH, json.encodeToString(stringList, recentSearches))
    }

    fun chooseAudioQuality(value: AudioQuality) {
        audioQuality = value
        prefs?.edit()?.putString(K_AUDIO, value.key)?.apply()
    }

    fun chooseFilmQuality(qn: Int) {
        val q = FilmQuality.of(qn).qn
        filmQn = q
        prefs?.edit()?.putInt(K_FILM_QN, q)?.apply()
    }

    val filmQualityLabel: String get() = FilmQuality.labelOf(filmQn)

    // ---------- 每部剧的清晰度 ----------

    /** 这部剧该用哪一档：自己记过就用自己的，没记过就按全局默认。 */
    fun filmQnOf(filmId: String): Int = filmQnMap[filmId] ?: filmQn

    /** 播放页手动选了档位：记在这部剧名下，下次点开还是这一档。 */
    fun rememberFilmQn(filmId: String, qn: Int) {
        val q = FilmQuality.of(qn).qn
        if (q == filmQn) {
            // 和全局默认一致就不单独记，免得以后改默认值时这部不跟着变
            if (filmQnMap.containsKey(filmId)) {
                filmQnMap = filmQnMap - filmId
                persistMap(K_FILM_QN_MAP, json.encodeToString(intMap, filmQnMap))
            }
            return
        }
        filmQnMap = filmQnMap + (filmId to q)
        persistMap(K_FILM_QN_MAP, json.encodeToString(intMap, filmQnMap))
    }

    // ---------- 跳过片头 / 片尾 ----------

    fun chooseSkipDefaults(introSec: Int, outroSec: Int) {
        skipIntroSec = introSec.coerceIn(0, 600)
        skipOutroSec = outroSec.coerceIn(0, 600)
        prefs?.edit()
            ?.putInt(K_SKIP_INTRO, skipIntroSec)
            ?.putInt(K_SKIP_OUTRO, skipOutroSec)
            ?.apply()
    }

    fun introSecOf(filmId: String): Int = filmSkipMap[filmId]?.getOrNull(0) ?: skipIntroSec

    fun outroSecOf(filmId: String): Int = filmSkipMap[filmId]?.getOrNull(1) ?: skipOutroSec

    /** 这部剧是不是单独调过（界面要如实标「本剧」还是「跟随默认」）。 */
    fun hasFilmSkip(filmId: String): Boolean = filmSkipMap.containsKey(filmId)

    /** 有多少部剧单独调过跳过秒数，设置页如实显示。 */
    val filmTunedCount: Int get() = filmSkipMap.size

    /** 单独给某部剧设跳过秒数；与全局默认一致就删掉，重新跟随默认。 */
    fun setFilmSkip(filmId: String, introSec: Int, outroSec: Int) {
        val i = introSec.coerceIn(0, 600)
        val o = outroSec.coerceIn(0, 600)
        filmSkipMap = if (i == skipIntroSec && o == skipOutroSec) {
            filmSkipMap - filmId
        } else {
            filmSkipMap + (filmId to listOf(i, o))
        }
        persistMap(K_FILM_SKIP_MAP, json.encodeToString(pairMap, filmSkipMap))
    }

    private fun persistMap(key: String, value: String) {
        prefs?.edit()?.putString(key, value)?.apply()
    }
}
