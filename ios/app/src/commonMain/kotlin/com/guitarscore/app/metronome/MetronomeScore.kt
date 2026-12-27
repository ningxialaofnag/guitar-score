package com.guitarscore.app.metronome

import com.guitarscore.contract.Score
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.math.roundToInt

/**
 * R95：从一首曲谱开头读到的节拍器起点。
 *
 * 只收第一处速度标记和第一个「以四分音符为一拍」的拍号（3/4、4/4 等）：
 * - [bpm] 是每分钟四分音符数，与 [MetronomeSpec.bpm] 同口径；
 * - 非四四拍分母（例如 6/8）不拿来改「每小节几拍」，避免把「每拍」装错单位；
 * - 没有标记时各字段为 null，调用方保留原来的节拍器设置，不能凭空猜成 120。
 */
data class MetronomeScoreStart(
    val bpm: Int? = null,
    val beatsPerBar: Int? = null,
    val timeSignature: String? = null,
) {
    val hasAny: Boolean get() = bpm != null || beatsPerBar != null

    /** 如 `60 BPM · 3/4`；两个都没有时是空串。 */
    fun summaryText(): String = buildList {
        bpm?.let { add("$it BPM") }
        timeSignature?.let { add(it) }
    }.joinToString(" · ")

    /** 把曲谱标注的字段套到当前规格上；未标注的字段保持用户原来的选择。 */
    fun applyTo(spec: MetronomeSpec): MetronomeSpec = spec.copy(
        bpm = bpm ?: spec.bpm,
        beatsPerBar = beatsPerBar ?: spec.beatsPerBar,
    )

    /** 当前规格是否已经用了这里能提供的全部曲谱字段。 */
    fun matches(spec: MetronomeSpec): Boolean {
        if (!hasAny) return false
        return (bpm == null || spec.bpm == bpm) &&
            (beatsPerBar == null || spec.beatsPerBar == beatsPerBar)
    }
}

/** 一首曲谱的节拍器起点；`ScoreDocument` 装载时由同一个已解析的 `Score` 派生。 */
fun metronomeScoreStart(score: Score): MetronomeScoreStart {
    val tempo = score.tempo_map
        .minWithOrNull(compareBy({ it.measure_index }, { it.tick_in_measure }))
        ?.bpm
        ?.takeIf { it.isFinite() && it > 0.0 }
        ?.roundToInt()
        ?.coerceIn(MetronomeSpec.MIN_BPM, MetronomeSpec.MAX_BPM)
    val time = score.time_signatures
        .minByOrNull { it.measure_index }
        ?.takeIf { it.beat_type == 4 && it.beats in 1..MetronomeSpec.MAX_BEATS_PER_BAR }
    return MetronomeScoreStart(
        bpm = tempo,
        beatsPerBar = time?.beats,
        timeSignature = time?.let { "${it.beats}/${it.beat_type}" },
    )
}

/** 看谱/演奏页交给节拍器浮层的上下文，只在一次打开会话内使用，不进偏好。 */
data class MetronomeScoreContext(
    val scoreId: String,
    val title: String,
    val opening: MetronomeScoreStart,
)

/**
 * R96：曲谱里开始的节拍器只归这一首。换到另一首、或回曲库（当前谱为 null）就不再归它。
 *
 * 曲库入口开始的节拍器没有归属（ownerScoreId = null），不算离开某首谱；
 * 调用方在 true 时停止并清掉归属，下一次从曲库打开才回到「最近一次」的全局值。
 */
fun metronomeOwnerLeftScore(ownerScoreId: String?, currentScoreId: String?): Boolean =
    ownerScoreId != null && ownerScoreId != currentScoreId

/**
 * R95：按曲谱 id 记的节拍器规格。文本格式：
 *
 * ```
 * GSMS1
 * <Base64 曲谱 id> <encodeMetronomeSpec 的 GS-METRO-v1 文本>
 * ```
 *
 * 只存用户打开过/改过的曲谱；未记过的曲谱第一次打开时用它在 Score 里标注的速度与拍号。
 * 与全局 `GS-METRO-v1`（曲库入口/最近一次用）分开保存，另一首曲的改动不会串过去。
 */
const val METRONOME_SCORE_FORMAT: String = "GSMS1"

@OptIn(ExperimentalEncodingApi::class)
fun encodeMetronomeScoreSettings(byScore: Map<String, MetronomeSpec>): String = buildString {
    appendLine(METRONOME_SCORE_FORMAT)
    for ((scoreId, spec) in byScore.entries.sortedBy { it.key }) {
        if (scoreId.isEmpty()) continue
        append(Base64.Default.encode(scoreId.encodeToByteArray()))
        append(' ')
        append(encodeMetronomeSpec(spec))
        append('\n')
    }
}

/**
 * 严格解析：格式 / Base64 / 重复曲谱 id / 规格越界，任何一处坏都返回 null。
 * 空文本与没记过的状态等价，返回空表。
 */
@OptIn(ExperimentalEncodingApi::class)
fun parseMetronomeScoreSettings(text: String?): Map<String, MetronomeSpec>? {
    if (text.isNullOrBlank()) return emptyMap()
    return runCatching {
        val lines = text.split('\n').map { it.trimEnd('\r') }.filter { it.isNotEmpty() }
        require(lines.firstOrNull() == METRONOME_SCORE_FORMAT) { "bad metronome scores magic" }
        val result = LinkedHashMap<String, MetronomeSpec>()
        for (line in lines.drop(1)) {
            val parts = line.split(' ')
            require(parts.size == 2) { "bad metronome score record" }
            val scoreId = Base64.Default.decode(parts[0]).decodeToString()
            require(scoreId.isNotEmpty()) { "empty metronome score id" }
            require(scoreId !in result) { "duplicate metronome score id" }
            val spec = decodeMetronomeSpec(parts[1]) ?: error("bad metronome score spec")
            // 只接受规范形式，避免同一规格有多种写法混进严格备份。
            require(encodeMetronomeSpec(spec) == parts[1]) { "non-canonical metronome score spec" }
            result[scoreId] = spec
        }
        result
    }.getOrNull()
}

/** 本机偏好与普通界面读取用：坏记录整份回退为空，不让一节损坏阻断节拍器。 */
fun decodeMetronomeScoreSettings(text: String?): Map<String, MetronomeSpec> =
    parseMetronomeScoreSettings(text).orEmpty()
