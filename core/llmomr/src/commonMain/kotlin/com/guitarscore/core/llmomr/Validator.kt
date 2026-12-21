package com.guitarscore.core.llmomr

import com.guitarscore.contract.ScoreFormat
import com.guitarscore.core.musicxml.MusicXmlScoreParser
import kotlin.math.abs

data class ValidationIssue(
    val code: String,
    val message: String,
    val measure: Int? = null,
    val voice: String? = null,
    val onset: String? = null,
    val blocking: Boolean = true,
)

data class ValidationReport(val issues: List<ValidationIssue>) {
    val blocking: List<ValidationIssue> get() = issues.filter { it.blocking }
    val passed: Boolean get() = blocking.isEmpty()
    fun format(): String = if (issues.isEmpty()) "无红点" else issues.joinToString("\n") {
        val pos = listOfNotNull(it.measure?.let { m -> "m$m" }, it.voice?.let { v -> "v$v" }, it.onset?.let { o -> "onset=$o" }).joinToString(" ")
        "[${it.code}] ${if (pos.isEmpty()) "" else "$pos: "}${it.message}"
    }
}

object ScoreValidator {
    private val steps = setOf("A", "B", "C", "D", "E", "F", "G")
    private val legalHeads = setOf("normal", "diamond", "harmonic", "triangle", "slash", "x")

    fun validate(
        measures: List<DraftMeasure>,
        expectedStart: Int,
        initialAttributes: DraftAttributes,
        uncertainties: List<DraftUncertainty> = emptyList(),
    ): ValidationReport {
        val issues = ArrayList<ValidationIssue>()
        if (measures.isEmpty()) {
            issues += ValidationIssue("NO_MEASURES", "没有识别出任何小节")
            return ValidationReport(issues)
        }
        var attrs = initialAttributes
        var expected = expectedStart
        for ((idx, m) in measures.withIndex()) {
            if (m.number != expected) {
                issues += ValidationIssue("MEASURE_SEQUENCE", "小节号应为 $expected，实际 ${m.number}", m.number)
            }
            expected = m.number + 1
            if (m.attributes != null) {
                attrs = m.attributes
                if (attrs.timeBeats <= 0 || attrs.timeBeatType !in setOf(1, 2, 4, 8, 16, 32)) {
                    issues += ValidationIssue("BAD_TIME", "非法拍号 ${attrs.timeBeats}/${attrs.timeBeatType}", m.number)
                }
                if (attrs.keyFifths !in -7..7) issues += ValidationIssue("BAD_KEY", "非法调号 fifths=${attrs.keyFifths}", m.number)
                if (attrs.clefSign !in setOf("G", "F", "C")) issues += ValidationIssue("BAD_CLEF", "非法谱号 ${attrs.clefSign}", m.number)
                if (attrs.clefLine !in 1..5) issues += ValidationIssue("BAD_CLEF", "非法谱号线 ${attrs.clefLine}", m.number)
                if (idx == 0) issues += ValidationIssue("ATTRIBUTE_AMBIGUITY", "首小节属性与 start_attributes 重复", m.number)
            }
            val full = attrs.measureQuarters
            if (m.events.isEmpty()) {
                issues += ValidationIssue("EMPTY_MEASURE", "小节没有任何事件", m.number)
                continue
            }
            val byVoice = m.events.groupBy { it.voice }
            for ((voice, evs) in byVoice) {
                var prevEnd = Rational.ZERO
                val onsetGroups = evs.groupBy { it.onset }.entries.sortedBy { it.key }
                for ((onset, group) in onsetGroups) {
                    if (onset < Rational.ZERO) {
                        issues += ValidationIssue("NEG_ONSET", "onset=$onset 不能为负", m.number, voice, onset.toString())
                    }
                    val nonGrace = group.filterNot { it.grace }
                    if (nonGrace.size > 1 && nonGrace.any { it.rest }) {
                        issues += ValidationIssue("REST_CHORD", "休止符不能与和弦成员共享 onset", m.number, voice, onset.toString())
                    }
                    if (nonGrace.size > 1) {
                        val ds = nonGrace.map { it.duration }.toSet()
                        if (ds.size > 1) {
                            issues += ValidationIssue("CHORD_DURATION", "同和弦成员时值不一致：${ds.joinToString()}", m.number, voice, onset.toString())
                        }
                    }
                    for (e in group) {
                        if (e.grace) continue
                        if (e.duration <= Rational.ZERO) {
                            issues += ValidationIssue("ZERO_DURATION", "非倚音时值必须大于 0", m.number, voice, onset.toString(), blocking = false)
                        }
                        if (e.staff != 1) issues += ValidationIssue("STAFF_UNSUPPORTED", "只接受单一五线谱表 staff=1，实际 ${e.staff}", m.number, voice, onset.toString())
                        if (e.rest) {
                            if (e.step != null || e.octave != null) {
                                issues += ValidationIssue("REST_PITCH", "休止符不得带音高", m.number, voice, onset.toString())
                            }
                        } else {
                            if (e.step !in steps) issues += ValidationIssue("BAD_STEP", "音名字母非法 ${e.step}", m.number, voice, onset.toString())
                            if (e.octave == null || e.octave !in 0..9) {
                                issues += ValidationIssue("BAD_OCTAVE", "八度非法 ${e.octave}", m.number, voice, onset.toString())
                            }
                            if (e.alter !in -2..2) issues += ValidationIssue("BAD_ALTER", "变化音超出 ±2：${e.alter}", m.number, voice, onset.toString())
                        }
                        if ((e.tupletActual == null) != (e.tupletNormal == null)) {
                            issues += ValidationIssue("BAD_TUPLET", "tuplet actual/normal 必须成对", m.number, voice, onset.toString())
                        } else if (e.tupletActual != null) {
                            if (e.tupletActual <= 0 || (e.tupletNormal ?: 0) <= 0) {
                                issues += ValidationIssue("BAD_TUPLET", "tuplet 比值必须为正", m.number, voice, onset.toString())
                            }
                        }
                        e.notehead?.let { if (it !in legalHeads) issues += ValidationIssue("BAD_NOTEHEAD", "未知符头形态 $it", m.number, voice, onset.toString(), blocking = false) }
                        e.tremoloStrokes?.let { if (it !in 1..4) issues += ValidationIssue("BAD_TREMOLO", "震音划数必须 1..4，实际 $it", m.number, voice, onset.toString()) }
                        if (e.slurStart != null && e.slurStart <= 0 || e.slurStop != null && e.slurStop <= 0) {
                            issues += ValidationIssue("BAD_SLUR", "连音线编号必须为正", m.number, voice, onset.toString())
                        }
                    }
                    if (nonGrace.isNotEmpty()) {
                        val first = nonGrace.minOf { it.duration }
                        val end = onset + first
                        if (onset < prevEnd) {
                            issues += ValidationIssue("VOICE_OVERLAP", "声部事件重叠：onset=$onset 早于前音结束 $prevEnd", m.number, voice, onset.toString())
                        }
                        prevEnd = maxOf(prevEnd, end)
                    }
                }
                val maxEnd = evs.filterNot { it.grace }.maxOfOrNull { it.end } ?: Rational.ZERO
                if (maxEnd > full) {
                    issues += ValidationIssue("VOICE_OVERFLOW", "声部结束 $maxEnd 超过小节长度 $full", m.number, voice)
                } else if (maxEnd < full) {
                    issues += ValidationIssue("VOICE_SHORT", "声部结束 $maxEnd 小于小节长度 $full（末尾缺休止/时值）", m.number, voice)
                }
            }
            // Tie pairs are validated conservatively: a stop needs an immediately preceding matching start in the same voice.
            val openTies = HashMap<String, Boolean>()
            for (e in m.events.sortedWith(compareBy({ it.onset }, { it.voice }))) {
                if (e.rest || e.grace) continue
                val key = e.voice + "|" + e.step + "|" + e.alter + "|" + e.octave
                if (e.tieStop && openTies[key] != true) {
                    issues += ValidationIssue("TIE_STOP_ORPHAN", "延音线 stop 没有同音高前项", m.number, e.voice, e.onset.toString(), blocking = false)
                }
                if (e.tieStart) openTies[key] = true else if (e.tieStop) openTies.remove(key)
            }
        }
        for (u in uncertainties) {
            issues += ValidationIssue("UNCERTAIN", "未解决不确定：${u.detail}", u.measure, u.voice, u.onset)
        }
        return ValidationReport(issues)
    }

    fun validateMusicXml(xml: String): ValidationReport {
        return try {
            MusicXmlScoreParser().parse(xml.encodeToByteArray(), ScoreFormat.MUSICXML)
            ValidationReport(emptyList())
        } catch (t: Throwable) {
            ValidationReport(listOf(ValidationIssue("XML_INVALID", "MusicXML 解析失败：${t.message ?: t::class.simpleName}")))
        }
    }
}

data class DraftDiff(
    val measure: Int,
    val kind: String,
    val before: String,
    val after: String,
)

object DraftDiffer {
    fun diff(initial: List<DraftMeasure>, blind: List<DraftMeasure>): List<DraftDiff> {
        val a = initial.associateBy { it.number }; val b = blind.associateBy { it.number }
        val out = ArrayList<DraftDiff>()
        for (n in (a.keys + b.keys).sorted()) {
            val ma = a[n]; val mb = b[n]
            if (ma == null) { out += DraftDiff(n, "measure_missing_initial", "", "仅在盲读出现"); continue }
            if (mb == null) { out += DraftDiff(n, "measure_missing_blind", "仅在初识出现", ""); continue }
            if (ma.attributes != mb.attributes) out += DraftDiff(n, "attributes", Json.stringify(ma.attributes?.toJson() ?: JsonValue.Null), Json.stringify(mb.attributes?.toJson() ?: JsonValue.Null))
            val ca = ma.events.map { it.canonical() }.sorted()
            val cb = mb.events.map { it.canonical() }.sorted()
            if (ca == cb) continue
            val onlyA = ca.groupingBy { it }.eachCount().toMutableMap()
            val onlyB = cb.groupingBy { it }.eachCount().toMutableMap()
            for (k in (onlyA.keys + onlyB.keys).sorted()) {
                val na = onlyA[k] ?: 0; val nb = onlyB[k] ?: 0
                repeat(na - nb) { out += DraftDiff(n, "event_only_initial", k, "") }
                repeat(nb - na) { out += DraftDiff(n, "event_only_blind", "", k) }
            }
        }
        return out
    }
}
