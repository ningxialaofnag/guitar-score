/*
 * Kotlin port of homr's MusicXML generation entry point.
 *
 * Derived from homr (https://github.com/liebharc/homr) 1.0.0,
 * `homr/music_xml_generator.py` (generate_xml, last_time_signatures, build_work,
 * build_identification, build_defaults, build_part_list, XmlGeneratorArguments).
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

/** homr `TimeSignature` (a pair of beats and beat type). */
data class HomrTimeSignature(val beats: Int, val beatType: Int)

/** homr `XmlGeneratorArguments`. */
data class HomrXmlGeneratorArguments(
    val largePage: Boolean? = null,
    val metronome: Int? = null,
    val tempo: Int? = null,
)

/**
 * Generates a MusicXML document semantically equal to homr 1.0.0's
 * `generate_xml(args, staffs, title, inherited_times)` serialized by
 * `ElementTree.ElementTree.write(..., encoding="unicode", xml_declaration=True)`.
 *
 * @param staffs one token list per part/voice (homr's `result_staffs`)
 * @param inheritedTimes per part, the time signature in force at the end of the previous page
 */
/** One generated <note> and the recognized token it came from (P3 proofreading). */
data class HomrGeneratedNote(
    /** Matches MusicXmlScoreParser note_id: n{part+1}-{measureIndex}-{seq}. */
    val noteId: String,
    val partIndex: Int,
    val measureIndex: Int,
    val seq: Int,
    val symbol: HomrEncodedSymbol?,
    /** Start tick inside the measure (divisions); simultaneous notes share it. */
    val start: Int = 0,
)

data class HomrMusicXmlDocument(
    val xml: String,
    val notes: List<HomrGeneratedNote>,
    /** 生成 XML 时自动修复了哪些音；默认空（未触发或修复关闭）。 */
    val autoRepairs: List<HomrAutoRepairItem> = emptyList(),
)

/**
 * Same as [generateHomrMusicXml], but also returns the mapping from generated
 * MusicXML note_ids to the recognized tokens (for bbox/confidence attachment).
 */
fun generateHomrMusicXmlDocument(
    args: HomrXmlGeneratorArguments,
    staffs: List<List<HomrEncodedSymbol>>,
    title: String,
    inheritedTimes: List<HomrTimeSignature?>? = null,
    normalizeClefOctaves: Boolean = false,
    /**
     * Guitar rule: plain G2 clefs mean 8vb (written pitch sounds an octave lower).
     * Only meaningful with [normalizeClefOctaves].
     */
    assumeGuitarOctaveClef: Boolean = false,
    autoRepair: HomrAutoRepairOptions = HomrAutoRepairOptions(),
): HomrMusicXmlDocument {
    val root = HomrXmlElement("score-partwise", linkedMapOf("version" to "4.0"))
    root.children.add(buildWork(title))
    root.children.add(buildIdentification())
    root.children.add(buildDefaults(args))
    val repairs = ArrayList<HomrAutoRepairItem>()
    val parts = staffs.mapIndexed { index, staff ->
        HomrXmlPart(
            id = getPartId(index),
            hasTwoStaves = staff.any { HomrVocabulary.isLowerPosition(it.position) },
        )
    }
    root.children.add(buildPartList(parts.map { it.hasTwoStaves }))
    var metronome: HomrXmlMetronome? = null
    val metronomeValue = args.metronome
    if (metronomeValue != null && metronomeValue != 0) {
        val tempoValue = args.tempo
        val tempo = if (tempoValue != null && tempoValue != 0) tempoValue else metronomeValue
        metronome = HomrXmlMetronome(metronomeValue, tempo)
    }
    for (index in parts.indices) {
        val part = parts[index]
        val staff = staffs[index]
        var inherited: HomrTimeSignature? = null
        if (inheritedTimes != null && index < inheritedTimes.size) {
            inherited = inheritedTimes[index]
        }
        HomrPartBuilder(
            staff, part, if (index == 0) metronome else null, inherited,
            normalizeClefOctaves, assumeGuitarOctaveClef,
        ).build()
        val ctx = HomrPassContext(index, autoRepair, repairs)
        for (complete in HOMR_XML_PASSES) complete(part, ctx)
    }
    shortenMeasureRestsInPickup(parts)
    for (part in parts) root.children.add(writePart(part))
    val xml = serializeHomrXml(root)
    val notes = ArrayList<HomrGeneratedNote>()
    for ((partIndex, part) in parts.withIndex()) {
        for ((measureIndex, m) in part.measures.withIndex()) {
            var seq = 0
            // 与 writePart 写出 `<note>` 的顺序一致（先 voice 后时间），这样 note_id 才和
            // MusicXmlScoreParser 解析同一份 XML 时给出的 note_id 一一对应（T-0507 第 31 批）。
            for (item in writtenHomrNotes(m)) {
                seq++
                val sym = item.sourceSymbol ?: continue
                notes.add(
                    HomrGeneratedNote(
                        "n${partIndex + 1}-$measureIndex-$seq", partIndex, measureIndex, seq, sym,
                        start = item.start,
                    ),
                )
            }
        }
    }
    return HomrMusicXmlDocument(xml, notes, repairs)
}

/** Generates homr-compatible MusicXML (see [generateHomrMusicXmlDocument]). */
fun generateHomrMusicXml(
    args: HomrXmlGeneratorArguments,
    staffs: List<List<HomrEncodedSymbol>>,
    title: String,
    inheritedTimes: List<HomrTimeSignature?>? = null,
    normalizeClefOctaves: Boolean = false,
    assumeGuitarOctaveClef: Boolean = false,
): String = generateHomrMusicXmlDocument(
    args, staffs, title, inheritedTimes, normalizeClefOctaves, assumeGuitarOctaveClef,
).xml

/**
 * The last time signature of each part of a generated MusicXML document, e.g. to
 * continue a score on the next page (homr `last_time_signatures`).
 */
fun lastTimeSignatures(xml: String): List<HomrTimeSignature?> {
    val partRegex = Regex("<part(?=[\\s>/])[^>]*>(.*?)</part>", RegexOption.DOT_MATCHES_ALL)
    val timeRegex = Regex(
        "<time(?:\\s[^>]*)?(?:/>|>(.*?)</time>)",
        RegexOption.DOT_MATCHES_ALL,
    )
    val beatsRegex = Regex("<beats>(.*?)</beats>", RegexOption.DOT_MATCHES_ALL)
    val beatTypeRegex = Regex("<beat-type>(.*?)</beat-type>", RegexOption.DOT_MATCHES_ALL)
    val result = ArrayList<HomrTimeSignature?>()
    for (partMatch in partRegex.findAll(xml)) {
        val body = partMatch.groupValues[1]
        val times = timeRegex.findAll(body).toList()
        val last = times.lastOrNull()
        if (last == null) {
            result.add(null)
            continue
        }
        val timeBody = last.groupValues[1]
        val beats = beatsRegex.find(timeBody)?.groupValues?.get(1)?.trim() ?: ""
        val beatType = beatTypeRegex.find(timeBody)?.groupValues?.get(1)?.trim() ?: ""
        result.add(HomrTimeSignature(beats.toIntOrNull() ?: 0, beatType.toIntOrNull() ?: 0))
    }
    return result
}

private fun getPartId(index: Int): String = "P" + (index + 1).toString()

private fun buildWork(titleText: String): HomrXmlElement {
    val work = HomrXmlElement("work")
    homrXmlSub(work, "work-title", titleText)
    return work
}

private fun buildIdentification(): HomrXmlElement {
    val ident = HomrXmlElement("identification")
    val enc = homrXmlSub(ident, "encoding")
    homrXmlSub(enc, "software", "homr")
    return ident
}

private fun buildDefaults(args: HomrXmlGeneratorArguments): HomrXmlElement {
    val defaults = HomrXmlElement("defaults")
    if (args.largePage == true) {
        val pageLayout = homrXmlSub(defaults, "page-layout")
        homrXmlSub(pageLayout, "page-height", "300")
        homrXmlSub(pageLayout, "page-width", "110")
    }
    return defaults
}

private fun buildPartList(hasTwoStavesByPart: List<Boolean>): HomrXmlElement {
    val partList = HomrXmlElement("part-list")
    for ((index, hasTwoStaves) in hasTwoStavesByPart.withIndex()) {
        val partId = getPartId(index)
        val partName: String
        val instrumentName: String
        val instrumentSound: String
        val midiProgram: Int
        if (hasTwoStaves) {
            partName = "Piano"
            instrumentName = "Piano"
            instrumentSound = "keyboard.piano"
            midiProgram = 1
        } else {
            partName = "Voice"
            instrumentName = "Voice"
            instrumentSound = "voice"
            midiProgram = 54
        }
        val scorePart = homrXmlSub(partList, "score-part", attrs = listOf("id" to partId))
        homrXmlSub(scorePart, "part-name", partName)
        val scoreInstrument = homrXmlSub(scorePart, "score-instrument", attrs = listOf("id" to "$partId-I1"))
        homrXmlSub(scoreInstrument, "instrument-name", instrumentName)
        homrXmlSub(scoreInstrument, "instrument-sound", instrumentSound)
        val midiInstrument = homrXmlSub(scorePart, "midi-instrument", attrs = listOf("id" to "$partId-I1"))
        homrXmlSub(midiInstrument, "midi-channel", (index + 1).toString())
        homrXmlSub(midiInstrument, "midi-program", midiProgram.toString())
        homrXmlSub(midiInstrument, "volume", "100")
        homrXmlSub(midiInstrument, "pan", "0")
    }
    return partList
}
