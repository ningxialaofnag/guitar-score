/*
 * Kotlin port of homr 1.0.0 vocab cleanup (remove_duplicated_symbols) and
 * triplet_restoration.py (restore_unmarked_triplets).
 *
 * Derived from homr 1.0.0 (AGPL-3.0-or-later, app permission).
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Additional permission: homr app permission (core/omr/LICENSE-HOMR.md)
 */
package com.guitarscore.core.omr.homr

private fun HomrRational.gt(other: HomrRational): Boolean = toDouble() > other.toDouble()
private fun HomrRational.lt(other: HomrRational): Boolean = toDouble() < other.toDouble()
private fun HomrRational.absValue(): HomrRational =
    if (numerator < 0) HomrRational(-numerator, denominator) else this

private fun cleanupGroupIntoChords(symbols: List<HomrEncodedSymbol>): MutableList<MutableList<HomrEncodedSymbol>> {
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
    return chords
}

private fun cleanupFlattenChords(chords: List<List<HomrEncodedSymbol>>): List<HomrEncodedSymbol> {
    val result = ArrayList<HomrEncodedSymbol>()
    for (chord in chords) {
        var isInChord = false
        for (symbol in chord) {
            if (isInChord) result.add(HomrEncodedSymbol("chord"))
            result.add(symbol)
            isInChord = true
        }
    }
    return result
}

private fun cleanupGroupIntoMeasures(chords: List<List<HomrEncodedSymbol>>): List<List<List<HomrEncodedSymbol>>> {
    val measures = ArrayList<MutableList<List<HomrEncodedSymbol>>>()
    var current = ArrayList<List<HomrEncodedSymbol>>()
    for (chord in chords) {
        current.add(chord)
        if (chord.isNotEmpty() && ("barline" in chord[0].rhythm || "repeat" in chord[0].rhythm)) {
            measures.add(current)
            current = ArrayList()
        }
    }
    if (current.isNotEmpty()) measures.add(current)
    return measures
}

private fun cleanupDurationOfMeasure(measure: List<List<HomrEncodedSymbol>>): HomrRational {
    var total = HomrRational.of(0)
    for (chord in measure) {
        var duration = HomrRational.of(0)
        for (symbol in chord) {
            if (!symbol.rhythm.startsWith("note") && !symbol.rhythm.startsWith("rest")) continue
            val fraction = symbol.getDuration().fraction
            if (fraction.gt(HomrRational.of(0)) && (fraction.lt(duration) || duration.numerator == 0L)) {
                duration = fraction
            }
        }
        total += duration
    }
    return total
}

private fun cleanupTypicalDurationOfMeasures(measures: List<List<List<HomrEncodedSymbol>>>): HomrRational {
    if (measures.isEmpty()) return HomrRational.of(0)
    val sorted = measures.map { cleanupDurationOfMeasure(it) }.sortedBy { it.toDouble() }
    return sorted[sorted.size / 2]
}

private fun cleanupFixOverEagerTuplets(chordsIn: List<List<HomrEncodedSymbol>>): List<List<HomrEncodedSymbol>> {
    val measures = cleanupGroupIntoMeasures(chordsIn)
    val mean = cleanupTypicalDurationOfMeasures(measures)
    val result = ArrayList<List<HomrEncodedSymbol>>()
    for (measure in measures) {
        if (cleanupDurationOfMeasure(measure).lt(mean)) {
            for (chord in measure) result.add(chord.map { it.removeTuplet() })
        } else {
            result.addAll(measure)
        }
    }
    return result
}

private fun cleanupOnlyKeepLowerStaffIfThereIsAClef(chords: List<List<HomrEncodedSymbol>>): List<List<HomrEncodedSymbol>> {
    var hasLowerClef = false
    var lineStart = 0
    val allResults = ArrayList<List<HomrEncodedSymbol>>()
    for ((i, chord) in chords.withIndex()) {
        if (chord.any { it.rhythm == "newline" }) {
            hasLowerClef = false
            lineStart = i + 1
        }
        val result = ArrayList<HomrEncodedSymbol>()
        for (symbol in chord) {
            if (hasLowerClef) {
                result.add(symbol)
            } else if (i - lineStart < 5 && symbol.rhythm.startsWith("clef") && HomrVocabulary.isLowerPosition(symbol.position)) {
                hasLowerClef = true
                result.add(symbol)
            } else {
                result.add(symbol.toUpperPosition())
            }
        }
        allResults.add(result)
    }
    return allResults
}

private fun cleanupRemoveDuplicatedPitches(
    chord: List<HomrEncodedSymbol>,
    keepDuplicateNotes: Boolean = false,
): List<HomrEncodedSymbol> {
    if (chord.size <= 1 || !(chord[0].rhythm.startsWith("note") || chord[0].rhythm.startsWith("rest"))) return chord
    val byPitch = LinkedHashMap<String, HomrEncodedSymbol>()
    val order = ArrayList<String>()
    val kept = ArrayList<HomrEncodedSymbol>()
    for (symbol in chord) {
        val key = symbol.pitch + " " + symbol.position
        if (key in byPitch) {
            // 第 37 批：多声部同度（两个声部同一音高、同一时刻）在谱面上是两个符头，
            // 解码器会输出两条同音同位置的 note token；homr 的 remove_duplicated_symbols
            // 会丢掉其中一条，GAPS 20 页因此少 82 个音（93 个缺失音里的 88%）。
            // 开启时保留这些 note token（休止符仍去重），由 MusicXML 生成器按声部分配。
            // 默认关闭以保持对 homr 参考行为的严格对照。
            if (keepDuplicateNotes && symbol.rhythm.startsWith("note")) {
                kept.add(symbol)
                continue
            }
            // Reference keeps the first occurrence (it writes to by_pitch[pitch], not [key]).
            if (symbol.getDuration().fraction.gt(byPitch[key]!!.getDuration().fraction)) {
                byPitch[symbol.pitch] = symbol
            }
        } else {
            byPitch[key] = symbol
            order.add(key)
            kept.add(symbol)
        }
    }
    if (keepDuplicateNotes) return kept
    return order.map { byPitch[it]!! }
}

private fun cleanupRemoveRedundantClefsKeysAndTimeSignatures(chords: List<List<HomrEncodedSymbol>>): List<List<HomrEncodedSymbol>> {
    var clefUpper = ""
    var clefLower = ""
    var key = ""
    var time = ""
    val resultChords = ArrayList<List<HomrEncodedSymbol>>()
    for (chord in chords) {
        val result = ArrayList<HomrEncodedSymbol>()
        for (symbol in chord) {
            when {
                symbol.rhythm.startsWith("clef") -> {
                    if (HomrVocabulary.isUpperOrHasNoPosition(symbol.position)) {
                        if (symbol.rhythm != clefUpper) {
                            clefUpper = symbol.rhythm
                            result.add(symbol)
                        }
                    } else if (symbol.rhythm != clefLower) {
                        clefLower = symbol.rhythm
                        result.add(symbol)
                    }
                }
                symbol.rhythm.startsWith("keySignature") -> {
                    if (symbol.rhythm != key) { key = symbol.rhythm; result.add(symbol) }
                }
                symbol.rhythm.startsWith("timeSignature") -> {
                    if (symbol.rhythm != time) { time = symbol.rhythm; result.add(symbol) }
                }
                else -> result.add(symbol)
            }
        }
        resultChords.add(result)
    }
    return resultChords
}

object HomrSymbolCleanup {
    /**
     * remove_duplicated_symbols (vocabulary.py).
     *
     * [keepDuplicateNotes]（第 37 批）保留同一和弦内同音高、同位置的重复 note token，
     * 用于恢复多声部同度的第二个音；默认 false 与 homr 参考一致。
     */
    fun removeDuplicatedSymbols(
        symbols: List<HomrEncodedSymbol>,
        cleanupTuplets: Boolean = true,
        keepDuplicateNotes: Boolean = false,
    ): List<HomrEncodedSymbol> {
        var chords = cleanupGroupIntoChords(symbols)
        if (cleanupTuplets) {
            chords = cleanupFixOverEagerTuplets(chords).mapTo(ArrayList()) { it.toMutableList() }
            chords = cleanupOnlyKeepLowerStaffIfThereIsAClef(chords).mapTo(ArrayList()) { it.toMutableList() }
        }
        chords = chords.map { cleanupRemoveDuplicatedPitches(it, keepDuplicateNotes).toMutableList() }.toMutableList()
        chords = cleanupRemoveRedundantClefsKeysAndTimeSignatures(chords).mapTo(ArrayList()) { it.toMutableList() }
        return cleanupFlattenChords(chords)
    }

    /** sort_token_chords (vocabulary.py); keeps chord marker optionally. */
    fun sortTokenChords(symbols: List<HomrEncodedSymbol>, keepChordSymbol: Boolean = false): List<List<HomrEncodedSymbol>> {
        val chords = ArrayList<MutableList<HomrEncodedSymbol>>()
        var isInChord = false
        for (symbol in symbols) {
            if (symbol.rhythm == "chord") {
                isInChord = true
            } else if (isInChord && chords.isNotEmpty()) {
                if (keepChordSymbol) chords.last().add(HomrEncodedSymbol("chord"))
                chords.last().add(symbol)
                isInChord = false
            } else {
                chords.add(mutableListOf(symbol))
            }
        }
        return chords.map { chord -> chord.sorted() }
    }

    // ---- triplet_restoration.py ----

    private val PLAIN = Regex("(note|rest)_(4|8|16|32|64)$")
    private const val MAX_THREES_IN_A_ROW = 4
    private const val MIN_TRIPLETS_ON_A_PAGE = 3
    private const val MAX_MEASURE_LENGTH = 2

    private fun asTriplet(symbol: HomrEncodedSymbol): HomrEncodedSymbol {
        val m = PLAIN.matchEntire(symbol.rhythm) ?: return symbol
        val dur = m.groupValues[2].toInt()
        return symbol.copy(rhythm = "${m.groupValues[1]}_${dur * 3 / 2}")
    }

    private class TripletNote(val voice: String, val duration: HomrRational, val index: Int)

    private fun splitIntoMeasures(symbols: List<HomrEncodedSymbol>): List<List<List<TripletNote>>> {
        val measures = ArrayList<MutableList<List<TripletNote>>>()
        measures.add(ArrayList())
        for (chord in sortTokenChords(symbols)) {
            val rhythm = chord[0].rhythm
            if ("barline" in rhythm || "repeat" in rhythm) {
                measures.add(ArrayList())
            } else if ((rhythm.startsWith("note") || rhythm.startsWith("rest")) && !rhythm.endsWith("m")) {
                val notes = ArrayList<TripletNote>()
                for (symbol in chord) {
                    if (symbol.rhythm.startsWith("note") || symbol.rhythm.startsWith("rest")) {
                        notes.add(TripletNote(symbol.position, symbol.getDuration().fraction, symbols.indexOfFirst { it === symbol }))
                    }
                }
                measures.last().add(notes)
            }
        }
        return measures
    }

    private fun play(measure: List<List<TripletNote>>, triplets: Set<Int>): List<Pair<HomrRational, List<Pair<String, HomrRational>>>> {
        val result = ArrayList<Pair<HomrRational, List<Pair<String, HomrRational>>>>()
        var clock = HomrRational.of(0)
        val sounding = ArrayList<HomrRational>()
        for (chord in measure) {
            val notes = ArrayList<Pair<String, HomrRational>>()
            for (note in chord) {
                var played = note.duration
                if (note.index in triplets) played = played * HomrRational.of(2, 3)
                if (played.gt(HomrRational.of(0))) notes.add(note.voice to (clock + played))
            }
            result.add(clock to notes)
            if (notes.isNotEmpty()) {
                sounding.addAll(notes.map { it.second })
                clock = sounding.filter { it.gt(clock) }.minByOrNull { it.toDouble() }!!
                sounding.removeAll { !it.gt(clock) }
            }
        }
        return result
    }

    private fun countBreaks(measure: List<List<TripletNote>>, triplets: Set<Int> = emptySet()): Pair<Int, HomrRational> {
        val endOfVoice = LinkedHashMap<String, HomrRational>()
        var breaks = 0
        var size = HomrRational.of(0)
        for ((start, notes) in play(measure, triplets)) {
            val ends = LinkedHashMap<String, HomrRational>()
            for ((voice, end) in notes) {
                val prev = ends[voice]
                ends[voice] = if (prev == null || end.gt(prev)) end else prev
            }
            for ((voice, end) in ends) {
                val before = endOfVoice[voice]
                if (before != null && before != start) {
                    breaks++
                    val diff = start + HomrRational(-before.numerator, before.denominator)
                    size += diff.absValue()
                }
            }
            endOfVoice.putAll(ends)
        }
        if (endOfVoice.isNotEmpty()) {
            val endOfMeasure = endOfVoice.values.maxByOrNull { it.toDouble() }!!
            for (end in endOfVoice.values) if (end != endOfMeasure) {
                breaks++
                size += endOfMeasure + HomrRational(-end.numerator, end.denominator)
            }
        }
        return breaks to size
    }

    private fun getLength(measure: List<List<TripletNote>>): HomrRational {
        val ends = play(measure, emptySet()).flatMap { it.second.map { e -> e.second } }
        return ends.maxByOrNull { it.toDouble() } ?: HomrRational.of(0)
    }

    private class Three(val indices: Set<Int>, val offBeat: Boolean)

    private fun findSingleThrees(measure: List<List<TripletNote>>, symbols: List<HomrEncodedSymbol>): LinkedHashMap<String, Three> {
        // key = places joined + "|" + value
        val found = LinkedHashMap<String, Pair<MutableSet<Int>, Boolean>>()
        val voices = measure.flatMap { chord -> chord.map { it.voice } }.toSet().sorted()
        for (voice in voices) {
            val chords = ArrayList<Pair<Int, List<Int>>>()
            for ((place, chord) in measure.withIndex()) {
                val indices = chord.filter { it.voice == voice }.map { it.index }
                if (indices.isNotEmpty()) chords.add(place to indices)
            }
            val values = ArrayList<String?>()
            for ((_, indices) in chords) {
                val matches = indices.map { PLAIN.matchEntire(symbols[it].rhythm) }
                val plain = matches.mapNotNull { it?.groupValues?.get(2) }.toSet()
                values.add(if (matches.all { it != null } && plain.size == 1) plain.first() else null)
            }
            var startOfRun = 0
            for (i in values.indices) {
                val value = values[i]
                if (i > 0 && (value == null || value != values[i - 1])) startOfRun = i
                if (value == null || i + 2 >= values.size || values[i] != value || values[i + 1] != value || values[i + 2] != value) continue
                val inVoice = chords.subList(i, i + 3).flatMap { it.second }
                if (!inVoice.any { symbols[it].rhythm.startsWith("note") }) continue
                val places = chords.subList(i, i + 3).joinToString(",") { it.first.toString() }
                val key = "$places|$value"
                val existing = found[key]
                val offBeat = (i - startOfRun) % 3 != 0
                if (existing == null) found[key] = inVoice.toMutableSet() to offBeat
                else {
                    existing.first.addAll(inVoice)
                    found[key] = existing.first to (existing.second || offBeat)
                }
            }
        }
        val result = LinkedHashMap<String, Three>()
        for ((k, v) in found) result[k] = Three(v.first, v.second)
        return result
    }

    private fun addFollowingThree(
        inARow: Map<String, Three>, single: Map<String, Three>,
        measure: List<List<TripletNote>>, symbols: List<HomrEncodedSymbol>,
    ): LinkedHashMap<String, Three> {
        val longer = LinkedHashMap<String, Three>()
        for ((key, value) in inARow) {
            val bar = key.lastIndexOf('|')
            val places = key.substring(0, bar).split(",").filter { it.isNotEmpty() }.map { it.toInt() }
            val noteValue = key.substring(bar + 1)
            val voices = value.indices.map { symbols[it].position }.toSet()
            var nextPlace: Int? = null
            for (place in places.last() + 1 until measure.size) {
                if (measure[place].any { it.voice in voices }) { nextPlace = place; break }
            }
            for ((nextKey, nextThree) in single) {
                val nbar = nextKey.lastIndexOf('|')
                val nextPlaces = nextKey.substring(0, nbar).split(",").filter { it.isNotEmpty() }.map { it.toInt() }
                val nextValue = nextKey.substring(nbar + 1)
                if (nextValue == noteValue && nextPlaces.isNotEmpty() && nextPlaces[0] == nextPlace &&
                    value.indices.intersect(nextThree.indices).isEmpty() &&
                    nextThree.indices.map { symbols[it].position }.toSet() == voices
                ) {
                    val newPlaces = (places + nextPlaces).joinToString(",")
                    longer["$newPlaces|$noteValue"] = Three(value.indices + nextThree.indices, value.offBeat)
                }
            }
        }
        return longer
    }

    private fun findThrees(measure: List<List<TripletNote>>, symbols: List<HomrEncodedSymbol>): List<Three> {
        val single = findSingleThrees(measure, symbols)
        val threes = ArrayList<Three>()
        val seen = HashSet<Set<Int>>()
        fun addAll(map: Map<String, Three>) {
            for (t in map.values) if (seen.add(t.indices)) threes.add(t)
        }
        addAll(single)
        var inARow = single
        repeat(MAX_THREES_IN_A_ROW - 1) {
            inARow = addFollowingThree(inARow, single, measure, symbols)
            addAll(inARow)
        }
        return threes.sortedWith(compareBy<Three> { t -> t.indices.sorted().joinToString(",") { it.toString().padStart(8, '0') } })
    }

    private fun chooseTriplets(measure: List<List<TripletNote>>, symbols: List<HomrEncodedSymbol>): List<Set<Int>> {
        val chosen = ArrayList<Set<Int>>()
        var triplets: Set<Int> = emptySet()
        var breaks = countBreaks(measure, triplets)
        if (breaks.first == 0 || getLength(measure).gt(HomrRational.of(MAX_MEASURE_LENGTH.toLong()))) return emptyList()
        val threes = findThrees(measure, symbols)
        while (true) {
            data class Trial(val breaks: Pair<Int, HomrRational>, val offBeat: Boolean, val sorted: List<Int>, val indices: Set<Int>)
            val trials = threes.filter { it.indices.intersect(triplets).isEmpty() }.map { t ->
                Trial(countBreaks(measure, triplets + t.indices), t.offBeat, t.indices.sorted(), t.indices)
            }
            if (trials.isEmpty()) break
            val best = trials.minWithOrNull(compareBy<Trial>({ it.breaks.first }, { it.breaks.second.toDouble() }, { it.offBeat }, { it.sorted.joinToString(",") }))!!
            if (best.breaks.first >= breaks.first) break
            chosen.add(best.indices)
            triplets = triplets + best.indices
            breaks = best.breaks
        }
        return chosen
    }

    private fun noteValue(symbols: List<HomrEncodedSymbol>, indices: Set<Int>): String =
        symbols[indices.min()].rhythm.split("_")[1]

    /** restore_unmarked_triplets (triplet_restoration.py). */
    fun restoreUnmarkedTriplets(symbols: List<HomrEncodedSymbol>): List<HomrEncodedSymbol> {
        val measures = splitIntoMeasures(symbols)
        val chosen = measures.map { chooseTriplets(it, symbols) }
        val shown = HashMap<String, Int>()
        for (inMeasure in chosen) for (indices in inMeasure) {
            val v = noteValue(symbols, indices)
            shown[v] = (shown[v] ?: 0) + 1
        }
        val triplets = HashSet<Int>()
        for (inMeasure in chosen) for (indices in inMeasure) {
            if ((shown[noteValue(symbols, indices)] ?: 0) >= MIN_TRIPLETS_ON_A_PAGE) triplets.addAll(indices)
        }
        return symbols.mapIndexed { i, s -> if (i in triplets) asTriplet(s) else s }
    }

    /** parse_staffs._clean_up_voice. */
    fun cleanUpVoice(symbols: List<HomrEncodedSymbol>, keepDuplicateNotes: Boolean = false): List<HomrEncodedSymbol> =
        restoreUnmarkedTriplets(removeDuplicatedSymbols(symbols, keepDuplicateNotes = keepDuplicateNotes))
}
