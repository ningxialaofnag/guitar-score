#!/usr/bin/env python3
"""Build the v52 synthetic two-system aggregation fixture (design data only).

All ids, hashes from labels, lines, calls and outcomes are synthetic fixtures.
This script writes no recognition output under contracts/ or product storage,
implements no finalizer and calls no model. It is intentionally plain stdlib so
the fixture bytes can be regenerated here.
"""
from __future__ import annotations

import copy
import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
OUT = HERE / "multisystem-aggregation-fixture-v52.json"


def h(label: str) -> str:
    return hashlib.sha256(label.encode("utf-8")).hexdigest()


PAGE_SOURCE = h("SYNTHETIC page source bytes (not an image)")
CROP1 = h("SYNTHETIC crop p000-s01 (not an image)")
CROP2 = h("SYNTHETIC crop p000-s02 (not an image)")

manifest = {
    "schema_version": "recognition.page_manifest/1.0",
    "page_index": 0,
    "page_id": "p000",
    "preprocess_version": "SYNTHETIC-FIXTURE-PREPROCESS/1",
    "render_dpi": 600.0,
    "source": {"file_hash": PAGE_SOURCE, "width_px": 2000, "height_px": 3000, "dpi": 600.0},
    "systems": [
        {
            "system_id": "p000-s01", "order": 1, "bbox_in_page": [100, 100, 1800, 600],
            "crop_ref": "synthetic-fixture-only/crops/p000-s01.png", "crop_sha256": CROP1,
            "crop_size_px": [1700, 500],
            "transform": {"offset_x": 100.0, "offset_y": 100.0, "scale_x": 1.0, "scale_y": 1.0, "rotation_deg": 0.0, "perspective": None},
            "line_spacing_px": 12.0,
        },
        {
            "system_id": "p000-s02", "order": 2, "bbox_in_page": [100, 700, 1800, 1200],
            "crop_ref": "synthetic-fixture-only/crops/p000-s02.png", "crop_sha256": CROP2,
            "crop_size_px": [1700, 500],
            "transform": {"offset_x": 100.0, "offset_y": 700.0, "scale_x": 1.0, "scale_y": 1.0, "rotation_deg": 0.0, "perspective": None},
            "line_spacing_px": 12.0,
        },
    ],
    "no_staff": False,
    "quality": {"status": "pass", "checks": []},
    "warnings": ["SYNTHETIC FIXTURE ONLY: logical manifest; crop_ref points to no real file and hashes label fixtures, not images"],
    "stage_versions": [{"name": "synthetic-fixture-not-a-stage", "version": "1", "params_hash": None}],
    "original_preserved": True,
}


def event(eid: str, step: str, alter: int, octave: int, y0: float, y1: float) -> dict:
    return {
        "id": eid, "kind": "note", "step": step, "alter": alter, "octave": octave,
        "duration": "1", "type": "quarter", "dots": 0, "rest": False, "grace": False,
        "voice": "v1", "staff": 1, "onset": "0", "tie": None, "slur": None, "tuplet": None,
        "notehead": None, "finger_left": None, "finger_right": None, "tech": None,
        "bbox": [0.2, y0, 0.3, y1], "confidence": 0.9,
    }


def uncertainty(uid: str, eid: str) -> dict:
    return {
        "id": uid, "measure": 1, "event_id": eid, "bbox": [0.2, 0.2, 0.3, 0.4],
        "reason": "SYNTHETIC FIXTURE uncertainty; not a model observation",
        "kind": "model_reported",
    }


def line(system_id: str, crop_sha: str, eid: str, step: str, alter: int, uid: str, observations: list) -> dict:
    return {
        "schema_version": "recognition.line_result/1.1",
        "system_id": system_id,
        "crop_sha256": crop_sha,
        "model_id": "SYNTHETIC-FIXTURE-NOT-A-MODEL",
        "model_version": "fixture-1",
        "prompt_version": "SYNTHETIC-FIXTURE-PROMPT/1",
        "coordinate_space": "line_crop_normalized",
        "clef": {"sign": "G", "line": 2, "octave_change": 0},
        "key": {"fifths": 0, "mode": "major"},
        "time": {"beats": 4, "beat_type": 4},
        "measures": [{
            "number": 1, "barline_end": "single", "attributes": None,
            "events": [event(eid, step, alter, 4, 0.2, 0.4)],
            "texts": [], "unknown_symbols": [],
            "warnings": ["SYNTHETIC FIXTURE ONLY: not read from an image and not a recognized score"],
        }],
        "uncertainties": [uncertainty(uid, eid)],
        "observations": observations,
    }


line1 = line("p000-s01", CROP1, "s01-n1", "C", 0, "s01-u1", [{
    "id": "s01-obs-1", "kind": "accidental", "bbox": [0.11, 0.2, 0.17, 0.32],
    "confidence": 0.9, "event_ids": ["s01-n1"], "glyph": "sharp",
}])
line2 = line("p000-s02", CROP2, "s02-n1", "G", 0, "s02-u1", [])


def call(cid: str, stage: str, sysid: str, crop: str, started: str, latency: int, tin: int, tout: int, cost) -> dict:
    return {
        "attempt_id": f"attempt-{cid}", "stage": stage, "system_id": sysid, "crop_sha256": crop,
        "model_id": "SYNTHETIC-FIXTURE-ZERO-COST-OR-COSTED-STUB-NOT-A-MODEL" if cost == 0.0 else "SYNTHETIC-FIXTURE-NOT-A-MODEL",
        "model_version": "fixture-1", "prompt_version": "SYNTHETIC-FIXTURE-PROMPT/1",
        "prompt_hash": h(f"prompt-{cid}"), "reasoning_effort": "high", "params_hash": h(f"params-{cid}"),
        "cache_key": h(f"cache-{cid}"), "cache_hit": False, "started_at": started,
        "latency_ms": latency, "token_in": tin, "token_out": tout, "cost_usd": cost,
        "raw_response_sha256": h(f"response-{cid}"), "stop_reason": "end_turn", "error": None,
    }


c1 = call("s01-review", "s4_review", "p000-s01", CROP1, "2026-12-22T09:00:00Z", 100, 10, 5, 0.0)
c2 = call("s01-final", "s4_final", "p000-s01", CROP1, "2026-12-22T09:00:01Z", 200, 20, 10, 0.02)
c3_known = call("s02-review", "s4_review", "p000-s02", CROP2, "2026-12-22T09:00:02Z", 300, 30, 15, 0.01)
c3_unknown = copy.deepcopy(c3_known)
c3_unknown["cost_usd"] = None
c4 = call("s02-final", "s4_final", "p000-s02", CROP2, "2026-12-22T09:00:03Z", 400, 40, 20, 0.03)

violation1 = {
    "schema_version": "recognition.violation/1.0", "id": "s01-violation-1", "code": "R-04",
    "severity": "error", "page_index": 0, "system_id": "p000-s01", "measure": 1,
    "bbox_in_page": None, "message": "SYNTHETIC FIXTURE ONLY: unresolved R-04 after fixture outcome (not a real detected error)",
    "evidence": {"expected": "1", "actual": "0", "details": "synthetic acceptance fixture"},
}
violation2 = {
    "schema_version": "recognition.violation/1.0", "id": "s02-violation-1", "code": "R-02",
    "severity": "error", "page_index": 0, "system_id": "p000-s02", "measure": 1,
    "bbox_in_page": [500, 800, 600, 900], "message": "SYNTHETIC FIXTURE ONLY: unresolved R-02 after fixture outcome (not a real detected error)",
    "evidence": {"expected": "4", "actual": "1", "details": "synthetic acceptance fixture"},
}
correction2 = {
    "correction_id": "s02-corr-1", "round": 1, "trigger": "rule_violation", "event_id": "s02-n1", "measure": 1,
    "bbox_in_page": [550, 800, 650, 900], "before": {"type": "eighth", "duration": "1/2"}, "after": {"type": "quarter", "duration": "1"},
    "reason": "SYNTHETIC FIXTURE ONLY: accepted correction example, not a model correction",
    "evidence_crop_sha256": CROP2, "model_id": "SYNTHETIC-FIXTURE-NOT-A-MODEL", "reasoning_effort": "high",
    "applied_at": "2026-12-22T09:00:05Z", "revalidation_passed": True,
}
pending1 = {
    "id": "s01-pending-1", "kind": "violation", "measure": 1, "bbox_in_page": None,
    "reason": "SYNTHETIC FIXTURE ONLY: unresolved R-04 example", "detail": "not a real S4 verdict; finalizer must preserve pending",
}
pending2 = {
    "id": "s02-pending-1", "kind": "uncertain", "measure": 1, "bbox_in_page": None,
    "reason": "SYNTHETIC FIXTURE ONLY: unresolved uncertainty example", "detail": None,
}

# Logical projections of two S4 outcomes: only fields consumed by page evidence
# aggregation. They are not serialized KMP S4VerificationOutcome objects.
outcomes = [
    {"system_id": "p000-s01", "line_system_id": "p000-s01", "calls": [c1, c2], "violations": [violation1], "corrections": [], "pending_list": [pending1]},
    {"system_id": "p000-s02", "line_system_id": "p000-s02", "calls": [c3_known, c4], "violations": [violation2], "corrections": [correction2], "pending_list": [pending2]},
]

base_identity = {
    "page_index": 0, "page_id": "p000", "source_hash": PAGE_SOURCE,
    "preprocess_version": "SYNTHETIC-FIXTURE-PREPROCESS/1",
    "cache_policy_version": "SYNTHETIC-FIXTURE-CACHE-POLICY/1",
    "schema_version": "recognition.evidence/1.0", "stage_timings": [],
}
wall_ms = 1250  # explicitly supplied page wall clock; deliberately != sum(call.latency_ms)=1000
known_calls = [copy.deepcopy(c1), copy.deepcopy(c2), copy.deepcopy(c3_known), copy.deepcopy(c4)]
unknown_calls = [copy.deepcopy(c1), copy.deepcopy(c2), copy.deepcopy(c3_unknown), copy.deepcopy(c4)]
common_arrays = {
    "violations": [copy.deepcopy(violation1), copy.deepcopy(violation2)],
    "corrections": [copy.deepcopy(correction2)],
    "pending_list": [copy.deepcopy(pending1), copy.deepcopy(pending2)],
}

fixture = {
    "fixture_version": "V21-203/S5-Q02-v52-synthetic-aggregation/1",
    "status": "fixture design and conditional hand expectation only; finalizer/page result schema not approved or implemented; no real recognition output",
    "synthetic_only": True,
    "not_contract": True,
    "page_manifest": manifest,
    "lines": [line1, line2],
    "outcome_projections": outcomes,
    "cost_scenarios": {
        "all_known": {"call_cost_overrides": {}, "note": "c3 cost 0.01; c1 explicit 0.0 is known zero and must not turn total into null"},
        "one_unknown": {"call_cost_overrides": {"attempt-s02-review": None}, "note": "c3 cost becomes null; token totals still known; total cost must be null, never 0 or partial sum"},
    },
    "page_inputs": {"wall_ms": wall_ms, "cache_policy_version": base_identity["cache_policy_version"], "stage_timings": []},
    "expected_aggregate_leaves": {
        "identity": copy.deepcopy(base_identity),
        "all_known": {
            "calls": known_calls, **copy.deepcopy(common_arrays),
            "totals": {"wall_ms": wall_ms, "calls": 4, "token_in": 100, "token_out": 50, "cost_usd": 0.06},
        },
        "one_unknown": {
            "calls": unknown_calls, **copy.deepcopy(common_arrays),
            "totals": {"wall_ms": wall_ms, "calls": 4, "token_in": 100, "token_out": 50, "cost_usd": None},
        },
    },
    "expected_line_preservation": {
        "p000-s01": {"schema_version": "recognition.line_result/1.1", "event_ids": ["s01-n1"], "uncertainty_ids": ["s01-u1"], "observation_ids": ["s01-obs-1"], "observation_kinds": ["accidental"]},
        "p000-s02": {"schema_version": "recognition.line_result/1.1", "event_ids": ["s02-n1"], "uncertainty_ids": ["s02-u1"], "observation_ids": [], "observation_kinds": []},
    },
    "not_in_expected_aggregate": {
        "result_json_sha256": "NOT SET: canonical multi-line page result encoding is not approved/defined (AC-21); these leaves are not a complete RecognitionEvidence or bundle",
        "result_bytes": "NOT SET",
        "bundle_fingerprint": "NOT SET: page-level bundle API/fingerprint policy not approved (AC-22)",
    },
    "open_policy_questions": [
        {"id": "POL-01", "question": "Canonical multi-line page result JSON shape/version, field order/string escaping and hash: AC-21 cannot have a golden SHA-256 yet; no schema/format is invented here.", "owner": "user Q-02-G3 then A0"},
        {"id": "POL-02", "question": "Page evidence stage_timings: who supplies them and in what order? Outcome.ledger has calls but no separate stage timings. Fixture passes explicit empty list only as a stub, not as final policy.", "owner": "Q-02-G3/A0"},
        {"id": "POL-03", "question": "Confirm page totals.wall_ms is the explicitly measured page wall clock (fixture 1250, not sum call latency 1000) and its field/API input; proposal direction says caller supplies actual wall clock.", "owner": "Q-02-G3/A0"},
        {"id": "POL-04", "question": "Zero-call page total cost: existing per-line toRecognitionEvidence uses null for empty calls, but page-level case is not specified. Fixture always has four calls and does not decide this.", "owner": "Q-02-G3/A0"},
        {"id": "POL-05", "question": "Cross-system duplicate violation/correction/pending ids: fixture uses unique ids and requires no silent dedupe; whether finalizer rejects duplicates or preserves with another identity policy is not decided.", "owner": "Q-02-G3/A0"},
        {"id": "POL-06", "question": "Q-06 remains unresolved: examples are unresolved after S4; finalizer must preserve given active violations/pending and not reinterpret them as resolved/false-positive.", "owner": "user Q-06 (fixture only preserves inputs)"},
    ],
}

OUT.write_text(json.dumps(fixture, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
print(f"wrote {OUT}")
