package com.sonorama.app.core.model

/** 一个字（或一小段）在句内的起止时间，逐字歌词用。 */
data class LyricWord(
    val timeMs: Long,
    val durationMs: Long,
    val text: String
)

/** 一句歌词：时间点 + 原文 +（可选的）译文 +（可选的）逐字时间。 */
data class LyricLine(
    val timeMs: Long,
    val text: String,
    val trans: String = "",
    /** 空表示渠道只给了逐行时间，界面就按整行高亮。 */
    val words: List<LyricWord> = emptyList()
) {
    val karaoke: Boolean get() = words.isNotEmpty()
}

/**
 * 一首歌的歌词。
 * 渠道给的原始格式各不相同（网易云是 LRC 文本、QQ 音乐是 base64 的 LRC），
 * 适配层统一解析成按时间排序的 [lines]，UI 只跟这个结构打交道。
 */
data class Lyric(
    val lines: List<LyricLine>,
    /** 哪条渠道给的，界面上如实标注。 */
    val provider: String,
    /** 只有纯文本、没有时间轴时置 false，界面退化成静态滚动。 */
    val timed: Boolean = true
) {
    val isEmpty: Boolean get() = lines.isEmpty()

    /** 有没有字级时间戳（逐字歌词）。没有就是逐行，界面不假装逐字。 */
    val hasWordTiming: Boolean get() = lines.any { it.karaoke }
}

/** 把 LRC 文本解析成歌词行：`[00:12.34]歌词`，支持一行多个时间标签。 */
object LrcParser {

    private val TAG = Regex("""\[(\d{1,2}):(\d{1,2})(?:[.:](\d{1,3}))?]""")

    fun parse(raw: String, trans: String? = null): List<LyricLine> {
        val transMap = if (trans.isNullOrBlank()) emptyMap() else parseLines(trans).associate { it.timeMs to it.text }
        val lines = parseLines(raw)
            .map { line ->
                val t = transMap.entries.minByOrNull { kotlin.math.abs(it.key - line.timeMs) }
                    ?.takeIf { kotlin.math.abs(it.key - line.timeMs) <= 400L }?.value.orEmpty()
                line.copy(trans = t)
            }
        return lines.distinctBy { it.timeMs }.sortedBy { it.timeMs }
    }

    private fun parseLines(raw: String): List<LyricLine> {
        val out = mutableListOf<LyricLine>()
        raw.lineSequence().forEach { line ->
            val tags = TAG.findAll(line).toList()
            if (tags.isEmpty()) return@forEach
            val text = line.substring(tags.last().range.last + 1).trim()
            if (text.isEmpty()) return@forEach
            tags.forEach { tag ->
                val m = tag.groupValues
                val min = m[1].toLongOrNull() ?: 0L
                val sec = m[2].toLongOrNull() ?: 0L
                val fracRaw = m[3]
                val fracMs = when (fracRaw.length) {
                    0 -> 0L
                    1 -> fracRaw.toLong() * 100
                    2 -> fracRaw.toLong() * 10
                    else -> fracRaw.take(3).toLong()
                }
                out.add(LyricLine(timeMs = min * 60_000L + sec * 1_000L + fracMs, text = text))
            }
        }
        return out
    }
}

/**
 * 逐字歌词解析（QRC / YRC 两种写法都吃）。
 *
 * 行头是 `[起,长]`（毫秒），行内每个字带自己的起止：
 *   QQ QRC：`字(12340,300)字(12640,400)`
 *   网易云 YRC：`(12340,300,0)字(12640,400,0)字`
 * 解析不出来就当没有字级时间，绝不拿行时间平均分配编一份「假逐字」。
 */
object KaraokeParser {

    private val LINE = Regex("""^\[(\d+),(\d+)](.*)$""")
    private val QRC_WORD = Regex("""([^()\[\]]+?)\((\d+),(\d+)(?:,-?\d+)?\)""")
    private val YRC_WORD = Regex("""\((\d+),(\d+)(?:,-?\d+)?\)([^()\[\]]+)""")

    /** 返回 行起点 → 该行的逐字列表。 */
    fun parse(raw: String): Map<Long, List<LyricWord>> {
        if (raw.isBlank()) return emptyMap()
        val out = LinkedHashMap<Long, List<LyricWord>>()
        raw.lineSequence().forEach { line ->
            val m = LINE.find(line.trim()) ?: return@forEach
            val start = m.groupValues[1].toLongOrNull() ?: return@forEach
            val body = m.groupValues[3]
            val words = parseWords(body)
            if (words.isNotEmpty()) out[start] = words
        }
        return out
    }

    private fun parseWords(body: String): List<LyricWord> {
        val qrc = QRC_WORD.findAll(body).map { g ->
            LyricWord(
                timeMs = g.groupValues[2].toLongOrNull() ?: 0L,
                durationMs = g.groupValues[3].toLongOrNull() ?: 0L,
                text = g.groupValues[1]
            )
        }.toList()
        if (qrc.isNotEmpty()) return qrc
        return YRC_WORD.findAll(body).map { g ->
            LyricWord(
                timeMs = g.groupValues[1].toLongOrNull() ?: 0L,
                durationMs = g.groupValues[2].toLongOrNull() ?: 0L,
                text = g.groupValues[3]
            )
        }.toList()
    }

    /**
     * 把逐字数据贴回逐行歌词。
     * 行起点可能差几十毫秒（两家接口取的基准不一样），按 600ms 内最近的一行对。
     */
    fun attach(lines: List<LyricLine>, karaoke: Map<Long, List<LyricWord>>): List<LyricLine> {
        if (karaoke.isEmpty()) return lines
        return lines.map { line ->
            val near = karaoke.entries.minByOrNull { kotlin.math.abs(it.key - line.timeMs) }
                ?.takeIf { kotlin.math.abs(it.key - line.timeMs) <= 600L }
                ?.value.orEmpty()
            if (near.isEmpty()) line else line.copy(words = clampWords(near, line.timeMs))
        }
    }

    /** 有些接口给的字起点略早于行起点，统一裁到行内，播放进度才好对。 */
    private fun clampWords(words: List<LyricWord>, lineStart: Long): List<LyricWord> =
        words.map { if (it.timeMs < lineStart) it.copy(timeMs = lineStart) else it }
}

