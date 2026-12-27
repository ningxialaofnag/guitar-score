/*
 * Kotlin port of homr's MusicXML token grouping (chords, start times, measure lengths).
 *
 * Derived from homr (https://github.com/liebharc/homr) 1.0.0,
 * `homr/music_xml/tokens.py` (SymbolChord, group_into_chords, split_mixed_chords,
 * division_and_measure_lengths, time_signature_of, starts_with_time_signature,
 * time_signature_length) and the sorting part of `homr/transformer/vocabulary.py`
 * (`sort_token_chords`).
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

private val HOMR_XML_ZERO: HomrRational = HomrRational.of(0)

internal fun isTimedSymbol(symbol: HomrEncodedSymbol): Boolean =
    symbol.rhythm.startsWith("note") || symbol.rhythm.startsWith("rest")

internal fun isGraceSymbol(symbol: HomrEncodedSymbol): Boolean = "G" in symbol.rhythm

/** In whole notes, 0 for grace notes. */
internal fun symbolLength(symbol: HomrEncodedSymbol): HomrRational = symbol.getDuration().fraction

/** homr `sort_token_chords` (chord markers join the previous chord, each chord sorted). */
internal fun sortTokenChords(symbols: List<HomrEncodedSymbol>): List<List<HomrEncodedSymbol>> {
    val chords = ArrayList<MutableList<HomrEncodedSymbol>>()
    var isInChord = false
    for (symbol in symbols) {
        if (symbol.rhythm == "chord") {
            isInChord = true
        } else if (isInChord && chords.isNotEmpty()) {
            chords.last().add(symbol)
            isInChord = false
        } else {
            chords.add(mutableListOf(symbol))
        }
    }
    // EncodedSymbol.__lt__ compares reversed str(), and Kotlin's compareTo mirrors it.
    return chords.map { chord -> chord.sorted() }
}

internal class HomrSymbolChord(
    val symbols: List<HomrEncodedSymbol>,
    var start: HomrRational = HOMR_XML_ZERO,
) {
    val rhythm: String get() = symbols.firstOrNull()?.rhythm ?: ""

    fun isBarline(): Boolean = "barline" in rhythm || "repeat" in rhythm

    fun isMultiRest(): Boolean =
        symbols.size == 1 && rhythm.startsWith("rest") && rhythm.endsWith("m")

    fun isNotes(): Boolean =
        symbols.isNotEmpty() && isTimedSymbol(symbols[0]) && !isMultiRest()

    /** Notes and rests which take time, grace notes don't. */
    fun timed(): List<HomrEncodedSymbol> =
        symbols.filter { isTimedSymbol(it) && symbolLength(it) > HOMR_XML_ZERO }

    fun intoPositions(): List<HomrSymbolChord> {
        val buckets = LinkedHashMap<String, MutableList<HomrEncodedSymbol>>()
        for (symbol in symbols) {
            buckets.getOrPut(symbol.position) { mutableListOf() }.add(symbol)
        }
        val chords = buckets.values.map { HomrSymbolChord(it, start) }
        // Voices of only rests go first.
        return chords.sortedBy { chord -> if (chord.symbols.all { it.rhythm.startsWith("rest") }) 0 else 1 }
    }
}

private val BEFORE_NOTES_ORDER = listOf("clef", "keySignature", "timeSignature")

private fun splitMixedChord(symbols: List<HomrEncodedSymbol>): List<List<HomrEncodedSymbol>> {
    val notes = symbols.filter { isTimedSymbol(it) }
    if (notes.isEmpty() || notes.size == symbols.size) return listOf(symbols)
    val others = symbols.filter { !isTimedSymbol(it) }
    val after = others.filter { "barline" in it.rhythm || "repeat" in it.rhythm }
    val before = LinkedHashMap<String, MutableList<HomrEncodedSymbol>>()
    for (s in others) {
        if (s !in after) {
            before.getOrPut(s.rhythm.split("_")[0].split("/")[0]) { mutableListOf() }.add(s)
        }
    }
    val rank = BEFORE_NOTES_ORDER.withIndex().associate { it.value to it.index }
    val ordered = before.keys.sortedBy { kind -> rank[kind] ?: BEFORE_NOTES_ORDER.size }
    val result = ArrayList<List<HomrEncodedSymbol>>()
    for (kind in ordered) result.add(before.getValue(kind))
    result.add(notes)
    for (s in after) result.add(listOf(s))
    return result
}

private fun splitMixedChords(groups: List<HomrSymbolChord>): List<HomrSymbolChord> {
    val result = ArrayList<HomrSymbolChord>()
    var splitBarline = false
    for (group in groups) {
        val parts = splitMixedChord(group.symbols)
        if (splitBarline && group.isBarline() && parts.size == 1) {
            // The barline split off the previous chord and this one are the same barline:
            // keep one, preferring a repeat or double barline over a plain barline.
            if (group.rhythm == "barline" && result.last().rhythm != "barline") {
                splitBarline = false
                continue
            }
            result.removeAt(result.size - 1)
        }
        for (part in parts) result.add(HomrSymbolChord(part))
        splitBarline = parts.size > 1 && result.last().isBarline()
    }
    return result
}

private fun setStartTimes(groups: List<HomrSymbolChord>) {
    var time = HOMR_XML_ZERO
    var sounding = ArrayList<HomrRational>()
    val voiceFree = LinkedHashMap<String, HomrRational>()
    for (group in groups) {
        if (group.isBarline()) {
            group.start = time
            time = HOMR_XML_ZERO
            sounding = ArrayList()
            voiceFree.clear()
            continue
        }
        val timed = if (group.isNotes()) group.timed() else emptyList()
        var free = HOMR_XML_ZERO
        for (s in timed) {
            val value = voiceFree[s.position]
            if (value != null && value > free) free = value
        }
        if (free > time) time = free
        sounding = sounding.filterTo(ArrayList()) { end -> end > time }
        group.start = time
        if (timed.isEmpty()) continue
        // A position can hold notes of different lengths, the shortest one frees it.
        val ordered = timed.sortedWith(Comparator { a, b -> symbolLength(b).compareTo(symbolLength(a)) })
        for (symbol in ordered) {
            voiceFree[symbol.position] = time + symbolLength(symbol)
        }
        for (symbol in timed) sounding.add(time + symbolLength(symbol))
        var min = sounding[0]
        for (end in sounding) if (end < min) min = end
        time = min
        sounding = sounding.filterTo(ArrayList()) { end -> end > time }
    }
}

internal fun groupIntoChords(voice: List<HomrEncodedSymbol>): List<HomrSymbolChord> {
    val groups = splitMixedChords(sortTokenChords(voice).map { HomrSymbolChord(it) })
    setStartTimes(groups)
    return groups
}

internal data class HomrDivisionInfo(
    val division: Int,
    /** One measure length per time signature. */
    val measureLengths: List<HomrRational>,
    /** The length of the measures before the first time signature. */
    val leadingLength: HomrRational,
)

private fun gcdLong(a: Long, b: Long): Long {
    var x = a
    var y = b
    while (y != 0L) {
        val t = x % y
        x = y
        y = t
    }
    return x
}

private fun lcmLong(a: Long, b: Long): Long {
    if (a == 0L || b == 0L) return 0L
    return kotlin.math.abs(a / gcdLong(a, b) * b)
}

internal fun divisionAndMeasureLengths(groups: List<HomrSymbolChord>): HomrDivisionInfo {
    val lengths = ArrayList<HomrRational>()
    lengths.add(HomrRational.of(1, 4))
    for (group in groups) {
        if (group.isNotes()) {
            for (symbol in group.timed()) lengths.add(symbolLength(symbol))
        }
    }
    var division = 1L
    for (d in lengths) division = lcmLong(division, d.denominator)

    val segments = ArrayList<MutableList<HomrRational>>()
    segments.add(ArrayList())
    var leading = ArrayList<HomrRational>()
    var hasTimeSignature = false
    var end = HOMR_XML_ZERO
    for (group in groups) {
        if (group.rhythm.startsWith("timeSignature")) {
            if (end > HOMR_XML_ZERO) {
                segments.last().add(end)
                end = HOMR_XML_ZERO
            }
            if (hasTimeSignature) {
                segments.add(ArrayList())
            } else {
                leading = ArrayList(segments[0])
            }
            hasTimeSignature = true
        } else if (group.isBarline()) {
            if (end > HOMR_XML_ZERO) segments.last().add(end)
            end = HOMR_XML_ZERO
        } else if (group.isNotes()) {
            var candidateEnd = end
            for (symbol in group.timed()) {
                val candidate = group.start + symbolLength(symbol)
                if (candidate > candidateEnd) candidateEnd = candidate
            }
            end = candidateEnd
        }
    }
    if (end > HOMR_XML_ZERO) segments.last().add(end)
    val allMeasures = segments.flatten()
    if (allMeasures.isEmpty()) {
        return HomrDivisionInfo(
            division.toInt(),
            List(segments.size) { HomrRational.of(1) },
            HomrRational.of(1),
        )
    }
    // A time signature without measures after it, e.g. a courtesy one at the end of a
    // system, belongs to the measures of the next one.
    val result = ArrayList<HomrRational>()
    var following = medianRat(allMeasures)
    for (segment in segments.reversed()) {
        if (segment.isNotEmpty()) following = medianRat(segment)
        result.add(following)
    }
    result.reverse()
    val leadingLength = if (leading.isNotEmpty()) medianRat(leading) else result[0]
    return HomrDivisionInfo(division.toInt(), result, leadingLength)
}

/**
 * Beats and beat type of a time signature token, e.g. timeSignature3/4. Without a
 * numerator, e.g. timeSignature/4, the beats come from the measure length.
 */
internal fun timeSignatureOf(rhythm: String, measureLength: HomrRational): Pair<Int, Int> {
    val parts = rhythm.removePrefix("timeSignature").split("/", limit = 2)
    val numerator = parts[0]
    val denominator = parts[1].toInt()
    if (numerator.isNotEmpty()) return numerator.toInt() to denominator
    for (candidate in listOf(denominator, 2 * denominator, 4 * denominator)) {
        val beats = measureLength * HomrRational.of(candidate.toLong())
        if (beats.denominator == 1L && candidate <= 16) {
            return maxOf(beats.numerator.toInt(), 1) to candidate
        }
    }
    // An unusual length, likely a wrong estimate.
    return maxOf(homrXmlRoundHalfEven(measureLength * HomrRational.of(denominator.toLong())), 1) to denominator
}

/** Whether a time signature comes before the first note, rest or barline. */
internal fun startsWithTimeSignature(groups: List<HomrSymbolChord>): Boolean {
    for (group in groups) {
        val rhythm = group.rhythm
        if (rhythm.startsWith("timeSignature")) return true
        if (rhythm.startsWith("note") || rhythm.startsWith("rest") || rhythm.startsWith("measureRest") ||
            group.isBarline()
        ) {
            return false
        }
    }
    return false
}

internal fun timeSignatureLength(time: HomrTimeSignature?): HomrRational? {
    if (time == null) return null
    if (time.beatType == 0) return null
    val result = HomrRational.of(time.beats.toLong(), time.beatType.toLong())
    return if (result > HOMR_XML_ZERO) result else null
}
