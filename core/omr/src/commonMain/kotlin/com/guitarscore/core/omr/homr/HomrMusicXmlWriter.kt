/*
 * Kotlin port of homr's MusicXML writer (model -> MusicXML text).
 *
 * Derived from homr (https://github.com/liebharc/homr) 1.0.0,
 * `homr/music_xml/writer.py` (write_part, _MeasureWriter, _voices, _note, _notations,
 * _attributes, _dynamics, _octave_shift, _metronome, _barline) and the ElementTree
 * serialization style used by `homr/main.py`.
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

internal sealed interface HomrXmlNode

internal class HomrXmlElement(
    val tag: String,
    val attributes: LinkedHashMap<String, String> = LinkedHashMap(),
    val children: MutableList<HomrXmlNode> = mutableListOf(),
    var text: String? = null,
) : HomrXmlNode

internal data class HomrXmlComment(val text: String) : HomrXmlNode

/** ElementTree `SubElement` equivalent. */
internal fun homrXmlSub(
    parent: HomrXmlElement,
    tag: String,
    text: Any? = null,
    attrs: List<Pair<String, String>> = emptyList(),
): HomrXmlElement {
    val element = HomrXmlElement(tag, LinkedHashMap())
    for ((key, value) in attrs) element.attributes[key] = value
    if (text != null) element.text = text.toString()
    parent.children.add(element)
    return element
}

private fun homrXmlEscapeText(s: String): String = buildString(s.length) {
    for (c in s) {
        when (c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            else -> append(c)
        }
    }
}

private fun homrXmlEscapeAttrib(s: String): String = buildString(s.length) {
    for (c in s) {
        when (c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\r' -> append("&#13;")
            '\n' -> append("&#10;")
            '\t' -> append("&#09;")
            else -> append(c)
        }
    }
}

/** Serializes like ElementTree with `encoding="unicode", xml_declaration=True`. */
internal fun serializeHomrXml(root: HomrXmlElement): String {
    val sb = StringBuilder()
    sb.append("<?xml version='1.0' encoding='utf-8'?>\n")
    homrXmlWriteNode(sb, root)
    return sb.toString()
}

private fun homrXmlWriteNode(sb: StringBuilder, node: HomrXmlNode) {
    when (node) {
        is HomrXmlComment -> sb.append("<!--").append(node.text).append("-->")
        is HomrXmlElement -> {
            sb.append('<').append(node.tag)
            for ((key, value) in node.attributes) {
                sb.append(' ').append(key).append("=\"").append(homrXmlEscapeAttrib(value)).append('"')
            }
            val text = node.text
            if (node.children.isEmpty() && (text == null || text.isEmpty())) {
                sb.append(" />")
            } else {
                sb.append('>')
                if (text != null) sb.append(homrXmlEscapeText(text))
                for (child in node.children) homrXmlWriteNode(sb, child)
                sb.append("</").append(node.tag).append('>')
            }
        }
    }
}

// ---------------------------------------------------------------------------
// write_part

private class HomrMeasureWriter(private val xml: HomrXmlElement) {
    var cursor: Int = 0
    var header: HomrPartHeader? = null

    fun write(measure: HomrXmlMeasure) {
        for (item in measure.items) {
            when (item) {
                is HomrXmlNewSystem -> homrXmlSub(xml, "print", attrs = listOf("new-system" to "yes"))
                is HomrXmlNewPage -> homrXmlSub(xml, "print", attrs = listOf("new-page" to "yes"))
                else -> {}
            }
        }
        val barlines = measure.items.filterIsInstance<HomrXmlBarline>()
        for (barline in barlines) {
            if (barline.location == "left") writeBarline(xml, barline)
        }
        for (voice in voices(measure)) {
            moveTo(0)
            var index = 0
            while (index < voice.size) {
                val item = voice[index]
                if (item is HomrXmlAttribute) {
                    // Attributes at the same time are one <attributes>.
                    var end = index + 1
                    while (end < voice.size) {
                        val next = voice[end]
                        if (next is HomrXmlAttribute && next.time == item.time) end++ else break
                    }
                    writeItems(voice.subList(index, end))
                    index = end
                } else {
                    writeItems(listOf(item))
                    index++
                }
            }
        }
        val right = barlines.filter { it.location != "left" }
        if (right.isNotEmpty()) {
            moveTo(maxOf(cursor, measure.end())) // a barline ends the measure
        }
        for (barline in right) writeBarline(xml, barline)
    }

    private fun writeItems(items: List<HomrXmlItem>) {
        val item = items[0]
        if (item is HomrXmlNote) {
            if (!item.isChord) {
                moveTo(item.start)
                cursor = item.end
            }
            writeNote(xml, item)
            return
        }
        moveTo((item as HomrXmlTimed).time)
        when (item) {
            is HomrXmlDynamics -> writeDynamics(xml, item)
            is HomrXmlOctaveShift -> writeOctaveShift(xml, item)
            is HomrXmlMetronome -> writeMetronome(xml, item)
            else -> {
                writeAttributes(xml, items.filterIsInstance<HomrXmlAttribute>(), header)
                header = null
            }
        }
    }

    private fun moveTo(time: Int) {
        if (time < cursor) {
            homrXmlSub(homrXmlSub(xml, "backup"), "duration", cursor - time)
        } else if (time > cursor) {
            homrXmlSub(homrXmlSub(xml, "forward"), "duration", time - cursor)
        }
        cursor = time
    }
}

private data class HomrPartHeader(val divisions: Int, val hasTwoStaves: Boolean)

/**
 * The notes of each voice, and the other items, in the order to write them: by time,
 * what isn't a note before the notes at its time.
 */
private fun voices(measure: HomrXmlMeasure): List<MutableList<HomrXmlItem>> {
    val byVoice = LinkedHashMap<Int, MutableList<HomrXmlItem>>()
    for (note in measure.notes().sortedWith(compareBy { it.voice })) {
        byVoice.getOrPut(note.voice) { mutableListOf() }.add(note)
    }
    val voices: MutableList<MutableList<HomrXmlItem>> =
        if (byVoice.isNotEmpty()) {
            byVoice.values.toMutableList()
        } else {
            mutableListOf(mutableListOf())
        }
    val firstOnStaff = LinkedHashMap<Int, Int>()
    for ((index, voice) in voices.withIndex()) {
        for (item in voice) {
            if (item is HomrXmlNote && item.staff !in firstOnStaff) firstOnStaff[item.staff] = index
        }
    }
    for (item in measure.items) {
        when (item) {
            is HomrXmlDynamics -> voices[firstOnStaff[item.staff] ?: 0].add(item)
            is HomrXmlOctaveShift -> voices[firstOnStaff[item.staff] ?: 0].add(item)
            is HomrXmlAttribute -> voices[0].add(item)
            is HomrXmlMetronome -> voices[0].add(item)
            else -> {}
        }
    }
    for (voice in voices) {
        // Stable: graces stay before their note, chord notes after their first note.
        voice.sortWith(Comparator { a, b ->
            val timeA = if (a is HomrXmlNote) a.start else (a as HomrXmlTimed).time
            val timeB = if (b is HomrXmlNote) b.start else (b as HomrXmlTimed).time
            if (timeA != timeB) {
                timeA.compareTo(timeB)
            } else {
                (if (a is HomrXmlNote) 1 else 0).compareTo(if (b is HomrXmlNote) 1 else 0)
            }
        })
    }
    return voices
}

/**
 * 这个小节里的音符按 [writePart] 实际写出的顺序（先按 voice 升序，再按时间；休止符与和弦成员
 * 也是 `<note>`）。[MusicXmlScoreParser] 的 note_id `n{part}-{measure}-{seq}` 是按文档里
 * `<note>` 的出现顺序编号的，所以生成侧的 note_id（T-0507 第 31 批修正前按插入顺序编号，
 * 复声部小节会与解析结果错位）必须用这个顺序。
 */
internal fun writtenHomrNotes(measure: HomrXmlMeasure): List<HomrXmlNote> =
    voices(measure).flatMap { voice -> voice.filterIsInstance<HomrXmlNote>() }

internal fun writePart(part: HomrXmlPart): HomrXmlElement {
    val xml = HomrXmlElement("part", linkedMapOf("id" to part.id))
    for ((number, measure) in part.measures.withIndex()) {
        val measureXml = homrXmlSub(xml, "measure", attrs = listOf("number" to measure.number.toString()))
        val writer = HomrMeasureWriter(measureXml)
        if (number == 0) writer.header = HomrPartHeader(part.divisions, part.hasTwoStaves)
        writer.write(measure)
    }
    return xml
}

private fun writeNote(parent: HomrXmlElement, note: HomrXmlNote) {
    val xml = homrXmlSub(parent, "note")
    if (note.isGrace) homrXmlSub(xml, "grace")
    if (note.isChord) homrXmlSub(xml, "chord")
    val pitch = note.pitch
    if (pitch == null) {
        if (note.isMeasureRest) {
            homrXmlSub(xml, "rest", attrs = listOf("measure" to "yes"))
        } else {
            homrXmlSub(xml, "rest")
        }
    } else {
        val pitchXml = homrXmlSub(xml, "pitch")
        homrXmlSub(pitchXml, "step", pitch.step)
        val alter = pitch.alter
        if (alter != null) homrXmlSub(pitchXml, "alter", alter)
        homrXmlSub(pitchXml, "octave", pitch.octave)
    }
    val duration = note.duration
    if (duration != null) homrXmlSub(xml, "duration", duration)
    for (tie in note.ties) homrXmlSub(xml, "tie", attrs = listOf("type" to tie))
    homrXmlSub(xml, "voice", note.voice)
    val type = note.type
    if (type != null) homrXmlSub(xml, "type", type)
    repeat(note.dots) { homrXmlSub(xml, "dot") }
    val accidental = note.accidental
    if (accidental != null) homrXmlSub(xml, "accidental", accidental)
    val timeModification = note.timeModification
    if (timeModification != null) {
        val tm = homrXmlSub(xml, "time-modification")
        homrXmlSub(tm, "actual-notes", timeModification.first)
        homrXmlSub(tm, "normal-notes", timeModification.second)
    }
    val stem = note.stem
    if (stem != null) homrXmlSub(xml, "stem", stem)
    homrXmlSub(xml, "staff", note.staff)
    for ((number, beam) in note.beams) {
        homrXmlSub(xml, "beam", beam, attrs = listOf("number" to number.toString()))
    }
    writeNotations(xml, note)
    val imagePosition = note.imagePosition
    if (imagePosition != null) {
        xml.children.add(HomrXmlComment(" imgpos: ${imagePosition.first}, ${imagePosition.second} "))
    }
}

private fun writeNotations(noteXml: HomrXmlElement, note: HomrXmlNote) {
    if (note.ties.isEmpty() && note.slurs.isEmpty() && note.tuplets.isEmpty() &&
        note.ornaments.isEmpty() && note.articulations.isEmpty() && note.direct.isEmpty() &&
        !note.hasTremolo
    ) {
        return
    }
    val xml = homrXmlSub(noteXml, "notations")
    for (tie in note.ties) homrXmlSub(xml, "tied", attrs = listOf("type" to tie))
    for (slur in note.slurs) {
        val attrs = ArrayList<Pair<String, String>>()
        attrs.add("type" to slur.type)
        val number = slur.number
        if (number != null && number != 0) attrs.add("number" to number.toString())
        homrXmlSub(xml, "slur", attrs = attrs)
    }
    for (tuplet in note.tuplets) homrXmlSub(xml, "tuplet", attrs = listOf("type" to tuplet))
    if (note.ornaments.isNotEmpty() || note.hasTremolo) {
        val ornaments = homrXmlSub(xml, "ornaments")
        for ((tag, attrib, text) in note.ornaments) {
            homrXmlSub(ornaments, tag, text, attrs = attrib.map { it.key to it.value })
        }
        if (note.hasTremolo) homrXmlSub(ornaments, "tremolo", 3, attrs = listOf("type" to "single"))
    }
    if (note.articulations.isNotEmpty()) {
        val articulations = homrXmlSub(xml, "articulations")
        for (tag in note.articulations) homrXmlSub(articulations, tag)
    }
    for (tag in note.direct) homrXmlSub(xml, tag)
}

private fun writeAttributes(parent: HomrXmlElement, items: List<HomrXmlAttribute>, header: HomrPartHeader?) {
    val xml = homrXmlSub(parent, "attributes")
    if (header != null) homrXmlSub(xml, "divisions", header.divisions)
    for (key in items.filterIsInstance<HomrXmlKey>()) {
        val attrs = if (key.staff != null && key.staff != 0) {
            listOf("number" to key.staff.toString())
        } else {
            emptyList()
        }
        val keyXml = homrXmlSub(xml, "key", attrs = attrs)
        homrXmlSub(keyXml, "fifths", key.fifths)
    }
    for (time in items.filterIsInstance<HomrXmlTime>()) {
        val timeXml = homrXmlSub(xml, "time")
        homrXmlSub(timeXml, "beats", time.beats)
        homrXmlSub(timeXml, "beat-type", time.beatType)
    }
    if (header != null && header.hasTwoStaves) {
        homrXmlSub(xml, "staves", 2)
        homrXmlSub(xml, "part-symbol", "brace")
    }
    for (clef in items.filterIsInstance<HomrXmlClef>()) {
        val clefXml = homrXmlSub(xml, "clef", attrs = listOf("number" to clef.staff.toString()))
        homrXmlSub(clefXml, "sign", clef.sign)
        homrXmlSub(clefXml, "line", clef.line)
        if (clef.octaveChange != 0) homrXmlSub(clefXml, "clef-octave-change", clef.octaveChange)
    }
    for (rest in items.filterIsInstance<HomrXmlMultipleRest>()) {
        homrXmlSub(homrXmlSub(xml, "measure-style"), "multiple-rest", rest.measures)
    }
}

private fun writeDynamics(parent: HomrXmlElement, dynamics: HomrXmlDynamics) {
    val direction = homrXmlSub(parent, "direction", attrs = listOf("placement" to "below"))
    val xml = homrXmlSub(homrXmlSub(direction, "direction-type"), "dynamics")
    for ((tag, text) in dynamics.marks) homrXmlSub(xml, tag, text)
    homrXmlSub(direction, "staff", dynamics.staff)
}

private fun writeOctaveShift(parent: HomrXmlElement, shift: HomrXmlOctaveShift) {
    val direction = homrXmlSub(parent, "direction", attrs = listOf("placement" to shift.placement))
    val directionType = homrXmlSub(direction, "direction-type")
    homrXmlSub(
        directionType,
        "octave-shift",
        attrs = listOf("type" to shift.type, "size" to "8", "number" to shift.staff.toString()),
    )
    homrXmlSub(direction, "staff", shift.staff)
}

private fun writeMetronome(parent: HomrXmlElement, metronome: HomrXmlMetronome) {
    val direction = homrXmlSub(parent, "direction")
    val xml = homrXmlSub(homrXmlSub(direction, "direction-type"), "metronome")
    homrXmlSub(xml, "beat-unit", "quarter")
    homrXmlSub(xml, "per-minute", metronome.perMinute)
    homrXmlSub(direction, "sound", attrs = listOf("tempo" to metronome.tempo.toString()))
}

private fun writeBarline(parent: HomrXmlElement, barline: HomrXmlBarline) {
    // At most one style, ending and repeat each, the last one set.
    val xml = homrXmlSub(parent, "barline", attrs = listOf("location" to barline.location))
    val style = barline.children.lastOrNull { it is HomrXmlBarStyle } as? HomrXmlBarStyle
    val ending = barline.children.lastOrNull { it is HomrXmlEnding } as? HomrXmlEnding
    val repeat = barline.children.lastOrNull { it is HomrXmlRepeat } as? HomrXmlRepeat
    if (style != null) homrXmlSub(xml, "bar-style", style.style)
    if (ending != null) {
        homrXmlSub(xml, "ending", attrs = listOf("type" to ending.type, "number" to ending.number.toString()))
    }
    if (repeat != null) homrXmlSub(xml, "repeat", attrs = listOf("direction" to repeat.direction))
}
