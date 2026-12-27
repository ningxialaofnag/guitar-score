package com.guitarscore.core.recognition.assemble

import com.guitarscore.contract.BarreTechnique
import com.guitarscore.contract.ChordFrame
import com.guitarscore.contract.Event
import com.guitarscore.contract.ExpressionText
import com.guitarscore.contract.HarmonicTechnique
import com.guitarscore.contract.HarmonyMark
import com.guitarscore.contract.Glissando
import com.guitarscore.contract.Jump
import com.guitarscore.contract.KeySignature
import com.guitarscore.contract.Measure
import com.guitarscore.contract.Part
import com.guitarscore.contract.PercussiveTechnique
import com.guitarscore.contract.RasgueadoTechnique
import com.guitarscore.contract.RawAsset
import com.guitarscore.contract.RehearsalMark
import com.guitarscore.contract.Repeat
import com.guitarscore.contract.RevisionEntry
import com.guitarscore.contract.Score
import com.guitarscore.contract.ScoreMeta
import com.guitarscore.contract.ScoreSource
import com.guitarscore.contract.Slur
import com.guitarscore.contract.StringTuning
import com.guitarscore.contract.Techniques
import com.guitarscore.contract.TempoMark
import com.guitarscore.contract.TieState
import com.guitarscore.contract.TimeSignature
import com.guitarscore.contract.TremoloTechnique
import com.guitarscore.contract.Tuning
import com.guitarscore.contract.UnparsedNode
import com.guitarscore.contract.VibratoTechnique
import com.guitarscore.contract.Volta

/**
 * Deterministic JSON rendering of a frozen [Score] for the S5 frozen-schema acceptance probe.
 * It uses exactly the snake_case field names, enum wire values and optional properties from
 * contracts/schema/score.schema.json + event.schema.json; it adds no field and changes no contract.
 * It is a verification boundary only (not a second model or a CLI/product path).
 */
object S5ScoreJson {
    fun encode(score: Score): String = Writer().also { it.score(score) }.text()

    private class Writer {
        private val out = StringBuilder(4096)

        fun text(): String = out.toString()

        private fun str(value: String) {
            out.append('"')
            for (ch in value) {
                when (ch) {
                    '"' -> out.append("\\\"")
                    '\\' -> out.append("\\\\")
                    '\b' -> out.append("\\b")
                    '\u000C' -> out.append("\\f")
                    '\n' -> out.append("\\n")
                    '\r' -> out.append("\\r")
                    '\t' -> out.append("\\t")
                    else -> if (ch.code < 0x20) {
                        out.append("\\u")
                        out.append(ch.code.toString(16).padStart(4, '0'))
                    } else out.append(ch)
                }
            }
            out.append('"')
        }

        private fun num(value: Double) {
            require(value.isFinite()) { "JSON cannot encode a non-finite number" }
            out.append(value.toString())
        }

        private fun nullableString(value: String?) {
            if (value == null) out.append("null") else str(value)
        }

        private fun field(name: String, body: () -> Unit) {
            out.append(','); str(name); out.append(':'); body()
        }

        private fun begin(name: String) {
            out.append(','); str(name); out.append(':'); out.append('{')
        }

        private fun end() { out.append('}') }

        private fun array(name: String, values: List<Any>, item: (Any) -> Unit) {
            out.append(','); str(name); out.append(":[")
            values.forEachIndexed { i, value ->
                if (i > 0) out.append(',')
                item(value)
            }
            out.append(']')
        }

        fun score(s: Score) {
            out.append('{')
            str("version"); out.append(':'); str(s.version)
            field("score_id") { str(s.score_id) }
            field("score_revision") { out.append(s.score_revision) }
            field("meta") { meta(s.meta) }
            field("source") { source(s.source) }
            field("tuning") { tuning(s.tuning) }
            field("capo") { out.append(s.capo) }
            field("ticks_per_quarter") { out.append(s.ticks_per_quarter) }
            array("parts", s.parts) { part(it as Part) }
            array("measures", s.measures) { measure(it as Measure) }
            begin("playback_map"); playback(s); end()
            array("slurs", s.slurs) { slur(it as Slur) }
            if (s.glissandos.isNotEmpty()) {
                array("glissandos", s.glissandos) { glissando(it as Glissando) }
            }
            array("tempo_map", s.tempo_map) { tempo(it as TempoMark) }
            array("key_signatures", s.key_signatures) { key(it as KeySignature) }
            array("time_signatures", s.time_signatures) { timeSignature(it as TimeSignature) }
            array("rehearsal_marks", s.rehearsal_marks) { rehearsal(it as RehearsalMark) }
            if (s.expression_texts.isNotEmpty()) {
                array("expression_texts", s.expression_texts) { expressionText(it as ExpressionText) }
            }
            array("revision_history", s.revision_history) { revision(it as RevisionEntry) }
            array("unparsed_nodes", s.unparsed_nodes) { unparsed(it as UnparsedNode) }
            array("harmonies", s.harmonies) { harmony(it as HarmonyMark) }
            end()
        }

        private fun meta(m: ScoreMeta) {
            out.append("{\"title\":"); nullableString(m.title)
            out.append(",\"composer\":"); nullableString(m.composer)
            out.append(",\"arranger\":"); nullableString(m.arranger)
            out.append(",\"copyright\":"); nullableString(m.copyright)
            out.append(",\"source_note\":"); nullableString(m.source_note)
            out.append('}')
        }

        private fun source(s: ScoreSource) {
            out.append("{\"provenance\":"); str(s.provenance.wire)
            out.append(",\"type\":"); str(s.type.wire)
            out.append(",\"source_file_ref\":"); nullableString(s.source_file_ref)
            out.append(",\"musicxml_version\":"); nullableString(s.musicxml_version)
            out.append(",\"raw_assets\":[")
            s.raw_assets.forEachIndexed { i, a -> if (i > 0) out.append(','); rawAsset(a) }
            out.append("]}")
        }

        private fun rawAsset(a: RawAsset) {
            out.append("{\"asset_id\":"); str(a.asset_id)
            out.append(",\"kind\":"); str(a.kind.wire)
            out.append(",\"file_ref\":"); str(a.file_ref)
            out.append(",\"sha256\":"); str(a.sha256)
            out.append(",\"width_px\":"); out.append(a.width_px)
            out.append(",\"height_px\":"); out.append(a.height_px)
            out.append('}')
        }

        private fun tuning(t: Tuning) {
            out.append("{\"version\":"); str(t.version)
            out.append(",\"tuning_id\":"); str(t.tuning_id)
            out.append(",\"name\":"); str(t.name)
            out.append(",\"strings\":[")
            t.strings.forEachIndexed { i, st -> if (i > 0) out.append(','); stringTuning(st) }
            out.append("]}")
        }

        private fun stringTuning(s: StringTuning) {
            out.append("{\"string_id\":"); out.append(s.string_id)
            out.append(",\"open_pitch_midi\":"); out.append(s.open_pitch_midi)
            out.append(",\"open_pitch_name\":"); str(s.open_pitch_name)
            out.append(",\"open_string_label\":"); str(s.open_string_label)
            out.append('}')
        }

        private fun part(p: Part) {
            out.append("{\"part_id\":"); str(p.part_id)
            out.append(",\"name\":"); str(p.name)
            out.append(",\"instrument\":"); str(p.instrument)
            out.append(",\"staff_count\":"); out.append(p.staff_count)
            out.append('}')
        }

        private fun measure(m: Measure) {
            out.append("{\"measure_index\":"); out.append(m.measure_index)
            out.append(",\"number\":"); str(m.number)
            out.append(",\"start_tick\":"); out.append(m.start_tick)
            out.append(",\"duration_ticks\":"); out.append(m.duration_ticks)
            out.append(",\"voices\":[")
            m.voices.forEachIndexed { i, v ->
                if (i > 0) out.append(',')
                out.append("{\"voice_index\":"); out.append(v.voice_index)
                out.append(",\"part_id\":"); str(v.part_id)
                out.append(",\"staff_index\":"); out.append(v.staff_index)
                out.append(",\"events\":[")
                v.events.forEachIndexed { ei, e -> if (ei > 0) out.append(','); event(e) }
                out.append("]}")
            }
            out.append("]}")
        }

        private fun event(e: Event) {
            val step = e.step
            val accidental = e.accidental_display
            val steal = e.grace_steal_time
            val tieState = e.tie
            val techniquesValue = e.techniques
            val stem = e.stem_direction
            val confidence = e.fingering_confidence
            val fingerSource = e.fingering_source
            val review = e.review_status
            // Put required identity fields first, then every declared property. Optional contract
            // fields are emitted explicitly (null/0 etc.) so the probe cannot confuse absence with value.
            val obj = LinkedHashMap<String, () -> Unit>()
            obj["note_id"] = { str(e.note_id) }
            obj["measure_index"] = { out.append(e.measure_index) }
            obj["voice_index"] = { out.append(e.voice_index) }
            obj["staff_index"] = { out.append(e.staff_index) }
            obj["onset_tick"] = { out.append(e.onset_tick) }
            obj["duration_tick"] = { out.append(e.duration_tick) }
            obj["pitch_midi"] = { if (e.pitch_midi == null) out.append("null") else out.append(e.pitch_midi) }
            obj["pitch_name"] = { nullableString(e.pitch_name) }
            obj["step"] = { if (step == null) out.append("null") else str(step.wire) }
            obj["alter"] = { if (e.alter == null) out.append("null") else out.append(e.alter) }
            obj["octave"] = { if (e.octave == null) out.append("null") else out.append(e.octave) }
            obj["accidental_display"] = { if (accidental == null) out.append("null") else str(accidental.wire) }
            obj["is_rest"] = { out.append(e.is_rest) }
            obj["is_grace"] = { out.append(e.is_grace) }
            obj["grace_steal_time"] = { if (steal == null) out.append("null") else num(steal) }
            obj["chord_id"] = { nullableString(e.chord_id) }
            obj["tie"] = { if (tieState == null) out.append("null") else tie(tieState) }
            obj["slur_ids"] = { out.append('['); e.slur_ids.forEachIndexed { i, id -> if (i > 0) out.append(','); str(id) }; out.append(']') }
            obj["articulations"] = { stringArray(e.articulations) }
            obj["ornaments"] = { stringArray(e.ornaments) }
            obj["techniques"] = { if (techniquesValue == null) out.append("null") else techniques(techniquesValue) }
            obj["dynamics"] = { nullableString(e.dynamics) }
            obj["velocity"] = { if (e.velocity == null) out.append("null") else out.append(e.velocity) }
            obj["stem_direction"] = { if (stem == null) out.append("null") else str(stem.wire) }
            obj["beam_group_id"] = { nullableString(e.beam_group_id) }
            obj["string_id"] = { if (e.string_id == null) out.append("null") else out.append(e.string_id) }
            obj["fret"] = { if (e.fret == null) out.append("null") else out.append(e.fret) }
            obj["left_finger"] = { if (e.left_finger == null) out.append("null") else out.append(e.left_finger) }
            obj["right_finger"] = { nullableString(e.right_finger) }
            obj["fingering_confidence"] = { if (confidence == null) out.append("null") else num(confidence) }
            obj["fingering_source"] = { if (fingerSource == null) out.append("null") else str(fingerSource.wire) }
            obj["review_status"] = { if (review == null) out.append("null") else str(review.wire) }
            obj["dots"] = { if (e.dots == null) out.append("null") else out.append(e.dots!!) }
            obj["grace_type"] = { nullableString(e.grace_type) }
            obj["grace_slash"] = { if (e.grace_slash == null) out.append("null") else out.append(e.grace_slash!!) }
            out.append('{')
            obj.entries.forEachIndexed { i, (name, write) ->
                if (i > 0) out.append(',')
                str(name); out.append(':')
                write()
            }
            out.append('}')
        }

        private fun stringArray(values: List<String>) {
            out.append('[')
            values.forEachIndexed { i, v -> if (i > 0) out.append(','); str(v) }
            out.append(']')
        }

        private fun tie(t: TieState) {
            out.append("{\"is_tie_start\":"); out.append(t.is_tie_start)
            out.append(",\"is_tie_stop\":"); out.append(t.is_tie_stop)
            out.append(",\"tie_group_id\":"); str(t.tie_group_id)
            out.append('}')
        }

        private fun techniques(t: Techniques) {
            out.append("{\"harmonic\":")
            t.harmonic?.let { h: HarmonicTechnique ->
                out.append("{\"kind\":"); str(h.kind.wire)
                out.append(",\"node\":"); nullableInt(h.node)
                out.append(",\"left_fret\":"); nullableInt(h.left_fret)
                out.append(",\"right_node\":"); nullableInt(h.right_node)
                out.append('}')
            } ?: out.append("null")
            out.append(",\"tremolo\":")
            t.tremolo?.let { tr: TremoloTechnique ->
                out.append("{\"pattern\":"); str(tr.pattern); out.append(",\"count\":"); out.append(tr.count); out.append('}')
            } ?: out.append("null")
            out.append(",\"vibrato\":")
            t.vibrato?.let { v: VibratoTechnique ->
                out.append("{\"depth\":"); num(v.depth); out.append(",\"rate\":"); num(v.rate); out.append('}')
            } ?: out.append("null")
            out.append(",\"barre\":")
            t.barre?.let { b: BarreTechnique ->
                out.append("{\"finger\":"); out.append(b.finger)
                out.append(",\"fret\":"); out.append(b.fret)
                out.append(",\"from_string\":"); out.append(b.from_string)
                out.append(",\"to_string\":"); out.append(b.to_string)
                out.append(",\"is_partial\":"); out.append(b.is_partial)
                out.append('}')
            } ?: out.append("null")
            out.append(",\"rasgueado\":")
            t.rasgueado?.let { r: RasgueadoTechnique -> out.append("{\"pattern\":"); str(r.pattern); out.append('}') } ?: out.append("null")
            out.append(",\"percussive\":")
            t.percussive?.let { p: PercussiveTechnique -> out.append("{\"type\":"); str(p.type); out.append('}') } ?: out.append("null")
            out.append(",\"pizzicato\":")
            t.pizzicato?.let { out.append(it) } ?: out.append("null")
            out.append('}')
        }

        private fun nullableInt(v: Int?) { if (v == null) out.append("null") else out.append(v) }

        private fun playback(s: Score) {
            out.append("\"repeats\":[")
            s.playback_map.repeats.forEachIndexed { i, r: Repeat ->
                if (i > 0) out.append(',')
                out.append("{\"from_measure_index\":"); out.append(r.from_measure_index)
                out.append(",\"to_measure_index\":"); out.append(r.to_measure_index)
                out.append(",\"times\":"); out.append(r.times); out.append('}')
            }
            out.append("],\"voltas\":[")
            s.playback_map.voltas.forEachIndexed { i, v: Volta ->
                if (i > 0) out.append(',')
                out.append("{\"volta_group_id\":"); str(v.volta_group_id)
                out.append(",\"pass_number\":"); out.append(v.pass_number)
                out.append(",\"from_measure_index\":"); out.append(v.from_measure_index)
                out.append(",\"to_measure_index\":"); out.append(v.to_measure_index); out.append('}')
            }
            out.append("],\"jumps\":[")
            s.playback_map.jumps.forEachIndexed { i, j: Jump ->
                if (i > 0) out.append(',')
                out.append("{\"kind\":"); str(j.kind.wire)
                out.append(",\"from_measure_index\":"); out.append(j.from_measure_index)
                out.append(",\"target_measure_index\":"); nullableInt(j.target_measure_index)
                out.append(",\"fine_measure_index\":"); nullableInt(j.fine_measure_index)
                out.append(",\"coda_measure_index\":"); nullableInt(j.coda_measure_index); out.append('}')
            }
            out.append(']')
        }

        private fun glissando(g: Glissando) {
            out.append("{\"glissando_id\":"); str(g.glissando_id)
            out.append(",\"from_note_id\":"); str(g.from_note_id)
            out.append(",\"to_note_id\":"); str(g.to_note_id)
            out.append(",\"direction\":")
            val direction = g.direction
            if (direction == null) out.append("null") else str(direction)
            out.append('}')
        }

        private fun slur(s: Slur) {
            out.append("{\"slur_id\":"); str(s.slur_id)
            out.append(",\"from_note_id\":"); str(s.from_note_id)
            out.append(",\"to_note_id\":"); str(s.to_note_id)
            out.append(",\"kind\":"); str(s.kind.wire)
            out.append('}')
        }

        private fun tempo(t: TempoMark) {
            out.append("{\"measure_index\":"); out.append(t.measure_index)
            out.append(",\"tick_in_measure\":"); out.append(t.tick_in_measure)
            out.append(",\"bpm\":"); num(t.bpm)
            out.append(",\"text\":"); nullableString(t.text); out.append('}')
        }

        private fun key(k: KeySignature) {
            out.append("{\"measure_index\":"); out.append(k.measure_index)
            out.append(",\"fifths\":"); out.append(k.fifths)
            out.append(",\"mode\":"); str(k.mode.wire); out.append('}')
        }

        private fun timeSignature(t: TimeSignature) {
            out.append("{\"measure_index\":"); out.append(t.measure_index)
            out.append(",\"beats\":"); out.append(t.beats)
            out.append(",\"beat_type\":"); out.append(t.beat_type); out.append('}')
        }

        private fun rehearsal(r: RehearsalMark) {
            out.append("{\"measure_index\":"); out.append(r.measure_index)
            out.append(",\"text\":"); str(r.text); out.append('}')
        }

        private fun expressionText(e: ExpressionText) {
            out.append("{\"measure_index\":"); out.append(e.measure_index)
            out.append(",\"tick_in_measure\":"); out.append(e.tick_in_measure)
            out.append(",\"text\":"); str(e.text); out.append('}')
        }

        private fun revision(r: RevisionEntry) {
            out.append("{\"revision\":"); out.append(r.revision)
            out.append(",\"timestamp_utc\":"); str(r.timestamp_utc)
            out.append(",\"actor\":"); str(r.actor)
            out.append(",\"change_kind\":"); str(r.change_kind)
            out.append(",\"note\":"); nullableString(r.note); out.append('}')
        }

        private fun unparsed(n: UnparsedNode) {
            out.append("{\"node_id\":"); str(n.node_id)
            out.append(",\"parent_path\":"); str(n.parent_path)
            out.append(",\"order_index\":"); out.append(n.order_index)
            out.append(",\"source_format\":"); str(n.source_format)
            out.append(",\"raw_fragment\":"); str(n.raw_fragment)
            out.append(",\"reason\":"); str(n.reason); out.append('}')
        }

        private fun harmony(h: HarmonyMark) {
            out.append("{\"measure_index\":"); out.append(h.measure_index)
            out.append(",\"tick_in_measure\":"); out.append(h.tick_in_measure)
            out.append(",\"text\":"); str(h.text)
            out.append(",\"root_step\":"); str(h.root_step.wire)
            out.append(",\"root_alter\":"); out.append(h.root_alter)
            out.append(",\"kind\":"); str(h.kind)
            out.append(",\"kind_text\":"); nullableString(h.kind_text)
            out.append(",\"bass_step\":")
            val bassStep = h.bass_step
            if (bassStep == null) out.append("null") else str(bassStep.wire)
            out.append(",\"bass_alter\":"); nullableInt(h.bass_alter)
            out.append(",\"frame\":")
            if (h.frame == null) out.append("null") else frame(h.frame!!)
            out.append('}')
        }

        private fun frame(f: ChordFrame) {
            out.append("{\"first_fret\":"); out.append(f.first_fret)
            out.append(",\"fret_count\":"); out.append(f.fret_count)
            out.append(",\"strings\":[")
            f.strings.forEachIndexed { i, s ->
                if (i > 0) out.append(',')
                out.append("{\"string\":"); out.append(s.string)
                out.append(",\"fret\":"); out.append(s.fret)
                out.append(",\"finger\":"); nullableInt(s.finger); out.append('}')
            }
            out.append("],\"barres\":[")
            f.barres.forEachIndexed { i, b ->
                if (i > 0) out.append(',')
                out.append("{\"fret\":"); out.append(b.fret)
                out.append(",\"from_string\":"); out.append(b.from_string)
                out.append(",\"to_string\":"); out.append(b.to_string); out.append('}')
            }
            out.append("]}")
        }
    }
}
