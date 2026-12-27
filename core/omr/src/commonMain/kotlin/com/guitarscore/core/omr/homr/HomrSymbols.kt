/*
 * Kotlin port of homr's symbol/duration model and token helpers.
 *
 * Derived from homr (https://github.com/liebharc/homr) 1.0.0,
 * `homr/transformer/vocabulary.py` (SymbolDuration, prior_power_of_two,
 * kern_to_symbol_duration, EncodedSymbol, articulation/slur helpers).
 * Copyright (c) the homr contributors.
 *
 * Licensed under the GNU Affero General Public License v3.0 or later WITH the
 * homr app permission. See core/omr/LICENSE-HOMR.md.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

import com.guitarscore.core.omr.homr.HomrVocabulary.DYNAMICS_MODIFIER

/** Minimal normalized rational matching Python `fractions.Fraction` semantics. */
data class HomrRational(val numerator: Long, val denominator: Long) {
    init {
        require(denominator != 0L) { "denominator must not be zero" }
    }

    operator fun plus(other: HomrRational): HomrRational =
        of(numerator * other.denominator + other.numerator * denominator, denominator * other.denominator)

    operator fun times(other: HomrRational): HomrRational =
        of(numerator * other.numerator, denominator * other.denominator)

    operator fun div(other: HomrRational): HomrRational {
        require(other.numerator != 0L) { "division by zero" }
        return of(numerator * other.denominator, denominator * other.numerator)
    }

    fun toDouble(): Double = numerator.toDouble() / denominator.toDouble()

    override fun toString(): String = if (denominator == 1L) numerator.toString() else "$numerator/$denominator"

    companion object {
        fun of(value: Long): HomrRational = HomrRational(value, 1)

        fun of(numerator: Long, denominator: Long): HomrRational {
            require(denominator != 0L) { "denominator must not be zero" }
            var n = numerator
            var d = denominator
            if (d < 0) { n = -n; d = -d }
            val g = gcd(kotlin.math.abs(n), d).coerceAtLeast(1L)
            return HomrRational(n / g, d / g)
        }

        private fun gcd(a: Long, b: Long): Long {
            var x = a
            var y = b
            while (y != 0L) {
                val t = x % y
                x = y
                y = t
            }
            return x
        }
    }
}

/**
 * Port of homr `SymbolDuration` (duration relative to a whole note). Like Python's class,
 * [actualNotes]/[normalNotes] are stored reduced (e.g. 6/4 -> 3/2) and [fraction] includes dots
 * and tuplet scaling.
 */
class HomrSymbolDuration(
    val baseDuration: HomrRational,
    val dots: Int,
    actualNotes: Int,
    normalNotes: Int,
    val kern: Int,
) {
    val actualNotes: Int
    val normalNotes: Int
    val fraction: HomrRational

    init {
        val actionNormal = HomrRational.of(actualNotes.toLong(), normalNotes.toLong())
        this.actualNotes = actionNormal.numerator.toInt()
        this.normalNotes = actionNormal.denominator.toInt()
        var dur = baseDuration
        var add = dur / HomrRational.of(2)
        repeat(dots) {
            dur += add
            add /= HomrRational.of(2)
        }
        if (this.actualNotes != this.normalNotes) {
            dur *= HomrRational.of(this.normalNotes.toLong(), this.actualNotes.toLong())
        }
        fraction = dur
    }

    override fun toString(): String =
        "SymbolDuration(base=$baseDuration, dots=$dots, actual=$actualNotes, normal=$normalNotes, kern=$kern, fraction=$fraction)"
}

/** Next power of two <= n (homr `prior_power_of_two`). */
fun priorPowerOfTwo(n: Int): Int {
    if (n < 1) return 1
    var p = 1
    while (p <= n / 2) p *= 2
    return p
}

/** Parse a Humdrum **kern duration string (homr `kern_to_symbol_duration`). */
fun kernToSymbolDuration(kern: String): HomrSymbolDuration {
    if (kern.endsWith("m")) {
        return HomrSymbolDuration(HomrRational.of(1), 0, 1, 1, 4)
    }
    var i = 0
    while (i < kern.length && kern[i].isDigit()) i++
    val baseStr = kern.substring(0, i)
    val rest = kern.substring(i)
    val base = baseStr.toIntOrNull() ?: 4
    val dots = rest.count { it == '.' }
    if ("G" in kern) {
        return HomrSymbolDuration(HomrRational.of(0), dots, 1, 1, base)
    }
    if (base == 0) {
        return HomrSymbolDuration(HomrRational.of(1), dots, 1, 1, base)
    }
    if (base and (base - 1) == 0) {
        return HomrSymbolDuration(HomrRational.of(1, base.toLong()), dots, 1, 1, base)
    }
    val normalNotes = priorPowerOfTwo(base)
    return HomrSymbolDuration(
        HomrRational.of(1, normalNotes.toLong()), dots, base, normalNotes, normalNotes,
    )
}

/** Axis-aligned region in the input image (pixels) covered by one recognized symbol. */
data class HomrImageBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2
    val centerY: Float get() = (top + bottom) / 2
}

/** Port of homr `EncodedSymbol` (one musical symbol split over six token branches). */
data class HomrEncodedSymbol(
    val rhythm: String,
    val pitch: String = HomrVocabulary.NONOTE,
    val lift: String = HomrVocabulary.NONOTE,
    val articulation: String = HomrVocabulary.NONOTE,
    val slur: String = HomrVocabulary.NONOTE,
    val position: String = HomrVocabulary.NONOTE,
    val coordinates: Pair<Float, Float>? = null,
    var imageCoordinates: Pair<Float, Float>? = null,
    /** Bounding box in the input image, derived from staff geometry (P3 location). */
    var imageBox: HomrImageBox? = null,
    /**
     * 检测到的符头中心（原图坐标，T-0507 第 35 批）。解码器的 imageCoordinates 对个别音符
     * 会偏几十像素；指法挂接与校对定位优先用这个位置，见 [HomrNoteheadAlignment]。
     */
    var noteheadCenter: Pair<Float, Float>? = null,
) : Comparable<HomrEncodedSymbol> {

    fun isTuplet(): Boolean = removeTuplet().rhythm != rhythm

    fun removeTuplet(): HomrEncodedSymbol {
        val match = Regex("^(note|rest)_(\\d+)(.*)$").find(rhythm) ?: return this
        val prefix = match.groupValues[1]
        val rest = match.groupValues[3]
        if (rest.startsWith("m")) return this
        var duration = match.groupValues[2].toInt()
        duration = when {
            duration % 3 == 0 -> duration / 3 * 2
            duration % 5 == 0 -> duration / 5 * 4
            duration % 7 == 0 -> duration / 7 * 4
            else -> return this
        }
        return copy(rhythm = "${prefix}_${duration}$rest")
    }

    fun changeLift(newLift: String): HomrEncodedSymbol = copy(lift = newLift)

    fun toUpperPosition(): HomrEncodedSymbol =
        if (HomrVocabulary.isUpperOrHasNoPosition(position)) this
        else copy(position = position.replace("lower", "upper"))

    fun isValid(): Boolean {
        val hasPosition = hasRhythmSymbolAPosition(rhythm)
        return listOf(lift, articulation, pitch, slur, position).all { (it != HomrVocabulary.NONOTE) == hasPosition }
    }

    fun addArticulations(articulations: List<String>): HomrEncodedSymbol {
        val all = ArrayList<String>(articulations)
        all += splitArticulations(articulation)
        all.sort()
        return copy(articulation = all.joinToString("_"))
    }

    fun addSlurs(slurs: List<String>): HomrEncodedSymbol {
        val all = ArrayList<String>(slurs)
        all += slur.split("_").filter { it.isNotEmpty() }
        all.sort()
        return copy(slur = all.joinToString("_"))
    }

    fun stripArticulations(toBeRemoved: List<String>, removeAll: Boolean = false): Pair<List<String>, HomrEncodedSymbol> {
        if (articulation == HomrVocabulary.NONOTE && !hasRhythmSymbolAPosition(rhythm)) {
            return emptyList<String>() to copy()
        }
        val stripped = ArrayList<String>()
        val remaining = ArrayList<String>()
        for (a in splitArticulations(articulation)) {
            if (removeAll || a in toBeRemoved) stripped += a else remaining += a
        }
        val newArticulation = if (remaining.isNotEmpty()) remaining.joinToString("_") else HomrVocabulary.EMPTY
        return stripped to copy(articulation = newArticulation)
    }

    fun stripSlurs(toBeRemoved: List<String>, removeAll: Boolean = false): Pair<List<String>, HomrEncodedSymbol> {
        if (slur == HomrVocabulary.NONOTE && !hasRhythmSymbolAPosition(rhythm)) {
            return emptyList<String>() to copy()
        }
        val stripped = ArrayList<String>()
        val remaining = ArrayList<String>()
        for (s in slur.split("_")) {
            if (s.isEmpty()) continue
            if (removeAll || s in toBeRemoved) stripped += s else remaining += s
        }
        val newSlur = if (remaining.isNotEmpty()) remaining.joinToString("_") else HomrVocabulary.EMPTY
        return stripped to copy(slur = newSlur)
    }

    fun getDuration(): HomrSymbolDuration {
        if (!rhythm.startsWith("note") && !rhythm.startsWith("rest")) {
            return HomrSymbolDuration(HomrRational.of(0), 0, 1, 1, 1)
        }
        val kern = rhythm.split("_").getOrElse(1) { "" }
        return kernToSymbolDuration(kern)
    }

    /** Python `EncodedSymbol.__lt__` is reversed in homr (kept for sorting parity). */
    override fun compareTo(other: HomrEncodedSymbol): Int = other.toString().compareTo(toString())

    override fun toString(): String = listOf(rhythm, pitch, lift, articulation, slur, position).joinToString(" ")
}

/** homr `has_rhythm_symbol_a_position`. */
fun hasRhythmSymbolAPosition(rhythm: String): Boolean =
    rhythm.startsWith("note") || rhythm.startsWith("rest") || rhythm.startsWith("clef") ||
        rhythm.startsWith("dynamic") || rhythm.startsWith("octaveShift")

/** homr `_split_articulations`: keeps dynamic modifiers together; skips empty parts. */
fun splitArticulations(articulation: String): List<String> {
    val parts = articulation.split("_").filter { it.isNotEmpty() }
    val result = ArrayList<String>()
    var index = 0
    while (index < parts.size) {
        if (parts[index] == "dynamic" && index + 1 < parts.size && parts[index + 1] in DYNAMICS_MODIFIER) {
            result += "dynamic_${parts[index + 1]}"
            index += 2
        } else {
            result += parts[index]
            index += 1
        }
    }
    return result
}

/** homr `split_slur_and_beam`; returns (slurPart, beamPart), missing branch becomes "_". */
fun splitSlurAndBeam(value: String): Pair<String, String> {
    if (value == HomrVocabulary.NONOTE || value == HomrVocabulary.EMPTY) {
        return value to HomrVocabulary.EMPTY
    }
    val parts = value.split("_")
    val beams = parts.filter { it in HomrVocabulary.BEAMS }
    val slurs = parts.filter { it !in HomrVocabulary.BEAMS }
    val slur = slurs.joinToString("_").ifEmpty { HomrVocabulary.EMPTY }
    val beam = beams.firstOrNull() ?: HomrVocabulary.EMPTY
    return slur to beam
}
