/*
 * Kotlin port of homr's MusicXML generation model.
 *
 * Derived from homr (https://github.com/liebharc/homr) 1.0.0,
 * `homr/music_xml/model.py` (Pitch, Slur, Note, Clef, Key, Time, MultipleRest,
 * Dynamics, OctaveShift, Metronome, NewSystem, NewPage, BarStyle, Ending, Repeat,
 * Barline, Measure, Part) and `homr/music_xml/tokens.py` (SymbolChord).
 * Copyright (c) the homr contributors.
 *
 * This file is part of a derivative work of the homr Library and is licensed
 * under the GNU Affero General Public License v3.0 or later WITH the homr app
 * permission. See core/omr/LICENSE-HOMR.md and core/omr/LICENSE-AGPL-3.0.txt.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

internal const val DURATION_OF_QUARTER: Int = 16

internal operator fun HomrRational.compareTo(other: HomrRational): Int =
    (numerator * other.denominator).compareTo(other.numerator * denominator)

internal fun maxRat(a: HomrRational, b: HomrRational): HomrRational = if (a >= b) a else b

internal fun minRat(a: HomrRational, b: HomrRational): HomrRational = if (a <= b) a else b

/** Python `int(fraction)`: truncation towards zero. */
internal fun HomrRational.toIntTrunc(): Int = (numerator / denominator).toInt()

/** Python `round(fraction)`: nearest integer, ties to even. */
internal fun homrXmlRoundHalfEven(value: HomrRational): Int {
    val n = value.numerator
    val d = value.denominator
    val q = if (n >= 0) n / d else -((-n + d - 1) / d)
    val rem = n - q * d
    val twice = rem * 2
    return when {
        twice > d -> (q + 1).toInt()
        twice < d -> q.toInt()
        else -> if (q % 2 == 0L) q.toInt() else (q + 1).toInt()
    }
}

/** Python `round(float)`: nearest integer, ties to even. */
internal fun homrXmlRoundHalfEven(value: Double): Int {
    val floor = kotlin.math.floor(value)
    val diff = value - floor
    val result = when {
        diff < 0.5 -> floor
        diff > 0.5 -> floor + 1.0
        else -> if (floor.toLong() % 2 == 0L) floor else floor + 1.0
    }
    return result.toInt()
}

/** Exact equivalent of `numpy.median` on a list of Fractions. */
internal fun medianRat(values: List<HomrRational>): HomrRational {
    val sorted = values.sortedWith(Comparator { a, b -> a.compareTo(b) })
    val n = sorted.size
    return if (n % 2 == 1) sorted[n / 2] else (sorted[n / 2 - 1] + sorted[n / 2]) / HomrRational.of(2)
}

internal data class HomrXmlPitch(
    var step: String,
    var octave: String,
    var alter: Int? = null,
) {
    fun key(): String = "$step|${alter ?: ""}|$octave"
}

internal data class HomrXmlSlur(val type: String, val number: Int? = null)

internal sealed interface HomrXmlItem

internal interface HomrXmlTimed {
    val time: Int
}

internal sealed interface HomrXmlAttribute : HomrXmlItem, HomrXmlTimed

internal data class HomrXmlClef(
    val staff: Int,
    val sign: String,
    val line: String,
    val octaveChange: Int,
    override val time: Int = 0,
    val afterBarline: Boolean = false,
) : HomrXmlAttribute

internal data class HomrXmlKey(
    val fifths: Int,
    val staff: Int? = null,
    override val time: Int = 0,
) : HomrXmlAttribute

internal data class HomrXmlTime(
    val beats: String,
    val beatType: String,
    override val time: Int = 0,
) : HomrXmlAttribute

internal data class HomrXmlMultipleRest(
    val measures: Int,
    override val time: Int = 0,
) : HomrXmlAttribute

internal data class HomrXmlDynamics(
    val staff: Int,
    val marks: List<Pair<String, String?>>,
    override val time: Int = 0,
) : HomrXmlItem, HomrXmlTimed

internal data class HomrXmlOctaveShift(
    val staff: Int,
    val type: String,
    val placement: String,
    override val time: Int = 0,
    val size: Int = 8,
) : HomrXmlItem, HomrXmlTimed

internal data class HomrXmlMetronome(
    val perMinute: Int,
    val tempo: Int,
    override val time: Int = 0,
) : HomrXmlItem, HomrXmlTimed

internal data class HomrXmlNewSystem(override val time: Int = 0) : HomrXmlItem, HomrXmlTimed

internal data class HomrXmlNewPage(override val time: Int = 0) : HomrXmlItem, HomrXmlTimed

internal sealed interface HomrXmlBarChild

internal data class HomrXmlBarStyle(val style: String) : HomrXmlBarChild

internal data class HomrXmlEnding(val type: String, val number: Int) : HomrXmlBarChild

internal data class HomrXmlRepeat(val direction: String) : HomrXmlBarChild

internal data class HomrXmlBarline(
    val location: String,
    val children: MutableList<HomrXmlBarChild> = mutableListOf(),
    override val time: Int = 0,
) : HomrXmlItem, HomrXmlTimed

internal class HomrXmlNote(
    val staff: Int,
    var voice: Int,
    var pitch: HomrXmlPitch? = null,
    var isUnpitched: Boolean = false,
    var isHidden: Boolean = false,
    var hasNotations: Boolean = false,
    var isChord: Boolean = false,
    var isGrace: Boolean = false,
    var isMeasureRest: Boolean = false,
    var duration: Int? = null,
    var type: String? = null,
    var dots: Int = 0,
    var accidental: String? = null,
    var timeModification: Pair<Int, Int>? = null,
    var position: String? = null,
    /** the recognized token this <note> was generated from (P3 bbox mapping); not serialized. */
    var sourceSymbol: HomrEncodedSymbol? = null,
    var beamState: String? = null,
    val beams: MutableList<Pair<Int, String>> = mutableListOf(),
    var stem: String? = null,
    var hasTremolo: Boolean = false,
    val ties: MutableList<String> = mutableListOf(),
    val tied: MutableList<String> = mutableListOf(),
    val direct: MutableList<String> = mutableListOf(),
    val tuplets: MutableList<String> = mutableListOf(),
    val articulations: MutableList<String> = mutableListOf(),
    val ornaments: MutableList<Triple<String, Map<String, String>, String?>> = mutableListOf(),
    val slurs: MutableList<HomrXmlSlur> = mutableListOf(),
    var imagePosition: Pair<Int, Int>? = null,
    var start: Int = 0,
) : HomrXmlItem {
    val end: Int get() = start + (duration ?: 0)
    val isRest: Boolean get() = pitch == null
    val isSecondVoice: Boolean get() = (position ?: "").endsWith("2")
}

internal class HomrXmlMeasure(
    val number: Int,
    val items: MutableList<HomrXmlItem> = mutableListOf(),
    val isRestFiller: Boolean = false,
    val divisions: Int? = null,
) {
    fun notes(): List<HomrXmlNote> = items.filterIsInstance<HomrXmlNote>()

    fun hasNotes(): Boolean = items.any { it is HomrXmlNote }

    fun chords(): List<List<HomrXmlNote>> {
        val result = ArrayList<MutableList<HomrXmlNote>>()
        for (note in notes()) {
            if (note.isChord && result.isNotEmpty()) result.last().add(note) else result.add(mutableListOf(note))
        }
        return result
    }

    fun end(): Int {
        var result = 0
        for (note in notes()) if (note.end > result) result = note.end
        return result
    }

    fun barline(location: String): HomrXmlBarline {
        for (item in items) {
            if (item is HomrXmlBarline && item.location == location) return item
        }
        val barline = HomrXmlBarline(location)
        items.add(barline)
        return barline
    }
}

internal class HomrXmlPart(
    val id: String,
    val hasTwoStaves: Boolean,
    val measures: MutableList<HomrXmlMeasure> = mutableListOf(),
    var divisions: Int = 0,
)
