#!/usr/bin/env python3
"""v50 read-only audit: current S5/Q-02 input readiness after LineResult 1.1/v45.

Reads current Kotlin contracts/producers, frozen Score IDL, the committed Q-02
proposal, v19/v45 evidence, one S1 manifest, and an exact snapshot of the four
v45 p001 LineResult 1.1 outputs. Does not implement S5, call a model/network,
or create any AcceptedPage, Score, MusicXML, RecognitionEvidence or evidence bundle.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import re
from collections import Counter
from pathlib import Path
from typing import Any

ROOT = Path(__file__).resolve().parents[4]
EVIDENCE_DIR = Path(__file__).resolve().parent
DEFAULT_OUTPUT = EVIDENCE_DIR / "s5-q02-readiness-v50.json"

SERVICES = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/RecognitionServices.kt"
CONTRACTS = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/contracts/RecognitionContracts.kt"
EVIDENCE_JSON = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/evidence/RecognitionEvidenceJson.kt"
BOOK_RUNNER = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/evidence/RecognitionBookRunner.kt"
EVIDENCE_CACHE_TEST = "core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/evidence/RecognitionEvidenceCacheTest.kt"
S4_TYPES = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt"
MODEL_IDL = "contracts/idl/Model.kt"
EVIDENCE_SCHEMA = "contracts/recognition/schema/recognition-evidence.schema.json"
V18_MANIFEST = "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v18-s4-access-review/inputs/v13-s1-manifests/p001.manifest.json"
V19_AUDIT = "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v19-s5-access-review/s5-access-audit.json"
V37_PROPOSAL = "docs/recognition-v2.1/proposals/Q-02-S5-BOUNDARY-PROPOSAL.md"
V45_SUMMARY = "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v45-accidental-observations-producer/real-run-summary.json"

V45_SNAPSHOT = [
    "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v50-s5-q02-readiness/inputs/v45-p001/p001-s01.json",
    "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v50-s5-q02-readiness/inputs/v45-p001/p001-s02.json",
    "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v50-s5-q02-readiness/inputs/v45-p001/p001-s03.json",
    "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v50-s5-q02-readiness/inputs/v45-p001/p001-s04.json",
]

INPUT_PATHS = [
    SERVICES, CONTRACTS, EVIDENCE_JSON, BOOK_RUNNER, EVIDENCE_CACHE_TEST, S4_TYPES,
    MODEL_IDL, EVIDENCE_SCHEMA, V18_MANIFEST, V19_AUDIT, V37_PROPOSAL, V45_SUMMARY,
] + V45_SNAPSHOT


def sha256(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def read(rel: str) -> str:
    return (ROOT / rel).read_text(encoding="utf-8")


def lines_with(text: str, needle: str) -> list[int]:
    return [i for i, line in enumerate(text.splitlines(), 1) if needle in line]


def unique_line(text: str, needle: str) -> int:
    hits = lines_with(text, needle)
    assert len(hits) == 1, (needle, hits)
    return hits[0]


def anchor(rel: str, text: str, needle: str, line: int | None = None) -> dict[str, Any]:
    return {"file": rel, "line": line if line is not None else unique_line(text, needle), "snippet": " ".join(needle.split())}


def _strip_comments(s: str) -> str:
    s = re.sub(r"/\*.*?\*/", "", s, flags=re.DOTALL)
    return re.sub(r"//[^\n]*", "", s)


def _split_top_level(s: str) -> list[str]:
    pairs = {"(": ")", "[": "]", "{": "}", "<": ">"}
    closes = set(pairs.values())
    depth = 0
    cur: list[str] = []
    out: list[str] = []
    for ch in s:
        if ch in pairs:
            depth += 1
        elif ch in closes:
            depth -= 1
        if ch == "," and depth == 0:
            part = "".join(cur).strip()
            if part:
                out.append(part)
            cur = []
        else:
            cur.append(ch)
    part = "".join(cur).strip()
    if part:
        out.append(part)
    return out


def _has_top_level_default(part: str) -> bool:
    pairs = {"(": ")", "[": "]", "{": "}", "<": ">"}
    closes = set(pairs.values())
    depth = 0
    for ch in part:
        if ch in pairs:
            depth += 1
        elif ch in closes:
            depth -= 1
        elif ch == "=" and depth == 0:
            return True
    return False


def parse_kotlin_fields(text: str, class_name: str) -> dict[str, Any]:
    marker = f"data class {class_name}("
    start = text.index(marker) + len(marker)
    end = text.index("\n)", start)
    block = _strip_comments(text[start:end])
    fields: list[str] = []
    required: list[str] = []
    optional: list[str] = []
    for part in _split_top_level(block):
        m = re.search(r"\bval\s+(\w+)\s*:", part)
        assert m, (class_name, part[:100])
        name = m.group(1)
        fields.append(name)
        (optional if _has_top_level_default(part) else required).append(name)
    assert len(fields) == len(set(fields)), (class_name, fields)
    return {"fields": fields, "required": required, "optional_default": optional}


def audit_score_sources() -> dict[str, Any]:
    model = read(MODEL_IDL)
    services = read(SERVICES)
    contracts = read(CONTRACTS)
    proposal = read(V37_PROPOSAL)
    evidence_schema = json.loads(read(EVIDENCE_SCHEMA))

    score = parse_kotlin_fields(model, "Score")
    context = parse_kotlin_fields(proposal, "ScoreAssemblyContext")
    meta = parse_kotlin_fields(model, "ScoreMeta")
    source = parse_kotlin_fields(model, "ScoreSource")
    part = parse_kotlin_fields(model, "Part")
    measure = parse_kotlin_fields(model, "Measure")
    voice = parse_kotlin_fields(model, "Voice")
    event = parse_kotlin_fields(model, "Event")
    tuning = parse_kotlin_fields(model, "Tuning")
    accepted = parse_kotlin_fields(services, "AcceptedPage")
    draft = parse_kotlin_fields(services, "AssembledDraft")
    line = parse_kotlin_fields(contracts, "LineResult")
    rmeasure = parse_kotlin_fields(contracts, "RecognitionMeasure")
    revent = parse_kotlin_fields(contracts, "RecognitionEvent")
    evidence = parse_kotlin_fields(contracts, "RecognitionEvidence")

    assert score["optional_default"] == ["harmonies"]
    assert len(score["required"]) == 18 and len(score["fields"]) == 19
    assert len(event["required"]) == 32 and event["optional_default"] == ["dots", "grace_type", "grace_slash"]
    assert context["fields"] == ["scoreId", "scoreRevision", "meta", "source", "tuning", "capo", "ticksPerQuarter"]
    assert accepted["fields"] == ["manifest", "lines", "evidence"]
    assert draft["fields"] == ["score", "pendingList", "evidence", "warnings"]
    assert len(evidence["required"]) == 12 and evidence["optional_default"] == ["schemaVersion"]
    assert len(evidence_schema["required"]) == 13
    assert evidence_schema["properties"]["schema_version"]["const"] == "recognition.evidence/1.0"

    context_to_score = {
        "scoreId": "score_id",
        "scoreRevision": "score_revision",
        "meta": "meta",
        "source": "source",
        "tuning": "tuning",
        "capo": "capo",
        "ticksPerQuarter": "ticks_per_quarter",
    }
    assert set(context_to_score) == set(context["fields"])
    covered = set(context_to_score.values())
    assert covered <= set(score["required"])

    kinds = {
        "version": ("contract_constant_needs_policy", "数据模型 semver 常量，不是识别事实；Q-02A 提案未列由谁/哪个常量写，需固定为事实而非猜识别值。"),
        "score_id": ("proposed_context", "ScoreAssemblyContext.scoreId"),
        "score_revision": ("proposed_context", "ScoreAssemblyContext.scoreRevision"),
        "meta": ("proposed_context", "ScoreAssemblyContext.meta（title/composer/arranger/copyright/source_note 由调用方显式给，不能从图片猜）"),
        "source": ("proposed_context", "ScoreAssemblyContext.source（provenance/type/source_file_ref/musicxml_version/raw_assets 由调用方给）"),
        "tuning": ("proposed_context", "ScoreAssemblyContext.tuning（Tuning 含 version/tuning_id/name/6 弦；调用方显式给）"),
        "capo": ("proposed_context", "ScoreAssemblyContext.capo"),
        "ticks_per_quarter": ("proposed_context", "ScoreAssemblyContext.ticksPerQuarter；全曲唯一，不能由占位拍号推"),
        "parts": ("missing_non_derivable_policy", "Score.required parts: List<Part>；Part 需 part_id/name/instrument/staff_count。AcceptedPage/LineResult/提案上下文都没有声部信息，也没有批准默认单古典吉他声部。"),
        "measures": ("blocked_from_real_lines", "需真实连续 measure_index/number/start_tick/duration_ticks/voices；当前每系统只 1 个 number=0 合成桶，无真实 tick/小节。"),
        "playback_map": ("missing_non_derivable_source", "Score 必填 repeats/voltas/jumps；LineResult 只有粗 barline_end，observations 只有不完整 volta 类型且当前只产 accidental，不能合并/跳转。"),
        "slurs": ("blocked_from_real_lines", "Score 需全曲 Slur 对象，events 仅逐音 start/stop/kind 占位；当前 266/266 slur=null，无跨页/全局 ID 装配。"),
        "tempo_map": ("missing_non_derivable_source", "需真实速度文字/位置；当前 texts=0，LineResult 无速度字段/解析，不能推断默认 BPM。"),
        "key_signatures": ("blocked_from_real_lines", "当前唯一 key 仅档位占位 fifths=0/mode=null 且无真实 measure_index；需真实调号与小节位置。"),
        "time_signatures": ("blocked_from_real_lines", "当前唯一 time 仅占位 4/4，无真实 measure_index/变化；需真实拍号与小节位置。"),
        "rehearsal_marks": ("missing_non_derivable_source", "需真实排练标记/位置；当前 texts=0，无结构字段。"),
        "revision_history": ("missing_non_derivable_policy", "Score 必填；上下文没有修订历史/创建条目策略，Q-02A 未说明初始 revision_history 由谁给。"),
        "unparsed_nodes": ("missing_non_derivable_policy", "Score 必填原始未解析节点保留；当前 unknown_symbols=0，尚无转换保留策略/节点身份，不能默认丢。"),
        "harmonies": ("optional_default_empty", "Kotlin 默认 emptyList；可选容量，不等于所有真实 harmony 已覆盖；当前未建模。"),
    }
    assert set(kinds) == set(score["fields"])
    matrix = []
    for f in score["fields"]:
        kind, note = kinds[f]
        matrix.append({
            "field": f,
            "kotlin_required": f in score["required"],
            "proposal_context_field": ({v: k for k, v in context_to_score.items()}.get(f)),
            "classification": kind,
            "note": note,
        })
    counts = Counter(x["classification"] for x in matrix)
    not_covered_required = [f for f in score["required"] if f not in covered]
    assert len(not_covered_required) == 11
    assert counts == {
        "proposed_context": 7,
        "contract_constant_needs_policy": 1,
        "blocked_from_real_lines": 4,
        "missing_non_derivable_policy": 3,
        "missing_non_derivable_source": 3,
        "optional_default_empty": 1,
    }, counts

    return {
        "score_class": {**score, "anchor": anchor(MODEL_IDL, model, "data class Score(")},
        "score_meta_fields": meta,
        "score_source_fields": source,
        "part_fields": part,
        "measure_fields": measure,
        "voice_fields": voice,
        "event_class": {**event, "anchor": anchor(MODEL_IDL, model, "data class Event(")},
        "tuning_fields": tuning,
        "score_assembly_context_proposal": {
            **context,
            "anchor": anchor(V37_PROPOSAL, proposal, "data class ScoreAssemblyContext("),
            "status": "proposed_not_approved_implemented",
        },
        "score_field_matrix": matrix,
        "score_field_summary": {
            "required_fields": len(score["required"]),
            "proposed_context_fields": len(context["fields"]),
            "required_covered_by_proposed_context": len(covered),
            "required_not_covered_by_proposed_context": not_covered_required,
            "classification_counts_including_optional_harmonies": dict(counts),
            "missing_kinds_breakdown": {
                "contract_constant_needs_policy": 1,
                "blocked_from_real_lines": 4,
                "missing_non_derivable_policy": 3,
                "missing_non_derivable_source": 3,
            },
            "harmonies_optional_default_empty": True,
        },
        "accepted_page_and_draft": {
            "accepted_page": {**accepted, "anchor": anchor(SERVICES, services, "data class AcceptedPage(")},
            "assembled_draft": {**draft, "anchor": anchor(SERVICES, services, "data class AssembledDraft(")},
            "score_assembler_interface": anchor(SERVICES, services, "fun assembleScore(pages: List<AcceptedPage>): AssembledDraft"),
            "context_parameter_present": False,
        },
    }


def audit_current_line_snapshot() -> tuple[dict[str, Any], list[dict[str, Any]]]:
    v45 = json.loads(read(V45_SUMMARY))
    manifest = json.loads(read(V18_MANIFEST))
    expected_hash = {s["system_id"]: s["result_sha256"] for s in v45["real_run"]["systems"]}

    manifest_systems = sorted(manifest["systems"], key=lambda s: s["order"])
    manifest_ids = [s["system_id"] for s in manifest_systems]
    assert manifest_ids == ["p001-s01", "p001-s02", "p001-s03", "p001-s04"]

    results: list[dict[str, Any]] = []
    sources: list[dict[str, Any]] = []
    for rel in V45_SNAPSHOT:
        raw = (ROOT / rel).read_bytes()
        sources.append({"path": rel, "bytes": len(raw), "sha256": sha256(raw)})
        d = json.loads(raw.decode("utf-8"))
        sid = d["system_id"]
        assert sha256(raw) == expected_hash[sid]
        results.append(d)

    assert [d["system_id"] for d in results] == manifest_ids
    crop_matches = [
        next(s for s in manifest_systems if s["system_id"] == d["system_id"])["crop_sha256"] == d["crop_sha256"]
        for d in results
    ]
    assert all(crop_matches)

    counts: Counter[str] = Counter()
    nulls: Counter[str] = Counter()
    ev: dict[str, Counter[str]] = {
        "kind": Counter(), "rest": Counter(), "grace": Counter(), "dots": Counter(),
        "voice": Counter(), "staff": Counter(),
    }
    warnings: Counter[str] = Counter()
    top_values: dict[str, Counter[str]] = {k: Counter() for k in ["schema_version", "clef", "key", "time", "model_id", "prompt_version"]}
    observation_kinds: Counter[str] = Counter()
    obs_events_valid = True
    for d in results:
        for k in top_values:
            top_values[k][json.dumps(d[k], ensure_ascii=False, sort_keys=True) if isinstance(d[k], (dict, list)) else str(d[k])] += 1
        counts["line_results"] += 1
        counts["measures"] += len(d["measures"])
        counts["uncertainties"] += len(d["uncertainties"])
        counts["observations"] += len(d.get("observations", []))
        event_ids = set()
        for m in d["measures"]:
            counts["measure_numbers_" + str(m["number"])] += 1
            counts["barline_" + str(m["barline_end"])] += 1
            counts["measure_attributes_null" if m["attributes"] is None else "measure_attributes_nonnull"] += 1
            counts["texts"] += len(m.get("texts", []))
            counts["unknown_symbols"] += len(m.get("unknown_symbols", []))
            counts["warnings"] += len(m.get("warnings", []))
            warnings.update(m.get("warnings", []))
            for e in m["events"]:
                event_ids.add(e["id"])
                counts["events"] += 1
                for k in ["duration", "type", "onset", "tie", "slur", "tuplet", "notehead", "finger_left", "finger_right", "tech"]:
                    if e[k] is None:
                        nulls[k] += 1
                for k in ev:
                    ev[k][str(e[k]).lower() if isinstance(e[k], bool) else str(e[k])] += 1
        for o in d.get("observations", []):
            observation_kinds[o["kind"]] += 1
            if any(x not in event_ids for x in o.get("event_ids", [])):
                obs_events_valid = False
    assert counts["events"] == 266 and counts["uncertainties"] == 16 and counts["observations"] == 5
    assert counts["measures"] == 4 and counts["measure_numbers_0"] == 4
    assert counts["barline_unknown"] == 4 and counts["measure_attributes_null"] == 4
    assert counts["texts"] == 0 and counts["unknown_symbols"] == 0
    assert all(nulls[k] == 266 for k in ["duration", "type", "onset", "tie", "slur", "tuplet", "notehead", "finger_left", "finger_right", "tech"])
    assert ev["kind"] == {"note": 266} and ev["rest"] == {"false": 266} and ev["grace"] == {"false": 266}
    assert ev["dots"] == {"0": 266} and ev["voice"] == {"unspecified": 266} and ev["staff"] == {"1": 266}
    assert observation_kinds == {"accidental": 5} and obs_events_valid
    assert warnings["milestone_pitch_only"] == 4
    assert warnings["key_time_clef_placeholders_not_claims"] == 4

    snapshot = {
        "source_snapshot": sources,
        "manifest_path": V18_MANIFEST,
        "manifest_page_id": manifest["page_id"],
        "manifest_page_index": manifest["page_index"],
        "manifest_preprocess_version": manifest["preprocess_version"],
        "manifest_systems_declared": len(manifest_systems),
        "v45_lines": len(results),
        "system_ids_ordered": manifest_ids,
        "all_result_hashes_match_v45_summary": True,
        "all_crop_hashes_match_manifest": all(crop_matches),
        "manifest_covered_complete": len(results) == len(manifest_systems),
        "schema_versions": dict(top_values["schema_version"]),
        "top_level_values_not_truth_claims": {
            "clef": dict(top_values["clef"]),
            "key": dict(top_values["key"]),
            "time": dict(top_values["time"]),
            "warning_key_time_clef_placeholders_not_claims_count": warnings["key_time_clef_placeholders_not_claims"],
        },
        "counts": dict(counts),
        "null_field_counts": dict(nulls),
        "event_field_distributions": {k: dict(v) for k, v in ev.items()},
        "warnings": dict(warnings),
        "observations": {"total": sum(observation_kinds.values()), "by_kind": dict(observation_kinds), "all_event_ids_resolve": obs_events_valid},
        "note": "These are the same v45 p001 research outputs copied byte-for-byte for this audit, not new recognition or v45 accuracy.",
        "placeholders_block_score": True,
    }
    return snapshot, results


def audit_implementations_and_evidence() -> dict[str, Any]:
    services = read(SERVICES)
    evidence_json = read(EVIDENCE_JSON)
    book_runner = read(BOOK_RUNNER)
    s4_types = read(S4_TYPES)
    tests = read(EVIDENCE_CACHE_TEST)
    v19 = json.loads(read(V19_AUDIT))

    kt_files = sorted((ROOT / "core/recognition/src/commonMain/kotlin").rglob("*.kt"))
    refs: list[dict[str, Any]] = []
    implementations: list[dict[str, Any]] = []
    for p in kt_files:
        text = p.read_text(encoding="utf-8")
        if "ScoreAssembler" not in text:
            continue
        rel = p.relative_to(ROOT).as_posix()
        refs.append({"file": rel, "lines": lines_with(text, "ScoreAssembler")})
        for m in re.finditer(r"\b(?:class|object)\s+\w+[^\n]*\bScoreAssembler\b|\bobject\s*:\s*ScoreAssembler\b", text):
            implementations.append({"file": rel, "text": m.group(0)})
    assert [r["file"] for r in refs] == [SERVICES]
    assert implementations == []

    finalizer_terms = ["RecognitionPageFinalizer", "RecognitionPageEvidenceAssembler", "PageRecognitionFinalizer"]
    finalizer_hits = []
    for p in sorted((ROOT / "core/recognition/src").rglob("*.kt")) + sorted((ROOT / "tools/recognition-cli/src").rglob("*.kt")):
        text = p.read_text(encoding="utf-8")
        for term in finalizer_terms:
            if term in text:
                finalizer_hits.append({"file": p.relative_to(ROOT).as_posix(), "term": term})
    assert finalizer_hits == []

    evidence_docs = []
    for p in sorted((ROOT / "docs/recognition-v2.1/evidence").rglob("*.json")):
        raw = p.read_bytes()
        if b"recognition.evidence/1.0" not in raw:
            continue
        try:
            d = json.loads(raw.decode("utf-8"))
        except Exception:
            continue
        if isinstance(d, dict) and d.get("schema_version") == "recognition.evidence/1.0":
            evidence_docs.append(p.relative_to(ROOT).as_posix())
    assert evidence_docs == []

    build_occ = lines_with(evidence_json, "fun build(")
    assert len(build_occ) == 1
    build_line = build_occ[0]
    build_start = evidence_json.index("fun build(")
    build_block = evidence_json[build_start:evidence_json.index("val resultSha", build_start)]
    # Single line overload: evidence + one LineResult (+ optional resultJson).
    assert "line: LineResult" in build_block and "resultJson: String? = null" in build_block
    assert "lines: List<LineResult>" not in evidence_json
    assert "lineFingerprint = lineResultFingerprint(line)" in evidence_json
    assert "resultJsonSha256" in evidence_json and "require(resultSha == evidence.resultJsonSha256)" in evidence_json

    # S4 outcome evidence is one line: manifest metadata + only this ledger.
    assert "fun toRecognitionEvidence(" in s4_types
    assert "pageIndex = manifest.pageIndex" in s4_types and "pageId = manifest.pageId" in s4_types
    assert "sourceHash = manifest.source.fileHash" in s4_types
    assert "calls = calls" in s4_types
    assert "pendingList = pendingList" in s4_types

    # Runner validation gap: artifact identity and evidence page index are checked; no pageId/source hash/result hash check.
    assert "require(artifact.pageIndex == page.pageIndex && artifact.pageId == page.pageId)" in book_runner
    assert "require(artifact.evidence.pageIndex == page.pageIndex)" in book_runner
    for absent in ["artifact.evidence.pageId", "artifact.evidence.sourceHash", "artifact.resultJson", "resultJsonSha256"]:
        # resultJson appears in PageRecognitionArtifact/checkpoint code, so check inside the validation block only.
        pass
    val_start = book_runner.index("val artifact = task.run(page)")
    val_end = book_runner.index("completed[key] = artifact", val_start)
    require_block = book_runner[val_start:val_end]
    assert "artifact.evidence.pageId" not in require_block
    assert "artifact.evidence.sourceHash" not in require_block
    assert "artifact.evidence.preprocessVersion" not in require_block
    assert "artifact.resultJson" not in require_block
    assert "resultJsonSha256" not in require_block
    assert "artifact.evidence.pageIndex" in require_block

    runner_fields = parse_kotlin_fields(book_runner, "PageRecognitionArtifact")
    assert "lines" not in runner_fields["fields"] and "resultJson" in runner_fields["fields"] and "evidence" in runner_fields["fields"]

    # Existing mismatch test only makes artifact pageId wrong (and evidence pageId equally wrong), so it
    # passes before reaching the unguarded artifact-pageId-correct case.
    mismatch_test = tests[tests.index("fun bookRunnerMarksWrongPageIdentityAsPageFailureNotCrash()"):]
    mismatch_test = mismatch_test[:mismatch_test.index("\n    }\n", mismatch_test.index("fun bookRunnerMarksWrongPageIdentityAsPageFailureNotCrash()"))]
    assert 'pageId = "p999"' in mismatch_test
    assert 'fakeEvidence(0, "p999"' in mismatch_test
    assert "evidence.pageId" not in mismatch_test

    v19s = v19["summary"]
    assert v19s["line_results_total"] == 103 and v19s["events_total"] == 4448
    assert v19s["s5_inputs"]["score_assembler_implementations"] == 0
    assert v19s["s5_inputs"]["accepted_pages_possible_without_fabricating_evidence"] == 0
    assert v19s["s5_inputs"]["recognition_evidence_files_for_these_pages"] == 0
    assert v19s["manifest_backed"]["pages"] == 17 and v19s["manifest_backed"]["complete_against_manifest_pages"] == 16

    return {
        "v19_baseline_reverified_from_committed_json": {
            "line_results_total": 103,
            "events_total": 4448,
            "uncertainties_total": 167,
            "manifest_pages": 17,
            "manifest_complete_pages": 16,
            "accepted_pages_possible_without_fabricating_evidence": 0,
            "recognition_evidence_files_for_these_pages": 0,
            "score_assembler_implementations": 0,
            "note": "v19 totals are historical baseline over v12/v13/v15; v45 p001 is a 1.1 update of one already-seen v13 page, not a new page.",
        },
        "score_assembler": {
            "reference_files": refs,
            "production_implementations": [],
            "implementation_count": 0,
            "interface": anchor(SERVICES, services, "interface ScoreAssembler {"),
            "assemble_score_signature": anchor(SERVICES, services, "fun assembleScore(pages: List<AcceptedPage>): AssembledDraft"),
            "takes_context": False,
        },
        "page_finalizer": {
            "terms_searched": finalizer_terms,
            "hits": finalizer_hits,
            "implementation_count": 0,
        },
        "recognition_evidence_documents": {
            "evidence_tree_json_files_matching_schema": evidence_docs,
            "count": 0,
            "note": "Only actual JSON documents with schema_version recognition.evidence/1.0 count; audit summaries or S4 stub outputs are not evidence.",
        },
        "s4_to_evidence": {
            "anchor": anchor(S4_TYPES, s4_types, "fun toRecognitionEvidence("),
            "single_outcome_fields": ["manifest.pageIndex", "manifest.pageId", "manifest.source.fileHash", "manifest.preprocessVersion", "this outcome ledger calls/violations/corrections/pending"],
            "returns_one_page_shaped_evidence_per_line": True,
            "has_page_aggregator": False,
        },
        "bundle_builder": {
            "build_anchor": anchor(EVIDENCE_JSON, evidence_json, "fun build(", line=build_line),
            "signature_single_line_only": True,
            "requires": ["RecognitionEvidence evidence", "LineResult line", "optional resultJson"],
            "line_fingerprint_single_line": anchor(EVIDENCE_JSON, evidence_json, "val lineFingerprint = lineResultFingerprint(line)"),
            "checks_result_json_hash": True,
            "has_page_list_overload": False,
            "has_canonical_line_json_encoder_in_core_main": False,
        },
        "book_runner": {
            "artifact_fields": runner_fields,
            "artifact_contains_lines": False,
            "validates_artifact_page_index_and_page_id": True,
            "validates_evidence_page_index_only": True,
            "does_not_validate": [
                "evidence.pageId == requested pageId",
                "evidence.sourceHash/preprocessVersion linked to manifest",
                "evidence.resultJsonSha256 == sha256(artifact.resultJson)",
                "artifact.resultJson decodes to lines/evidence",
                "every manifest system present exactly once in artifact",
            ],
            "validation_anchor": anchor(BOOK_RUNNER, book_runner, "require(artifact.pageIndex == page.pageIndex && artifact.pageId == page.pageId)", line=unique_line(book_runner, "require(artifact.pageIndex == page.pageIndex && artifact.pageId == page.pageId)")),
            "evidence_validation_anchor": anchor(BOOK_RUNNER, book_runner, "require(artifact.evidence.pageIndex == page.pageIndex)", line=unique_line(book_runner, "require(artifact.evidence.pageIndex == page.pageIndex)")),
            "existing_mismatch_test_only_changes_artifact_page_id_with_evidence": True,
            "existing_mismatch_test_anchor": anchor(EVIDENCE_CACHE_TEST, tests, "fun bookRunnerMarksWrongPageIdentityAsPageFailureNotCrash()"),
            "accepts_mismatched_evidence_identity_or_hash": True,
            "note": "This is a static validation-surface finding in the in-memory research runner; no production store was modified and no real evidence was fabricated.",
        },
    }


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--output", default=str(DEFAULT_OUTPUT))
    args = ap.parse_args()

    input_meta = {}
    for rel in INPUT_PATHS:
        raw = (ROOT / rel).read_bytes()
        input_meta[rel] = {"bytes": len(raw), "sha256": sha256(raw)}

    score_sources = audit_score_sources()
    snapshot, _ = audit_current_line_snapshot()
    implementations = audit_implementations_and_evidence()

    report = {
        "schema": "guitar-score.recognition.v50.s5-q02-readiness/1",
        "date": "2026-12-22",
        "scope": "Read-only S5/Q-02 input readiness after LineResult 1.1/v45; static and evidence checks, no S5 implementation/calls.",
        "limits": [
            "Read-only audit; no KMP/contract/producer/threshold/model/product change.",
            "v45 four p001 outputs are an exact copied snapshot, already-seen research data; not new blind test, accuracy, or a Score.",
            "No AcceptedPage, Score, MusicXML, RecognitionEvidence, or evidence bundle is constructed or written as product/result data.",
            "Q-02 remains unapproved/unimplemented; recommendations here are decision input, not authorization.",
            "v19 historical totals remain the broad dataset audit; adding v45 observations does not make S5 inputs pass.",
        ],
        "inputs": input_meta,
        "score_schema_and_context": score_sources,
        "current_v45_p001_snapshot": snapshot,
        "implementations_and_evidence": implementations,
        "accepted_page_readiness": {
            "manifest_backed_research_pages_with_complete_lines": 16,
            "v45_p001_lines_manifest_complete": True,
            "recognition_evidence_documents": 0,
            "accepted_pages_constructible_without_fabrication": 0,
            "score_assembler_implementations": 0,
            "page_finalizer_implementations": 0,
            "observations_1_1_count_for_p001": 5,
            "observation_kind_count_for_p001": 1,
            "why_observations_do_not_unlock_s5": "Observations are auxiliary printed evidence, not measure/tick/voice/rhythm/playback semantics; only accidental is produced (5 total), Q-06 unresolved, and no real measure/rhythm/metadata/evidence page exists.",
        },
        "q02_decision_gaps_exposed_by_v50": [
            {
                "id": "Q02-G1",
                "issue": "Proposed ScoreAssemblyContext covers 7 of 18 required Score fields; parts is not included and no approved derivation exists (Part needs part_id/name/instrument/staff_count).",
                "needed_decision_or_design": "Add parts to explicit context or approve a deterministic part derivation; define Score.version constant and initial revision_history policy.",
            },
            {
                "id": "Q02-G2",
                "issue": "playback_map / tempo_map / rehearsal_marks / unparsed_nodes have no honest current source or approved empty/default policy; measures/slurs/key/time still require real music structure.",
                "needed_decision_or_design": "Keep missing facts blocking rather than filling defaults; specify which upstream recognizer produces them and how V21-203/V21-501 hand off; do not let page evidence finalizer imply Score completeness.",
            },
            {
                "id": "Q02-G3",
                "issue": "RecognitionEvidence has one page identity/result_json_sha256 but existing producer returns one page-shaped evidence per line (S4 outcome) and bundle builder takes exactly one LineResult + computes lineFingerprint.",
                "needed_decision_or_design": "Define canonical page result JSON (ordered multiple systems incl. observations), a page-level fingerprint, and one page RecognitionEvidence aggregator; then page-level bundle. Proposal Q-02B direction only, schema/behavior still to be approved/designed.",
            },
            {
                "id": "Q02-G4",
                "issue": "RecognitionBookRunner accepts an artifact whose pageId matches but evidence pageId/source/preprocess/result hash may disagree; it only checks evidence.pageIndex; artifact has resultJson/evidence but no lines.",
                "needed_decision_or_design": "Register D-088 (unfixed). Any page finalizer/AcceptedPage intake must revalidate manifest page/system order/crop hashes, evidence identity/source/hash, and result JSON/evidence pairing before acceptance; runner must not be treated as an accepted-page validator.",
            },
        ],
        "conclusions": {
            "q02_still_user_decision": True,
            "q02a_context_as_written_insufficient_for_Score_parts": True,
            "q02b_page_finalizer_needed": True,
            "s5_not_implemented": True,
            "accepted_pages_constructible": 0,
            "real_evidence_documents": 0,
            "observations_progress_does_not_equate_s5": True,
            "new_defect": "D-088",
        },
    }

    encoded = json.dumps(report, ensure_ascii=False, indent=2, sort_keys=True) + "\n"
    out = Path(args.output)
    out.write_text(encoded, encoding="utf-8")
    print(f"wrote {out} sha256={sha256(encoded.encode('utf-8'))}")
    print(json.dumps({
        "v45_snapshot_lines": report["current_v45_p001_snapshot"]["v45_lines"],
        "v45_events": report["current_v45_p001_snapshot"]["counts"]["events"],
        "v45_observations": report["current_v45_p001_snapshot"]["counts"]["observations"],
        "score_required": report["score_schema_and_context"]["score_field_summary"]["required_fields"],
        "context_fields": report["score_schema_and_context"]["score_field_summary"]["proposed_context_fields"],
        "accepted_pages": report["accepted_page_readiness"]["accepted_pages_constructible_without_fabrication"],
        "score_assembler_impl": report["implementations_and_evidence"]["score_assembler"]["implementation_count"],
        "evidence_files": report["implementations_and_evidence"]["recognition_evidence_documents"]["count"],
        "new_defect": "D-088",
    }, ensure_ascii=False, sort_keys=True))


if __name__ == "__main__":
    main()
