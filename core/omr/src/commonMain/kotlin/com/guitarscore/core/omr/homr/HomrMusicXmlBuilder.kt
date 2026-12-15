/*
 * Kotlin port of homr's MusicXML PartBuilder (tokens -> model).
 *
 * Derived from homr (https://github.com/liebharc/homr) 1.0.0,
 * `homr/music_xml/builder.py` (PartBuilder and its handlers).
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

private val HOMR_XML_ZERO_2: HomrRational = HomrRational.of(0)

private fun getStaff(symbol: HomrEncodedSymbol): Int =
    if (HomrVocabulary.isLowerPosition(symbol.position)) 2 else 1

/** Voice numbers are part-global: staff 1 has voices 1-4, staff 2 voices 5-8. */
internal fun getXmlVoice(staffNum: Int, rhythmicLayer: Int): Int = (staffNum - 1) * 4 + rhythmicLayer + 1

internal fun kindOf(group: HomrSymbolChord): String {
    val symbol = group.symbols[0]
    val rhythm = symbol.rhythm
    if (rhythm.startsWith("note") || rhythm.startsWith("rest")) {
        return if (group.symbols.size == 1 && rhythm.endsWith("m")) "multi_rest" else "notes"
    }
    if (rhythm == "measureRest" || rhythm == "newline") return rhythm
    for (prefix in listOf("clef", "keySignature", "timeSignature")) {
        if (rhythm.startsWith(prefix)) return prefix
    }
    if (group.isBarline()) return "barline"
    if (rhythm.startsWith("voltaStart") || rhythm.startsWith("voltaStop") ||
        rhythm.startsWith("voltaDiscontinue")
    ) {
        return "volta"
    }
    if (rhythm.startsWith("dynamic") || rhythm.startsWith("octaveShift") ||
        symbol.articulation.startsWith("dynamic")
    ) {
        return "marking"
    }
    return "unsupported"
}

internal class HomrPartBuilder(
    private val voice: List<HomrEncodedSymbol>,
    private val part: HomrXmlPart,
    metronome: HomrXmlMetronome?,
    inherited: HomrTimeSignature?,
    /** Keep the written pitch for clef-octave-change (standard MusicXML); see generateHomrMusicXml. */
    private val normalizeClefOctaves: Boolean = false,
    /**
     * Guitar rule: a plain treble clef (G2 without an octave mark) is an 8vb clef,
     * i.e. the written pitch sounds an octave lower. Only effective together with
     * [normalizeClefOctaves], which keeps the note pitch written; a raw homr token
     * list has no note-octave value to distinguish.
     */
    private val assumeGuitarOctaveClef: Boolean = false,
) {
    private val groups: List<HomrSymbolChord> = groupIntoChords(voice)
    private val divisionInfo: HomrDivisionInfo = divisionAndMeasureLengths(groups)
    private val division: Int = divisionInfo.division
    private val nominators: List<HomrRational> = divisionInfo.measureLengths
    private val leadingLength: HomrRational = divisionInfo.leadingLength
    private var nominator: HomrRational = leadingLength
    private var inheritedTime: HomrTimeSignature? = inherited
    private var beats: Int = 4 * DURATION_OF_QUARTER
    private var timeSignatureNo: Int = 0
    private var voltaNumber: Int = 1
    private var lastVoltaMeasure: Int = -10
    private val clefOctaves: MutableMap<Int, Int> = LinkedHashMap()
    private val shiftOctaves: MutableMap<Int, Int> = LinkedHashMap()
    private var time: Int = 0
    private var restMeasures: Int = 0
    private var measure: HomrXmlMeasure = HomrXmlMeasure(1)

    init {
        // Without a printed time signature at its start, a page continues in the previous
        // page's one.
        val inheritedLength = timeSignatureLength(inherited)
        if (inheritedLength != null && !startsWithTimeSignature(groups)) {
            nominator = inheritedLength
        } else {
            inheritedTime = null
        }
        part.divisions = division / 4
        if (metronome != null) measure.items.add(metronome)
    }

    fun build(): List<HomrXmlMeasure> {
        for (index in groups.indices) {
            val group = groups[index]
            time = divisions(group.start, minimum = 0)
            when (val kind = kindOf(group)) {
                "notes" -> onNotes(group)
                "multi_rest" -> onMultiRest(group)
                "measureRest" -> onMeasureRest(group)
                "newline" -> onNewline(group, index)
                "clef" -> onClef(group)
                "keySignature" -> onKey(group)
                "timeSignature" -> onTime(group)
                "barline" -> onBarline(group)
                "volta" -> onVolta(group)
                "marking" -> onMarking(group)
                else -> {
                    // homr logs "Symbol isn't supported yet" for `kind == "unsupported"`.
                    if (kind != "unsupported") Unit
                }
            }
        }
        val measures = part.measures
        if (measure.hasNotes() || measures.isEmpty()) {
            stopOctaveShifts(measure)
            closeMeasure()
        } else {
            stopOctaveShifts(measures.last())
        }
        if (measures[0].items.none { it is HomrXmlTime }) {
            val inherited = inheritedTime
            if (inherited != null) {
                measures[0].items.add(HomrXmlTime(inherited.beats.toString(), inherited.beatType.toString()))
            } else {
                val (beats, beatType) = timeSignatureOf("timeSignature/4", leadingLength)
                measures[0].items.add(HomrXmlTime(beats.toString(), beatType.toString()))
            }
        }
        return measures
    }

    private fun closeMeasure() {
        markWholeMeasureRests()
        part.measures.add(measure)
        // MusicXML writes a multi-measure rest as that many measures.
        var number = measure.number
        repeat(restMeasures.coerceAtLeast(0)) {
            number += 1
            val filler = HomrXmlMeasure(number, isRestFiller = true)
            addMeasureRests(filler)
            part.measures.add(filler)
        }
        restMeasures = 0
        measure = HomrXmlMeasure(number + 1)
    }

    private fun closeOrReuseMeasure(): HomrXmlMeasure? {
        if (measure.hasNotes()) return measure
        return part.measures.lastOrNull()
    }

    private fun onNotes(group: HomrSymbolChord) {
        for (chord in group.intoPositions()) {
            measure.items.addAll(noteChord(chord))
        }
    }

    private fun onMultiRest(group: HomrSymbolChord) {
        if (measure.items.any { it is HomrXmlMultipleRest }) return
        val duration = group.symbols[0].rhythm.split("_")[1].replace("m", "").toInt()
        measure.items.add(HomrXmlMultipleRest(duration, time))
        if (duration > 0) {
            addMeasureRests(measure)
            restMeasures = duration - 1
        }
    }

    private fun onMeasureRest(group: HomrSymbolChord) {
        for (rest in group.symbols.sortedBy { getStaff(it) }) {
            measure.items.add(measureRest(getStaff(rest), rest))
        }
    }

    private fun onNewline(group: HomrSymbolChord, index: Int) {
        // An octave shift ends with its staff, the next staff repeats it if it continues.
        stopOctaveShifts(measure)
        if (index != groups.size - 1) {
            measure.items.add(HomrXmlNewSystem(time))
        }
    }

    private fun onClef(group: HomrSymbolChord) {
        for (clef in group.symbols) {
            if (clef.rhythm.startsWith("clef")) {
                val signAndLine = clef.rhythm.split("_")[1]
                val octaves = HomrVocabulary.octavesOfClef(clef.rhythm)
                val emittedOctaves = if (
                    normalizeClefOctaves && assumeGuitarOctaveClef &&
                    signAndLine == "G2" && octaves == 0
                ) {
                    -1
                } else {
                    octaves
                }
                val staff = getStaff(clef)
                val clefItem = HomrXmlClef(
                    staff = staff,
                    sign = signAndLine[0].toString(),
                    line = signAndLine[1].toString(),
                    octaveChange = emittedOctaves,
                    time = time,
                )
                measure.items.add(clefItem)
                clefOctaves[staff] = octaves
            }
        }
    }

    private fun onKey(group: HomrSymbolChord) {
        val fifths = group.symbols[0].rhythm.split("_")[1].toInt()
        measure.items.add(HomrXmlKey(fifths, time = time))
    }

    private fun onTime(group: HomrSymbolChord) {
        nominator = nominators[minOf(timeSignatureNo, nominators.size - 1)]
        timeSignatureNo += 1
        val (beats, denominator) = timeSignatureOf(group.symbols[0].rhythm, nominator)
        this.beats = beats
        nominator = HomrRational.of(beats.toLong(), denominator.toLong())
        measure.items.add(HomrXmlTime(beats.toString(), denominator.toString(), time))
    }

    private fun onBarline(group: HomrSymbolChord) {
        val rhythm = group.rhythm
        val (right, left) = repeatSigns(rhythm)
        if (right != null) {
            val is_empty_pickup = "barline" in rhythm && part.measures.isEmpty()
            val ending = if (is_empty_pickup) measure else closeOrReuseMeasure()
            if (ending != null && right.isNotEmpty()) {
                addSigns(ending.barline("right"), right)
            }
            if (ending === measure) {
                closeMeasure()
            }
        } else if (measure.hasNotes()) {
            closeMeasure() // the repeated section starts with the next measure
        }
        if (left.isNotEmpty()) {
            addSigns(measure.barline("left"), left)
        }
    }

    private fun onVolta(group: HomrSymbolChord) {
        if (group.rhythm.startsWith("voltaStart")) {
            if (measure.number == lastVoltaMeasure + 1) {
                voltaNumber += 1
            } else {
                voltaNumber = 1
            }
            measure.barline("left").children.add(HomrXmlEnding("start", voltaNumber))
            return
        }
        // A stop comes after the barline which ended the volta's last measure.
        val stopped = closeOrReuseMeasure()
        if (stopped != null) {
            lastVoltaMeasure = stopped.number
            val kind = if (group.rhythm.startsWith("voltaStop")) "stop" else "discontinue"
            stopped.barline("right").children.add(HomrXmlEnding(kind, voltaNumber))
        }
    }

    private fun onMarking(group: HomrSymbolChord) {
        for (marking in group.symbols) {
            if (marking.rhythm.startsWith("octaveShift")) {
                octaveShift(marking)
            } else {
                dynamic(marking)
            }
        }
    }

    private fun divisions(duration: HomrRational, minimum: Int = 1): Int {
        val scaled = duration * HomrRational.of(division.toLong())
        return maxOf(minimum, scaled.toIntTrunc())
    }

    private fun measureRest(staff: Int, sourceSymbol: HomrEncodedSymbol? = null): HomrXmlNote = HomrXmlNote(
        staff = staff,
        voice = 1,
        isMeasureRest = true,
        duration = divisions(nominator),
        sourceSymbol = sourceSymbol,
    )

    private fun markWholeMeasureRests() {
        for (staff in measure.notes().map { it.staff }.toSet()) {
            val notes = measure.notes().filter { it.staff == staff && !it.isGrace }
            if (notes.size != 1) continue
            val rest = notes[0]
            val isWholeRest = rest.isRest && rest.type == "whole" && rest.dots == 0
            if (isWholeRest && rest.timeModification == null) {
                rest.isMeasureRest = true
                rest.start = 0
                rest.duration = divisions(nominator)
            }
        }
    }

    private fun addMeasureRests(target: HomrXmlMeasure) {
        val staffs = if (part.hasTwoStaves) listOf(1, 2) else listOf(1)
        for (staff in staffs) target.items.add(measureRest(staff))
    }

    private fun dynamic(symbol: HomrEncodedSymbol) {
        val marks = ArrayList<Pair<String, String?>>()
        if (symbol.rhythm.startsWith("dynamic")) {
            val name = symbol.rhythm.split("_", limit = 2).getOrElse(1) { "" }
            // dynamic_empty is a modifier-only marking (e.g. "più"), not a MusicXML element.
            if (name != "empty") marks.add(name to null)
        }
        if (symbol.articulation.startsWith("dynamic")) {
            val modifier = symbol.articulation.split("_", limit = 2).getOrElse(1) { "" }
            marks.add("other-dynamics" to modifier.replace("piu", "più"))
        }
        if (marks.isNotEmpty()) {
            measure.items.add(HomrXmlDynamics(getStaff(symbol), marks, time))
        }
    }

    private fun octaveShift(symbol: HomrEncodedSymbol) {
        val staff = getStaff(symbol)
        if ((shiftOctaves[staff] ?: 0) != 0) {
            measure.items.add(HomrXmlOctaveShift(staff, "stop", "above", time))
            shiftOctaves[staff] = 0
        }
        if (symbol.rhythm == HomrVocabulary.OCTAVE_SHIFT_STOP) return
        val octaves = HomrVocabulary.octavesOfShift(symbol.rhythm)
        if (octaves == 0) return
        // MusicXML names the direction in which the notes are printed: 8va is down.
        val (shiftType, placement) = if (octaves > 0) "down" to "above" else "up" to "below"
        measure.items.add(HomrXmlOctaveShift(staff, shiftType, placement, time))
        shiftOctaves[staff] = octaves
    }

    private fun stopOctaveShifts(target: HomrXmlMeasure) {
        // A shift stops after the last note of its measure.
        for ((staff, octaves) in shiftOctaves) {
            if (octaves != 0) {
                target.items.add(HomrXmlOctaveShift(staff, "stop", "above", target.end()))
            }
        }
        shiftOctaves.clear()
    }

    private fun noteChord(chord: HomrSymbolChord): List<HomrXmlNote> {
        val start = divisions(chord.start, minimum = 0)
        val result = ArrayList<HomrXmlNote>()
        for ((layer, entry) in groupNotes(chord.symbols).withIndex()) {
            val (layerDuration, symbols) = entry
            val notes = symbols.filter { it.pitch != HomrVocabulary.EMPTY && it.pitch != HomrVocabulary.NONOTE }
            val rests = symbols.filter { it.pitch == HomrVocabulary.EMPTY || it.pitch == HomrVocabulary.NONOTE }
            for ((i, note) in notes.withIndex()) {
                result.add(note(note, layer, i > 0, start))
            }
            // A grace note without pitch would be a rest which takes no time.
            if (rests.isNotEmpty() && layerDuration > HOMR_XML_ZERO_2) {
                result.add(note(rests[0], layer, false, start))
            }
        }
        return result
    }

    private fun note(symbol: HomrEncodedSymbol, layer: Int, isChord: Boolean, start: Int): HomrXmlNote {
        val staff = getStaff(symbol)
        val duration = symbol.getDuration()
        val voice = getXmlVoice(staff, layer)
        val note = HomrXmlNote(staff = staff, voice = voice, isChord = isChord, start = start)
        note.sourceSymbol = symbol
        note.isGrace = "G" in symbol.rhythm
        note.position = symbol.position
        if (symbol.pitch == HomrVocabulary.EMPTY) {
            note.isMeasureRest = duration.fraction.numerator == 0L
        } else if (symbol.pitch == HomrVocabulary.NONOTE) {
            // homr: WARNING note without pitch
        } else {
            val clefOctave = if (normalizeClefOctaves) 0 else (clefOctaves[staff] ?: 0)
            val octaves = clefOctave + (shiftOctaves[staff] ?: 0)
            val sounding = HomrVocabulary.transposeOctaves(symbol.pitch, octaves)
            note.pitch = HomrXmlPitch(sounding[0].toString(), sounding.substring(1))
            if (symbol.lift == HomrVocabulary.NONOTE) {
                // homr: WARNING note with invalid lift
            } else if (symbol.lift != HomrVocabulary.EMPTY) {
                note.pitch!!.alter = HOMR_LIFT_TO_ALTER.getValue(symbol.lift)
            }
        }
        if (note.isGrace) {
            note.type = HOMR_DURATION_NAMES.getValue(duration.kern)
        } else if (duration.fraction.numerator > 0L) {
            val scaled = duration.fraction * HomrRational.of(division.toLong())
            note.duration = maxOf(1, scaled.toIntTrunc())
            note.type = HOMR_DURATION_NAMES.getValue(if (duration.kern == 0) 1 else duration.kern)
        } else {
            note.duration = beats
            note.type = HOMR_DURATION_NAMES.getValue(0)
        }
        note.dots = duration.dots
        if (duration.actualNotes != duration.normalNotes) {
            note.timeModification = duration.actualNotes to duration.normalNotes
        }
        val (slurs, beam) = splitSlurAndBeam(symbol.slur)
        if (beam in HomrVocabulary.BEAMS && note.pitch != null) {
            note.beamState = HOMR_BEAMS_TO_XML.getValue(beam)
        }
        addArticulations(note, symbol.articulation)
        addSlurs(note, slurs, staff)
        val imageCoordinates = symbol.imageCoordinates
        if (imageCoordinates != null) {
            note.imagePosition = homrXmlRoundHalfEven(imageCoordinates.first.toDouble()) to
                homrXmlRoundHalfEven(imageCoordinates.second.toDouble())
        }
        return note
    }

    private fun addArticulations(note: HomrXmlNote, articulations: String) {
        if (!articulations.startsWith("dynamic")) {
            for (articulation in articulations.split("_")) {
                if (articulation == "") continue
                if (articulation == HomrVocabulary.NONOTE) continue
                val (container, tag) = HOMR_ARTICULATIONS[articulation]
                    ?: throw IllegalArgumentException("Unsupported articulation $articulation")
                when {
                    container == "" -> note.direct.add(tag)
                    container == "articulations" -> note.articulations.add(tag)
                    articulation == "tremolo" -> note.hasTremolo = true
                    else -> note.ornaments.add(Triple(tag, emptyMap(), null))
                }
            }
        }
    }

    private fun addSlurs(note: HomrXmlNote, slurs: String, number: Int) {
        if (slurs == HomrVocabulary.NONOTE) {
            // homr: WARNING note without valid articulation
        } else if (slurs != HomrVocabulary.EMPTY && slurs != "") {
            val types = when (slurs) {
                "slurStart" -> listOf("start")
                "slurStop" -> listOf("stop")
                "slurStart_slurStop" -> listOf("stop", "start")
                else -> throw IllegalArgumentException("Unsupported slur $slurs")
            }
            for (t in types) note.slurs.add(HomrXmlSlur(t, number))
        }
    }
}

private fun repeatSigns(rhythm: String): Pair<List<HomrXmlBarChild>?, List<HomrXmlBarChild>> = when (rhythm) {
    "repeatStart" -> null to listOf(HomrXmlRepeat("forward"))
    "repeatEnd" -> listOf(HomrXmlRepeat("backward")) to emptyList()
    "repeatEndStart" -> listOf(HomrXmlRepeat("backward")) to listOf(HomrXmlRepeat("forward"))
    else -> barStyleFor(rhythm) to emptyList()
}

/** No style for a plain barline, it comes with every measure. */
private fun barStyleFor(rhythm: String): List<HomrXmlBarChild> {
    val style = HOMR_BAR_STYLES[rhythm] ?: "light-light"
    return if (rhythm == "barline") emptyList() else listOf(HomrXmlBarStyle(style))
}

private fun addSigns(barline: HomrXmlBarline, signs: List<HomrXmlBarChild>) {
    for (sign in signs) {
        if (sign is HomrXmlRepeat && barline.children.any { it is HomrXmlRepeat }) {
            // homr: barline already has a repeat
            continue
        }
        barline.children.add(if (sign is HomrXmlRepeat) HomrXmlRepeat(sign.direction) else sign)
    }
}

private fun groupNotes(notes: List<HomrEncodedSymbol>): List<Pair<HomrRational, List<HomrEncodedSymbol>>> {
    val groups = LinkedHashMap<HomrRational, MutableList<HomrEncodedSymbol>>()
    var maxDuration = HOMR_XML_ZERO_2
    for (n in notes) {
        val d = symbolLength(n)
        if (d > maxDuration) maxDuration = d
    }
    for (note in notes) {
        var duration = symbolLength(note)
        if ("G" in note.rhythm) {
            duration = HOMR_XML_ZERO_2
        } else if (duration.numerator == 0L) {
            duration = maxDuration
        }
        groups.getOrPut(duration) { mutableListOf() }.add(note)
    }
    return groups.entries.sortedWith(Comparator { a, b -> a.key.compareTo(b.key) }).map { it.key to it.value }
}
