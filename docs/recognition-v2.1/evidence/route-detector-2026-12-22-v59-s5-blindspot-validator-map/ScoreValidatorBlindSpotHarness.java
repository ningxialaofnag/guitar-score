import com.guitarscore.contract.*;
import com.guitarscore.core.semantic.ScoreSemantics;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * v59 evidence-only, read-only harness.
 *
 * Reads a JSON array of synthetic v58 schema-blind-spot probes (materialised in memory by
 * audit_blind_spots_v59.py), builds the frozen contract DTOs, and calls the EXISTING
 * ScoreSemantics.validate() and ScoreSemantics.validateTabPitch() unchanged.
 *
 * No file other than argv[0] is read; nothing is written to disk; no network, no model,
 * no assembler, no encoder, no schema validator. Output is JSON on stdout. These objects
 * are synthetic probes, not accepted Scores.
 */
public final class ScoreValidatorBlindSpotHarness {

    public static void main(String[] args) throws Exception {
        String text = new String(Files.readAllBytes(Paths.get(args[0])), StandardCharsets.UTF_8);
        Object parsed = new Parser(text).parseDocument();
        if (!(parsed instanceof List)) throw new IllegalArgumentException("input must be a JSON array");
        @SuppressWarnings("unchecked")
        List<Object> probes = (List<Object>) parsed;
        StringBuilder out = new StringBuilder();
        out.append("[\n");
        for (int i = 0; i < probes.size(); i++) {
            @SuppressWarnings("unchecked")
            Map<String, Object> p = (Map<String, Object>) probes.get(i);
            String probeId = (String) p.get("probe_id");
            String testId = (String) p.get("test_id");
            Score score = buildScore(obj(p.get("score")));
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("probe_id", probeId);
            row.put("test_id", testId);
            try {
                List<Issue> issues = ScoreSemantics.INSTANCE.validate(score);
                List<Object> issueRows = new ArrayList<>();
                for (Issue issue : issues) {
                    Map<String, Object> ir = new LinkedHashMap<>();
                    ir.put("code", issue.getCode());
                    ir.put("severity", issue.getSeverity().getWire());
                    ir.put("measure_index", issue.getMeasure_index());
                    ir.put("note_id", issue.getNote_id());
                    ir.put("message", issue.getMessage());
                    issueRows.add(ir);
                }
                row.put("validate_status", "returned");
                row.put("validate_issue_count", issues.size());
                row.put("validate_issues", issueRows);
                row.put("validate_error_strength_count",
                        issues.stream().filter(x -> x.getSeverity() == IssueSeverity.ERROR).count());
            } catch (Throwable t) {
                row.put("validate_status", "threw");
                row.put("thrown_class", t.getClass().getName());
                row.put("thrown_message", String.valueOf(t.getMessage()));
            }
            try {
                List<Issue> tabIssues = ScoreSemantics.INSTANCE.validateTabPitch(score);
                row.put("tab_pitch_issue_count", tabIssues.size());
                row.put("tab_pitch_issue_codes",
                        tabIssues.stream().map(Issue::getCode).distinct().sorted().toList());
            } catch (Throwable t) {
                row.put("tab_pitch_status", "threw");
                row.put("tab_pitch_thrown_class", t.getClass().getName());
            }
            row.put("tab_pitch_status", row.containsKey("tab_pitch_thrown_class") ? "threw" : "returned");
            out.append("  ").append(toJson(row));
            out.append(i + 1 < probes.size() ? ",\n" : "\n");
        }
        out.append("]\n");
        System.out.print(out);
    }

    // ── frozen contract DTO construction (only the fields present in v58 blind-spot probes) ──

    @SuppressWarnings("unchecked")
    private static Map<String, Object> obj(Object o) {
        if (!(o instanceof Map)) throw new IllegalArgumentException("expected object, got " + o);
        return (Map<String, Object>) o;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> arr(Object o) {
        if (!(o instanceof List)) throw new IllegalArgumentException("expected array, got " + o);
        return (List<Object>) o;
    }

    private static String str(Map<String, Object> o, String k) {
        Object v = o.get(k);
        if (v != null && !(v instanceof String)) throw new IllegalArgumentException(k + " not string/null");
        return (String) v;
    }

    private static int integer(Map<String, Object> o, String k) {
        Object v = o.get(k);
        if (!(v instanceof Long)) throw new IllegalArgumentException(k + " not integer: " + v);
        return Math.toIntExact((Long) v);
    }

    private static long lng(Map<String, Object> o, String k) {
        Object v = o.get(k);
        if (!(v instanceof Long)) throw new IllegalArgumentException(k + " not integer: " + v);
        return (Long) v;
    }

    private static Integer intOrNull(Map<String, Object> o, String k) {
        Object v = o.get(k);
        if (v == null) return null;
        if (!(v instanceof Long)) throw new IllegalArgumentException(k + " not integer/null: " + v);
        return Math.toIntExact((Long) v);
    }

    private static Double dblOrNull(Map<String, Object> o, String k) {
        Object v = o.get(k);
        if (v == null) return null;
        if (!(v instanceof Number)) throw new IllegalArgumentException(k + " not number/null: " + v);
        return ((Number) v).doubleValue();
    }

    private static boolean bool(Map<String, Object> o, String k) {
        Object v = o.get(k);
        if (!(v instanceof Boolean)) throw new IllegalArgumentException(k + " not boolean: " + v);
        return (Boolean) v;
    }

    private static <T> T orNull(Map<String, Object> o, String k, T parsed) {
        if (parsed == null && o.get(k) != null) throw new IllegalArgumentException("unsupported enum value " + o.get(k));
        return parsed;
    }

    private static SourceProvenance provenance(String wire) {
        return wire == null ? null : SourceProvenance.valueOf(wire.toUpperCase(Locale.ROOT));
    }

    private static SourceType sourceType(String wire) {
        return wire == null ? null : SourceType.valueOf(wire.toUpperCase(Locale.ROOT));
    }

    private static RawAssetKind assetKind(String wire) {
        return wire == null ? null : RawAssetKind.valueOf(wire.toUpperCase(Locale.ROOT));
    }

    private static PitchStep step(String wire) {
        return wire == null ? null : PitchStep.valueOf(wire.toUpperCase(Locale.ROOT));
    }

    private static AccidentalDisplay display(String wire) {
        return wire == null ? null : AccidentalDisplay.valueOf(wire.toUpperCase(Locale.ROOT));
    }

    private static SlurKind slurKind(String wire) {
        return wire == null ? null : SlurKind.valueOf(wire.toUpperCase(Locale.ROOT));
    }

    private static KeyMode keyMode(String wire) {
        return wire == null ? null : KeyMode.valueOf(wire.toUpperCase(Locale.ROOT));
    }

    private static Score buildScore(Map<String, Object> o) {
        Map<String, Object> metaO = obj(o.get("meta"));
        ScoreMeta meta = new ScoreMeta(str(metaO, "title"), str(metaO, "composer"), str(metaO, "arranger"),
                str(metaO, "copyright"), str(metaO, "source_note"));
        Map<String, Object> srcO = obj(o.get("source"));
        List<RawAsset> assets = new ArrayList<>();
        for (Object a : arr(srcO.get("raw_assets"))) {
            Map<String, Object> ao = obj(a);
            assets.add(new RawAsset(str(ao, "asset_id"), assetKind(str(ao, "kind")), str(ao, "file_ref"),
                    str(ao, "sha256"), integer(ao, "width_px"), integer(ao, "height_px")));
        }
        ScoreSource source = new ScoreSource(provenance(str(srcO, "provenance")), sourceType(str(srcO, "type")),
                str(srcO, "source_file_ref"), str(srcO, "musicxml_version"), assets);
        Map<String, Object> tO = obj(o.get("tuning"));
        List<StringTuning> tuningStrings = new ArrayList<>();
        for (Object s : arr(tO.get("strings"))) {
            Map<String, Object> so = obj(s);
            tuningStrings.add(new StringTuning(integer(so, "string_id"), integer(so, "open_pitch_midi"),
                    str(so, "open_pitch_name"), str(so, "open_string_label")));
        }
        Tuning tuning = new Tuning(str(tO, "version"), str(tO, "tuning_id"), str(tO, "name"), tuningStrings);
        List<Part> parts = new ArrayList<>();
        for (Object p : arr(o.get("parts"))) {
            Map<String, Object> po = obj(p);
            parts.add(new Part(str(po, "part_id"), str(po, "name"), str(po, "instrument"), integer(po, "staff_count")));
        }
        List<Measure> measures = new ArrayList<>();
        for (Object m : arr(o.get("measures"))) {
            Map<String, Object> mo = obj(m);
            List<Voice> voices = new ArrayList<>();
            for (Object v : arr(mo.get("voices"))) {
                Map<String, Object> vo = obj(v);
                List<Event> events = new ArrayList<>();
                for (Object e : arr(vo.get("events"))) events.add(buildEvent(obj(e)));
                voices.add(new Voice(integer(vo, "voice_index"), str(vo, "part_id"), integer(vo, "staff_index"), events));
            }
            measures.add(new Measure(integer(mo, "measure_index"), str(mo, "number"), lng(mo, "start_tick"),
                    lng(mo, "duration_ticks"), voices));
        }
        Map<String, Object> pbO = obj(o.get("playback_map"));
        List<Repeat> repeats = new ArrayList<>();
        for (Object r : arr(pbO.get("repeats"))) {
            Map<String, Object> ro = obj(r);
            repeats.add(new Repeat(integer(ro, "from_measure_index"), integer(ro, "to_measure_index"), integer(ro, "times")));
        }
        // v58 blind-spot probes never add voltas/jumps; refuse silently dropping any.
        if (!arr(pbO.get("voltas")).isEmpty() || !arr(pbO.get("jumps")).isEmpty())
            throw new IllegalArgumentException("unexpected voltas/jumps in blind-spot probe");
        PlaybackStructure playback = new PlaybackStructure(repeats, List.of(), List.of());
        List<Slur> slurs = new ArrayList<>();
        for (Object s : arr(o.get("slurs"))) {
            Map<String, Object> so = obj(s);
            slurs.add(new Slur(str(so, "slur_id"), str(so, "from_note_id"), str(so, "to_note_id"),
                    slurKind(str(so, "kind"))));
        }
        List<TempoMark> tempos = new ArrayList<>();
        for (Object t : arr(o.get("tempo_map"))) {
            Map<String, Object> to = obj(t);
            tempos.add(new TempoMark(integer(to, "measure_index"), lng(to, "tick_in_measure"),
                    ((Number) to.get("bpm")).doubleValue(), str(to, "text")));
        }
        List<KeySignature> keys = new ArrayList<>();
        for (Object k : arr(o.get("key_signatures"))) {
            Map<String, Object> ko = obj(k);
            keys.add(new KeySignature(integer(ko, "measure_index"), integer(ko, "fifths"), keyMode(str(ko, "mode"))));
        }
        List<TimeSignature> times = new ArrayList<>();
        for (Object t : arr(o.get("time_signatures"))) {
            Map<String, Object> to = obj(t);
            times.add(new TimeSignature(integer(to, "measure_index"), integer(to, "beats"), integer(to, "beat_type")));
        }
        List<RehearsalMark> rehearsals = new ArrayList<>();
        for (Object r : arr(o.get("rehearsal_marks"))) {
            Map<String, Object> ro = obj(r);
            rehearsals.add(new RehearsalMark(integer(ro, "measure_index"), str(ro, "text")));
        }
        List<RevisionEntry> history = new ArrayList<>();
        for (Object h : arr(o.get("revision_history"))) {
            Map<String, Object> ho = obj(h);
            history.add(new RevisionEntry(lng(ho, "revision"), str(ho, "timestamp_utc"), str(ho, "actor"),
                    str(ho, "change_kind"), str(ho, "note")));
        }
        List<UnparsedNode> unparsed = new ArrayList<>();
        for (Object u : arr(o.get("unparsed_nodes"))) {
            Map<String, Object> uo = obj(u);
            unparsed.add(new UnparsedNode(str(uo, "node_id"), str(uo, "parent_path"), integer(uo, "order_index"),
                    str(uo, "source_format"), str(uo, "raw_fragment"), str(uo, "reason")));
        }
        if (o.containsKey("harmonies") && !arr(o.get("harmonies")).isEmpty())
            throw new IllegalArgumentException("unexpected harmonies in blind-spot probe");
        return new Score(str(o, "version"), str(o, "score_id"), lng(o, "score_revision"), meta, source, tuning,
                integer(o, "capo"), integer(o, "ticks_per_quarter"), parts, measures, playback, slurs, tempos, keys,
                times, rehearsals, history, unparsed, List.of());
    }

    private static Event buildEvent(Map<String, Object> e) {
        if (e.get("tie") != null) throw new IllegalArgumentException("unexpected tie in blind-spot probe");
        if (e.get("techniques") != null) throw new IllegalArgumentException("unexpected techniques in blind-spot probe");
        if (e.get("stem_direction") != null) throw new IllegalArgumentException("unexpected stem_direction in blind-spot probe");
        if (e.get("fingering_source") != null) throw new IllegalArgumentException("unexpected fingering_source in blind-spot probe");
        List<String> slurIds = new ArrayList<>();
        for (Object s : arr(e.get("slur_ids"))) slurIds.add((String) s);
        List<String> articulations = new ArrayList<>();
        for (Object s : arr(e.get("articulations"))) articulations.add((String) s);
        List<String> ornaments = new ArrayList<>();
        for (Object s : arr(e.get("ornaments"))) ornaments.add((String) s);
        ReviewStatus review = str(e, "review_status") == null ? null
                : ReviewStatus.valueOf(str(e, "review_status").toUpperCase(Locale.ROOT));
        return new Event(str(e, "note_id"), integer(e, "measure_index"), integer(e, "voice_index"),
                integer(e, "staff_index"), lng(e, "onset_tick"), lng(e, "duration_tick"), intOrNull(e, "pitch_midi"),
                str(e, "pitch_name"), step(str(e, "step")), intOrNull(e, "alter"), intOrNull(e, "octave"),
                display(str(e, "accidental_display")), bool(e, "is_rest"), bool(e, "is_grace"),
                dblOrNull(e, "grace_steal_time"), str(e, "chord_id"), null, slurIds, articulations, ornaments, null,
                str(e, "dynamics"), intOrNull(e, "velocity"), null, str(e, "beam_group_id"), intOrNull(e, "string_id"),
                intOrNull(e, "fret"), intOrNull(e, "left_finger"), str(e, "right_finger"),
                dblOrNull(e, "fingering_confidence"), null, review, intOrNull(e, "dots"), str(e, "grace_type"),
                e.get("grace_slash") == null ? null : (Boolean) e.get("grace_slash"));
    }

    // ── minimal deterministic JSON writer (only the value kinds this harness emits) ──

    private static String toJson(Object v) {
        if (v == null) return "null";
        if (v instanceof Boolean || v instanceof Integer || v instanceof Long) return v.toString();
        if (v instanceof String s) return quote(s);
        if (v instanceof List<?> l) {
            StringBuilder b = new StringBuilder("[");
            for (int i = 0; i < l.size(); i++) {
                if (i > 0) b.append(", ");
                b.append(toJson(l.get(i)));
            }
            return b.append("]").toString();
        }
        if (v instanceof Map<?, ?> m) {
            StringBuilder b = new StringBuilder("{");
            boolean first = true;
            for (Map.Entry<?, ?> en : m.entrySet()) {
                if (!first) b.append(", ");
                first = false;
                b.append(quote(String.valueOf(en.getKey()))).append(": ").append(toJson(en.getValue()));
            }
            return b.append("}").toString();
        }
        throw new IllegalArgumentException("cannot serialise " + v.getClass());
    }

    private static String quote(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> {
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
                }
            }
        }
        return b.append('"').toString();
    }

    // ── tiny JSON reader (objects → LinkedHashMap, arrays → ArrayList, integers → Long, reals → Double) ──

    private static final class Parser {
        private final String s;
        private int i;

        Parser(String s) {
            this.s = s;
        }

        Object parseDocument() {
            Object v = value();
            ws();
            if (i != s.length()) throw new IllegalArgumentException("trailing data at " + i);
            return v;
        }

        private void ws() {
            while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++;
        }

        private Object value() {
            ws();
            if (i >= s.length()) throw new IllegalArgumentException("unexpected end");
            char c = s.charAt(i);
            if (c == '{') return object();
            if (c == '[') return array();
            if (c == '"') return string();
            if (c == 't') { expect("true"); return Boolean.TRUE; }
            if (c == 'f') { expect("false"); return Boolean.FALSE; }
            if (c == 'n') { expect("null"); return null; }
            if (c == '-' || (c >= '0' && c <= '9')) return number();
            throw new IllegalArgumentException("unexpected char '" + c + "' at " + i);
        }

        private void expect(String lit) {
            if (!s.startsWith(lit, i)) throw new IllegalArgumentException("expected " + lit + " at " + i);
            i += lit.length();
        }

        private Map<String, Object> object() {
            Map<String, Object> m = new LinkedHashMap<>();
            i++;
            ws();
            if (s.charAt(i) == '}') { i++; return m; }
            while (true) {
                ws();
                String k = string();
                ws();
                if (s.charAt(i) != ':') throw new IllegalArgumentException("expected ':' at " + i);
                i++;
                m.put(k, value());
                ws();
                char c = s.charAt(i++);
                if (c == '}') return m;
                if (c != ',') throw new IllegalArgumentException("expected ',' or '}' at " + (i - 1));
            }
        }

        private List<Object> array() {
            List<Object> l = new ArrayList<>();
            i++;
            ws();
            if (s.charAt(i) == ']') { i++; return l; }
            while (true) {
                l.add(value());
                ws();
                char c = s.charAt(i++);
                if (c == ']') return l;
                if (c != ',') throw new IllegalArgumentException("expected ',' or ']' at " + (i - 1));
            }
        }

        private String string() {
            if (s.charAt(i) != '"') throw new IllegalArgumentException("expected string at " + i);
            i++;
            StringBuilder b = new StringBuilder();
            while (true) {
                char c = s.charAt(i++);
                if (c == '"') return b.toString();
                if (c == '\\') {
                    char e = s.charAt(i++);
                    switch (e) {
                        case '"' -> b.append('"');
                        case '\\' -> b.append('\\');
                        case '/' -> b.append('/');
                        case 'b' -> b.append('\b');
                        case 'f' -> b.append('\f');
                        case 'n' -> b.append('\n');
                        case 'r' -> b.append('\r');
                        case 't' -> b.append('\t');
                        case 'u' -> { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; }
                        default -> throw new IllegalArgumentException("bad escape at " + i);
                    }
                } else {
                    b.append(c);
                }
            }
        }

        private Object number() {
            int start = i;
            if (s.charAt(i) == '-') i++;
            while (i < s.length() && "0123456789.eE+-".indexOf(s.charAt(i)) >= 0) i++;
            String t = s.substring(start, i);
            if (t.indexOf('.') >= 0 || t.indexOf('e') >= 0 || t.indexOf('E') >= 0) return Double.parseDouble(t);
            return Long.parseLong(t);
        }
    }
}
