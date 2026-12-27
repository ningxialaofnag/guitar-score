package com.guitarscore.core.llmomr

import kotlin.math.abs

object MusicXmlEmitter {
    private val noteTypes = listOf(
        "whole" to Rational(4),
        "half" to Rational(2),
        "quarter" to Rational(1),
        "eighth" to Rational(1, 2),
        "16th" to Rational(1, 4),
        "32nd" to Rational(1, 8),
        "64th" to Rational(1, 16),
        "128th" to Rational(1, 32),
    )

    fun emit(
        title: String,
        initialAttributes: DraftAttributes,
        measures: List<DraftMeasure>,
    ): String {
        val divisions = chooseDivisions(measures)
        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<score-partwise version=\"4.0\">\n")
        sb.append("  <work><work-title>${esc(title)}</work-title></work>\n")
        sb.append("  <part-list><score-part id=\"P1\"><part-name>Guitar</part-name></score-part></part-list>\n")
        sb.append("  <part id=\"P1\">\n")
        var state = initialAttributes
        measures.forEachIndexed { index, measure ->
            sb.append("    <measure number=\"${measure.number}\">\n")
            val changed = measure.attributes != null
            if (changed) state = measure.attributes!!
            if (index == 0 || changed) {
                sb.append("      <attributes>\n")
                if (index == 0) sb.append("        <divisions>$divisions</divisions>\n")
                sb.append("        <key><fifths>${state.keyFifths}</fifths></key>\n")
                sb.append("        <time><beats>${state.timeBeats}</beats><beat-type>${state.timeBeatType}</beat-type></time>\n")
                sb.append("        <clef><sign>${esc(state.clefSign)}</sign><line>${state.clefLine}</line>")
                if (state.clefOctaveChange != 0) sb.append("<clef-octave-change>${state.clefOctaveChange}</clef-octave-change>")
                sb.append("</clef>\n")
                sb.append("      </attributes>\n")
            }
            val byVoice = measure.events.groupBy { it.voice }.toList().sortedWith(compareBy({ it.first.toIntOrNull() ?: Int.MAX_VALUE }, { it.first }))
            val full = state.measureQuarters
            val fullDiv = toDiv(full, divisions) ?: error("拍号 ${state.timeBeats}/${state.timeBeatType} 不能换算到 divisions=$divisions")
            byVoice.forEachIndexed { vIndex, (_, rawEvents) ->
                val evs = rawEvents.sortedWith(compareBy({ it.onset }, { if (it.grace) 0 else 1 }, { it.staff }, { it.step ?: "" }, { it.alter }))
                var cursor = Rational.ZERO
                var at = 0
                while (at < evs.size) {
                    val onset = evs[at].onset
                    if (onset > cursor) {
                        val gap = toDiv(onset - cursor, divisions) ?: error("m${measure.number} onset 无法量化：$onset")
                        if (gap > 0) sb.append("      <forward><duration>$gap</duration></forward>\n")
                        cursor = onset
                    } else if (onset < cursor) {
                        // 同声部重叠/倒序由 Validator 阻止进入最终输出；发射阶段不擅自改 onset。
                        error("m${measure.number} voice ${evs[at].voice} 事件重叠：$onset < $cursor")
                    }
                    val group = ArrayList<DraftEvent>()
                    while (at < evs.size && evs[at].onset == onset) { group += evs[at]; at++ }
                    val graces = group.filter { it.grace }
                    val normal = group.filterNot { it.grace }
                    // Grace notes are written before the chord/note at the same onset and do not advance time.
                    graces.forEachIndexed { gi, e -> emitNote(sb, e, divisions, chord = false, omittedDuration = true) }
                    if (normal.isNotEmpty()) {
                        val chordRest = normal.size > 1
                        val slotDuration = normal.filterNot { it.rest }.maxOfOrNull { it.duration }
                            ?: normal.first().duration
                        normal.forEachIndexed { ni, e -> emitNote(sb, e, divisions, chord = ni > 0, omittedDuration = false) }
                        if (chordRest && normal.any { it.rest }) error("m${measure.number} 同一 onset 混合休止与和弦")
                        cursor = cursor + slotDuration
                    }
                }
                if (cursor < full) {
                    val gap = toDiv(full - cursor, divisions) ?: error("m${measure.number} 尾部时值无法量化")
                    if (gap > 0) sb.append("      <forward><duration>$gap</duration>")
                        .append(if (rawEvents.any { it.voice.isNotEmpty() }) "<voice>${esc(rawEvents.first().voice)}</voice>" else "").append("</forward>\n")
                }
                // Each voice restarts at onset 0 for the next voice.
                if (vIndex != byVoice.lastIndex) sb.append("      <backup><duration>$fullDiv</duration></backup>\n")
            }
            sb.append("    </measure>\n")
        }
        sb.append("  </part>\n</score-partwise>\n")
        return sb.toString()
    }

    private fun chooseDivisions(measures: List<DraftMeasure>): Long {
        var d = 960L
        for (m in measures) for (e in m.events) {
            val den = e.duration.let { Rational(it.num, it.den).toString().substringAfter('/', "1").toLong() }
            d = lcm(d, abs(den))
            if (d > 1_000_000L) error("时值分母过细，divisions 超过 1,000,000")
        }
        return d
    }

    private fun toDiv(quarter: Rational, divisions: Long): Int? {
        val v = quarter * Rational(divisions)
        return if (v.den == 1L) {
            val n = v.num
            if (n in 0..Int.MAX_VALUE) n.toInt() else null
        } else null
    }

    private fun emitNote(sb: StringBuilder, e: DraftEvent, divisions: Long, chord: Boolean, omittedDuration: Boolean) {
        sb.append("      <note>\n")
        if (chord) sb.append("        <chord/>\n")
        if (e.grace) sb.append("        <grace/>\n")
        if (e.rest) sb.append("        <rest/>\n") else {
            sb.append("        <pitch><step>${esc(e.step ?: error("step missing"))}</step>")
            if (e.alter != 0) sb.append("<alter>${e.alter}</alter>")
            sb.append("<octave>${e.octave ?: error("octave missing")}</octave></pitch>\n")
        }
        if (!omittedDuration) {
            val d = toDiv(e.duration, divisions) ?: error("duration ${e.duration} 不可量化")
            sb.append("        <duration>$d</duration>\n")
        }
        if (e.tieStop) sb.append("        <tie type=\"stop\"/>\n")
        if (e.tieStart) sb.append("        <tie type=\"start\"/>\n")
        sb.append("        <voice>${esc(e.voice)}</voice>\n")
        val (typeText, dots) = noteType(e)
        if (typeText != null) sb.append("        <type>$typeText</type>\n")
        repeat(dots) { sb.append("        <dot/>\n") }
        if (e.tupletActual != null && e.tupletNormal != null) {
            sb.append("        <time-modification><actual-notes>${e.tupletActual}</actual-notes>")
                .append("<normal-notes>${e.tupletNormal}</normal-notes></time-modification>\n")
        }
        if (e.staff != 1) sb.append("        <staff>${e.staff}</staff>\n")
        e.notehead?.takeIf { it.isNotBlank() && it != "normal" }?.let { sb.append("        <notehead>${esc(it)}</notehead>\n") }
        val notations = ArrayList<String>()
        if (e.tieStop) notations += "<tied type=\"stop\"/>"
        if (e.tieStart) notations += "<tied type=\"start\"/>"
        e.slurStart?.let { notations += "<slur type=\"start\" number=\"$it\"/>" }
        e.slurStop?.let { notations += "<slur type=\"stop\" number=\"$it\"/>" }
        if (e.tremoloStrokes != null) {
            val type = e.tremoloType?.takeIf { it in setOf("single", "start", "stop") } ?: "single"
            notations += "<ornaments><tremolo type=\"$type\">${e.tremoloStrokes}</tremolo></ornaments>"
        }
        if (notations.isNotEmpty()) sb.append("        <notations>${notations.joinToString("")}</notations>\n")
        sb.append("      </note>\n")
    }

    private fun noteType(e: DraftEvent): Pair<String?, Int> {
        if (e.grace) return "eighth" to 0
        var nominal = e.duration
        if (e.tupletActual != null && e.tupletNormal != null && e.tupletActual > 0 && e.tupletNormal > 0) {
            nominal = e.duration * Rational(e.tupletActual.toLong(), e.tupletNormal.toLong())
        }
        for ((type, base) in noteTypes) {
            for (dots in 0..3) {
                var v = base
                var add = base
                repeat(dots) { add = add * Rational(1, 2); v += add }
                if (v == nominal) return type to dots
            }
        }
        return null to 0
    }

    private fun esc(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    private fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)
    private fun lcm(a: Long, b: Long): Long = if (a == 0L || b == 0L) 0 else abs(a / gcd(a, b) * b)
}
