#!/usr/bin/env python3
"""Read-only replay of R213 p01 review merges.

Reproduces the merge semantics of ``LlmRecognitionEngine.kt`` (Kotlin) on the
captured ``calls.json`` responses and cross-checks the result against
``final-draft.json`` and ``stage-scores.json``.  It also emits prompt-section
and diff statistics for every calibrate call.

Only reads files below the run directory; writes only the two JSON files next
to this script (unless --check-only is used).  No truth, verifier or production
source file is read or modified.

Run:
    python3 merge_replay.py
    python3 merge_replay.py --check-only
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import sys
from collections import Counter
from fractions import Fraction
from pathlib import Path

SCHEMA_REPLAY = "r213-p01-merge-replay-v1"
SCHEMA_PROMPTS = "r213-p01-prompt-diff-stats-v1"
SCRIPT = Path(__file__).resolve()
GUITAR_ROOT = SCRIPT.parents[6]
WORKSPACE = GUITAR_ROOT.parent
HOUSE = "docs/quality/evidence/R213/diagnostics/stage-provenance"
DEFAULT_RUN = GUITAR_ROOT / "docs/quality/evidence/R213/runs/p01"


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def relpath(path: Path) -> str:
    try:
        return path.resolve().relative_to(WORKSPACE).as_posix()
    except ValueError:
        return str(path)


def load_json(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


# ── Kotlin value semantics (ModelTypes.kt:55-113, 116-171, 216-358) ─────────

def rational_text(value) -> str:
    """Rational.parse + Rational.toString: always reduced; integer iff den=1."""
    s = str(value).strip()
    if "/" in s:
        parts = s.split("/")
        if len(parts) != 2:
            raise ValueError(f"bad rational: {value!r}")
        f = Fraction(int(parts[0]), int(parts[1]))
    elif "." in s:
        neg = s.startswith("-")
        body = s.removeprefix("-").removeprefix("+")
        bits = body.split(".")
        if len(bits) != 2 or not bits[0] or not bits[1] or not bits[1].isdigit():
            raise ValueError(f"bad decimal rational: {value!r}")
        num = int(bits[0] + bits[1])
        f = Fraction(-num if neg else num, 10 ** len(bits[1]))
    else:
        f = Fraction(int(s), 1)
    return str(f.numerator) if f.denominator == 1 else f"{f.numerator}/{f.denominator}"


def int_required(value) -> int:
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        raise ValueError(f"expected JSON number, got {value!r}")
    return int(value)


def int_or_none(value):
    if value is None:
        return None
    return int_required(value)


def str_or_none(value):
    if value is None:
        return None
    if not isinstance(value, str):
        raise ValueError(f"expected string or null, got {value!r}")
    return value


def bool_default(o: dict, key: str, default: bool = False) -> bool:
    v = o.get(key, default)
    if v is None:
        return default
    if not isinstance(v, bool):
        raise ValueError(f"{key}: expected bool, got {v!r}")
    return v


def parse_attributes(o: dict) -> dict:
    t = o["time"]
    c = o["clef"]
    return {
        "key_fifths": int_required(o["key_fifths"]),
        "time_beats": int_required(t["beats"]),
        "time_beat_type": int_required(t["beat_type"]),
        "clef_sign": str(c["sign"]).upper(),
        "clef_line": int_required(c["line"]),
        "clef_octave_change": int_or_none(c.get("octave_change")) if c.get("octave_change") is not None else 0,
    }


def parse_event(o: dict) -> dict:
    rest = bool_default(o, "rest", False)
    step = o.get("step")
    if step is not None:
        if not isinstance(step, str):
            raise ValueError("step must be string or null")
        step = step.upper()
    octave = int_or_none(o.get("octave"))
    if not rest:
        if step not in list("ABCDEFG"):
            raise ValueError(f"bad step: {step!r}")
        if octave is None:
            raise ValueError("pitched event missing octave")
    grace = bool_default(o, "grace", False)
    if grace:
        duration = "0"
    else:
        if o.get("duration") is None:
            raise ValueError("non-grace event missing duration")
        duration = rational_text(o["duration"])
    tuplet = o.get("tuplet") if isinstance(o.get("tuplet"), dict) else None
    tremolo = o.get("tremolo") if isinstance(o.get("tremolo"), dict) else None
    return {
        "voice": str(o["voice"]),
        "staff": int_or_none(o.get("staff")) if o.get("staff") is not None else 1,
        "onset": rational_text(o["onset"]),
        "duration": duration,
        "rest": rest,
        "step": step,
        "alter": int_or_none(o.get("alter")) if o.get("alter") is not None else 0,
        "octave": octave,
        "grace": grace,
        "notehead": str_or_none(o.get("notehead")),
        "tie_start": bool_default(o, "tie_start", False),
        "tie_stop": bool_default(o, "tie_stop", False),
        "slur_start": int_or_none(o.get("slur_start")),
        "slur_stop": int_or_none(o.get("slur_stop")),
        "tuplet_actual": int_or_none(tuplet.get("actual")) if tuplet is not None else None,
        "tuplet_normal": int_or_none(tuplet.get("normal")) if tuplet is not None else None,
        "tremolo_strokes": int_or_none(tremolo.get("strokes")) if tremolo is not None else None,
        "tremolo_type": str_or_none(tremolo.get("type")) if tremolo is not None else None,
    }


def parse_measure(o: dict) -> dict:
    number = int_required(o["number"])
    events_in = o["events"]
    if not isinstance(events_in, list):
        raise ValueError(f"m{number}: events must be array")
    events = [parse_event(e) for e in events_in]
    attrs = o.get("attributes")
    attrs = parse_attributes(attrs) if attrs is not None else None
    bbox_raw = o.get("bbox")
    bbox = None
    if isinstance(bbox_raw, list):
        if len(bbox_raw) != 4:
            raise ValueError(f"m{number}: bbox must have 4 numbers")
        vals = []
        for x in bbox_raw:
            if isinstance(x, bool) or not isinstance(x, (int, float)):
                raise ValueError(f"m{number}: bbox item not a number")
            vals.append(float(x))
        bbox = vals
    return {"number": number, "attributes": attrs, "events": events, "bbox": bbox}


def parse_uncertainty(o: dict) -> dict:
    detail = o["detail"]
    if not isinstance(detail, str):
        raise ValueError("uncertainty detail must be string")
    return {
        "measure": int_or_none(o.get("measure")),
        "voice": str_or_none(o.get("voice")),
        "onset": str_or_none(o.get("onset")),
        "detail": detail,
    }


def parse_change(o: dict) -> dict:
    for k in ("location", "before", "after", "evidence"):
        if not isinstance(o.get(k), str):
            raise ValueError(f"change {k} must be string")
    return {
        "measure": int_required(o["measure"]),
        "location": o["location"],
        "before": o["before"],
        "after": o["after"],
        "evidence": o["evidence"],
        "crop_id": str_or_none(o.get("crop_id")),
    }


def extract_json_object(text: str) -> str:
    t = text.strip()
    if t.startswith("{") and t.endswith("}"):
        return t
    m = re.match(r"^```(?:json)?\s*\n([\s\S]*?)\n```$", t)
    if m:
        return m.group(1).strip()
    raise ValueError("response is not a single JSON object nor one fenced block")


def parse_system(text: str) -> dict:
    root = json.loads(extract_json_object(text))
    if not isinstance(root, dict):
        raise ValueError("root is not object")
    sa = root.get("start_attributes")
    start = parse_attributes(sa) if sa is not None else None
    measures_in = root.get("measures")
    if not isinstance(measures_in, list):
        raise ValueError("measures must be array")
    measures = [parse_measure(m) for m in measures_in]
    uncs_in = root.get("uncertainties")
    if uncs_in is None:
        uncs = []
    elif isinstance(uncs_in, list):
        uncs = [parse_uncertainty(u) for u in uncs_in]
    else:
        raise ValueError("uncertainties must be array")
    changes_in = root.get("changes")
    if changes_in is None:
        changes = []
    elif isinstance(changes_in, list):
        changes = [parse_change(c) for c in changes_in]
    else:
        raise ValueError("changes must be array")
    return {"start_attributes": start, "measures": measures, "uncertainties": uncs, "changes": changes}


def attrs_to_json(a):
    if a is None:
        return None
    return {
        "key_fifths": a["key_fifths"],
        "time": {"beats": a["time_beats"], "beat_type": a["time_beat_type"]},
        "clef": {"sign": a["clef_sign"], "line": a["clef_line"], "octave_change": a["clef_octave_change"]},
    }


def unc_key(u: dict) -> str:
    return "{}|{}|{}|{}".format(
        "?" if u["measure"] is None else u["measure"],
        "?" if u["voice"] is None else u["voice"],
        "?" if u["onset"] is None else u["onset"],
        u["detail"],
    )


def unc_public(u: dict) -> dict:
    out = {"detail": u["detail"]}
    if u["measure"] is not None:
        out["measure"] = u["measure"]
    if u["voice"] is not None:
        out["voice"] = u["voice"]
    if u["onset"] is not None:
        out["onset"] = u["onset"]
    return out


def distinct_uncertainties(items: list[dict]) -> list[dict]:
    """distinctBy(key) first, then trim detail and drop blank (Kotlin :500-501)."""
    seen = set()
    out = []
    for u in items:
        k = unc_key(u)
        if k in seen:
            continue
        seen.add(k)
        detail = u["detail"].strip()
        if not detail:
            continue
        v = dict(u)
        v["detail"] = detail
        out.append(v)
    return out


def event_canonical(e: dict) -> str:
    """DraftEvent.canonical (ModelTypes.kt:179-194)."""
    p = "-" if e["rest"] else f"{e['step'] if e['step'] is not None else '?'}{e['alter']}{e['octave'] if e['octave'] is not None else '?'}"
    return (
        f"m|v={e['voice']}|s={e['staff']}|on={e['onset']}|dur={e['duration']}"
        f"|rest={str(e['rest']).lower()}|grace={str(e['grace']).lower()}|p={p}"
        f"|head={e['notehead'] if e['notehead'] is not None else ''}"
        f"|tie={'S' if e['tie_start'] else ''}{'s' if e['tie_stop'] else ''}"
        f"|slur={e['slur_start'] if e['slur_start'] is not None else ''}/{e['slur_stop'] if e['slur_stop'] is not None else ''}"
        f"|tup={e['tuplet_actual'] if e['tuplet_actual'] is not None else ''}:{e['tuplet_normal'] if e['tuplet_normal'] is not None else ''}"
        f"|trem={e['tremolo_strokes'] if e['tremolo_strokes'] is not None else ''}:{e['tremolo_type'] if e['tremolo_type'] is not None else ''}"
    )


def same_musical_content(a: dict, b: dict) -> bool:
    """a.events == b.events && a.attributes == b.attributes; bbox ignored."""
    return a["number"] == b["number"] and a["events"] == b["events"] and a["attributes"] == b["attributes"]


def effective_end_attributes(start, measures):
    a = start
    for m in sorted(measures, key=lambda x: x["number"]):
        if m["attributes"] is not None:
            a = m["attributes"]
    return a


# ── DraftDiffer (Validator.kt:160-181) ─────────────────────────────────────

def draft_differ(initial: list[dict], blind: list[dict]) -> list[tuple[int, str]]:
    a = {m["number"]: m for m in initial}
    b = {m["number"]: m for m in blind}
    out: list[tuple[int, str]] = []
    for n in sorted(set(a) | set(b)):
        ma, mb = a.get(n), b.get(n)
        if ma is None:
            out.append((n, "measure_missing_initial"))
            continue
        if mb is None:
            out.append((n, "measure_missing_blind"))
            continue
        if ma["attributes"] != mb["attributes"]:
            out.append((n, "attributes"))
        ca = sorted(event_canonical(e) for e in ma["events"])
        cb = sorted(event_canonical(e) for e in mb["events"])
        if ca == cb:
            continue
        count_a, count_b = Counter(ca), Counter(cb)
        for k in sorted(set(count_a) | set(count_b)):
            na, nb = count_a.get(k, 0), count_b.get(k, 0)
            for _ in range(max(0, na - nb)):
                out.append((n, "event_only_initial"))
            for _ in range(max(0, nb - na)):
                out.append((n, "event_only_blind"))
    return out


# ── Prompt section extraction (Prompts.kt:67-138) ───────────────────────────

CAL_MARK = "待审候选相关小节：\n"
CAL_DIFF = "\n\n程序差异：\n"
CAL_ISSUE = "\n\n程序硬校验红点：\n"
CAL_UNC = "\n\n两轮不确定：\n"
CROP_MARK = "\n\n可用原图："
CAL_END = "。请只输出被裁决/修正的小节"
AUD_CAND = "从图片重新逐小节核对并修正：\n"
AUD_ISSUE = "\n\n程序硬校验红点：\n"
CROP_STOP = "。请"


def extract_between(text: str, start_marker: str, end_marker: str, start_from: int = 0) -> tuple[str, int, int]:
    i = text.index(start_marker, start_from)
    j = text.index(end_marker, i + len(start_marker))
    return text[i + len(start_marker):j], i, j + len(end_marker)


def calibrate_sections(prompt: str) -> dict:
    candidate, _, pos = extract_between(prompt, CAL_MARK, CAL_DIFF)
    j = prompt.index(CAL_ISSUE, pos)
    diff = prompt[pos:j]
    pos = j + len(CAL_ISSUE)
    j = prompt.index(CAL_UNC, pos)
    issue = prompt[pos:j]
    pos = j + len(CAL_UNC)
    j = prompt.index(CROP_MARK, pos)
    unc = prompt[pos:j]
    pos = j + len(CROP_MARK)
    j = prompt.index(CAL_END, pos)
    crops = prompt[pos:j]
    return {"candidate_json": candidate, "diff_text": diff, "issue_text": issue, "unc_text": unc, "crops_text": crops}


def review_candidate_json(prompt: str) -> str:
    return extract_between(prompt, AUD_CAND, AUD_ISSUE)[0]


def crop_ids_from_prompt(prompt: str) -> set[str]:
    m = re.search(r"可用原图：(.*?)。请", prompt, re.S)
    if not m:
        return set()
    return set(re.findall(r"([A-Za-z0-9_./-]+)=原图裁块", m.group(1)))


def parse_diff_lines(text: str) -> list[tuple[int, str]]:
    out: list[tuple[int, str]] = []
    for line in text.split("\n"):
        if not line.startswith("- m"):
            continue
        m = re.match(r"^- m(\d+) ([a-z_]+):", line)
        if not m:
            raise ValueError(f"unrecognized diff line: {line[:120]!r}")
        out.append((int(m.group(1)), m.group(2)))
    return out


# ── Replay helpers ──────────────────────────────────────────────────────────

def measures_fingerprint(measures: list[dict]) -> str:
    return hashlib.sha256(
        json.dumps(measures, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")
    ).hexdigest()


def state_digest(measures: list[dict], uncertainties: list[dict]) -> str:
    payload = {
        "measures": measures,
        "uncertainties": [unc_public(u) for u in uncertainties],
    }
    return hashlib.sha256(
        json.dumps(payload, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode("utf-8")
    ).hexdigest()


def proposed_delta(before: dict, after: dict) -> dict:
    bc = [event_canonical(e) for e in before["events"]]
    ac = [event_canonical(e) for e in after["events"]]
    cb, ca = Counter(bc), Counter(ac)
    return {
        "measure": before["number"],
        "event_count_before": len(bc),
        "event_count_after": len(ac),
        "before_event_canonicals": bc,
        "after_event_canonicals": ac,
        "removed_events": sorted((cb - ca).elements()),
        "added_events": sorted((ca - cb).elements()),
        "order_only_event_change": (cb == ca and bc != ac),
        "before_attributes": before["attributes"],
        "after_attributes": after["attributes"],
        "attributes_changed": before["attributes"] != after["attributes"],
        "before_bbox": before["bbox"],
        "after_bbox": after["bbox"],
        "bbox_changed": before["bbox"] != after["bbox"],
    }


def make_source_hashes() -> dict:
    paths = {
        "LlmRecognitionEngine.kt": GUITAR_ROOT / "core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/LlmRecognitionEngine.kt",
        "ModelTypes.kt": GUITAR_ROOT / "core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/ModelTypes.kt",
        "Validator.kt": GUITAR_ROOT / "core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/Validator.kt",
        "Prompts.kt": GUITAR_ROOT / "core/llmomr/src/commonMain/kotlin/com/guitarscore/core/llmomr/Prompts.kt",
    }
    return {name: {"path": relpath(p), "sha256": sha256_file(p)} for name, p in paths.items()}


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--run-dir", type=Path, default=DEFAULT_RUN, help="R213/p01 run directory")
    ap.add_argument("--out-dir", type=Path, default=SCRIPT.parent, help="output directory")
    ap.add_argument("--check-only", action="store_true", help="recompute, assert, compare existing JSON; do not write")
    args = ap.parse_args()
    run_dir: Path = args.run_dir.resolve()
    out_dir: Path = args.out_dir.resolve()
    out_dir.mkdir(parents=True, exist_ok=True)

    calls_path = run_dir / "calls.json"
    final_path = run_dir / "final-draft.json"
    stage_scores_path = run_dir / "stage-scores.json"
    calls = load_json(calls_path)
    final_draft = load_json(final_path)
    stage_scores = load_json(stage_scores_path)

    call_by_index = {c["call_index"]: c for c in calls}
    if len(call_by_index) != len(calls):
        raise AssertionError("duplicate call_index in calls.json")

    records: dict[int, dict] = {}
    assertion_failures: list[str] = []

    def check(cond: bool, message: str):
        if not cond:
            assertion_failures.append(message)

    # ── 1. initial: mergeInitial; start attributes only the first system are page initial.
    initial_calls = sorted([c for c in calls if c["stage"] == "initial"], key=lambda c: c["system_index"])
    check(len(initial_calls) == 6, "expected 6 initial calls")
    initial_drafts: dict[int, dict] = {}
    system_ranges: dict[int, tuple[int, int]] = {}
    initial_inherited: dict[int, dict | None] = {}
    initial_starts: dict[int, dict | None] = {}
    all_initial_unc: list[dict] = []
    inherited = None
    next_measure = None
    for c in initial_calls:
        check(c["parsed"] is True, f"initial call {c['call_index']} not parsed")
        d = parse_system(c["response_text"])
        sys_idx = c["system_index"]
        sys_start = d["start_attributes"] if d["start_attributes"] is not None else inherited
        check(sys_start is not None, f"initial sys{sys_idx} has no start attributes")
        check(bool(d["measures"]), f"initial sys{sys_idx} has no measures")
        first_no, last_no = d["measures"][0]["number"], d["measures"][-1]["number"]
        if next_measure is not None:
            check(first_no == next_measure, f"initial sys{sys_idx} starts at {first_no}, expected {next_measure}")
        else:
            check(first_no == final_draft["first_measure"], "first measure does not match final-draft.first_measure")
        initial_inherited[sys_idx] = inherited
        initial_starts[sys_idx] = sys_start
        initial_drafts[sys_idx] = d
        system_ranges[sys_idx] = (first_no, last_no)
        all_initial_unc.extend(d["uncertainties"])
        inherited = effective_end_attributes(sys_start, d["measures"])
        next_measure = last_no + 1
        records[c["call_index"]] = {
            "call_index": c["call_index"],
            "stage": "initial",
            "round": c["round"],
            "system_index": sys_idx,
            "label": c["label"],
            "classification": "initial_merged",
            "system_range": [first_no, last_no],
            "measures_added": [m["number"] for m in d["measures"]],
            "start_attributes_returned": attrs_to_json(d["start_attributes"]),
            "start_attributes_effective_for_this_system": attrs_to_json(sys_start),
            "start_attributes_persisted_to_page": None,  # filled below for sys1 only
            "uncertainties_added_raw": len(d["uncertainties"]),
        }
    first_sys = min(initial_drafts)
    page_initial = initial_starts[first_sys]
    records[initial_calls[0]["call_index"]]["start_attributes_persisted_to_page"] = attrs_to_json(page_initial)
    measures = sorted([m for d in initial_drafts.values() for m in d["measures"]], key=lambda m: m["number"])
    initial_measures = measures
    stage_rows = []
    score_by_stage = {s["stage"]: s for s in stage_scores}
    def add_stage_row(label, score_name, measures_snapshot, unc_snapshot, call_idxs, merged=True):
        nonrest = sum(1 for m in measures_snapshot for e in m["events"] if not e["rest"])
        total = sum(len(m["events"]) for m in measures_snapshot)
        score = score_by_stage[score_name]
        row = {
            "stage": label,
            "score_stage": score_name,
            "merged_into_answer": merged,
            "call_indices": call_idxs,
            "measure_count": len(measures_snapshot),
            "event_count_total": total,
            "pitched_nonrest_event_count": nonrest,
            "uncertainty_count": len(unc_snapshot),
            "stage_scores_reference": {
                "note_count": score["note_count"],
                "uncertainty_count": score["uncertainty_count"],
                "blocking_issues": score["blocking_issues"],
                "strict_note_accuracy": score["strict_note_accuracy"],
            },
            "measures_sha256": measures_fingerprint(measures_snapshot),
            "state_sha256": state_digest(measures_snapshot, unc_snapshot),
        }
        stage_rows.append(row)
        check(nonrest == score["note_count"], f"{label}: nonrest count {nonrest} != stage score {score['note_count']}")
        check(len(unc_snapshot) == score["uncertainty_count"], f"{label}: uncertainty count {len(unc_snapshot)} != stage score {score['uncertainty_count']}")
        return row

    add_stage_row("initial", "initial", measures, all_initial_unc, [c["call_index"] for c in initial_calls])

    # ── 2. blind: diagnostic only; never merged into the answer state.
    blind_calls = sorted([c for c in calls if c["stage"] == "blind"], key=lambda c: c["system_index"])
    check(len(blind_calls) == 6, "expected 6 blind calls")
    blind_measures: list[dict] = []
    blind_unc: list[dict] = []
    extra_diffs: list[tuple[int, str]] = []
    for c in blind_calls:
        check(c["parsed"] is True, f"blind call {c['call_index']} not parsed")
        d = parse_system(c["response_text"])
        sys_idx = c["system_index"]
        range_first, _ = system_ranges[sys_idx]
        b_start = d["start_attributes"] if d["start_attributes"] is not None else initial_inherited[sys_idx]
        if b_start != initial_starts[sys_idx]:
            extra_diffs.append((range_first, "system_attributes"))
        blind_measures.extend(d["measures"])
        blind_unc.extend(d["uncertainties"])
        records[c["call_index"]] = {
            "call_index": c["call_index"],
            "stage": "blind",
            "round": c["round"],
            "system_index": sys_idx,
            "label": c["label"],
            "classification": "blind_not_merged",
            "merged_into_answer": False,
            "measures_returned": [m["number"] for m in d["measures"]],
            "start_attributes_returned": attrs_to_json(d["start_attributes"]),
            "uncertainties_returned": len(d["uncertainties"]),
        }
    blind_sorted = sorted(blind_measures, key=lambda m: m["number"])
    combined_unc = distinct_uncertainties(all_initial_unc + blind_unc)
    add_stage_row("blind", "blind", blind_sorted, combined_unc, [c["call_index"] for c in blind_calls], merged=False)
    replayed_diffs = draft_differ(initial_measures, blind_sorted) + extra_diffs

    # ── 3. calibrate: affected systems in ascending system order (source task order).
    uncertainties = list(combined_unc)
    changes_accum: list[dict] = []
    change_owner: list[int] = []

    def run_stage(stage_name: str, round_value: int | None, score_name: str, calibrate: bool):
        nonlocal measures, uncertainties
        stage_calls = [c for c in calls if c["stage"] == stage_name and (round_value is None or c["round"] == round_value)]
        parsed_calls = [c for c in stage_calls if c.get("parsed") is True]
        parsed_calls.sort(key=lambda c: c["system_index"])
        next_unc = list(uncertainties)
        for c in stage_calls:
            if c.get("parsed") is not True:
                records[c["call_index"]] = {
                    "call_index": c["call_index"],
                    "stage": c["stage"],
                    "round": c["round"],
                    "system_index": c["system_index"],
                    "label": c["label"],
                    "classification": "parse_failed",
                    "parse_error": c.get("parse_error"),
                    "merged_into_answer": False,
                }
        for c in parsed_calls:
            d = parse_system(c["response_text"])
            prompt = c["request_user"]
            sys_idx = c["system_index"]
            sys_range = system_ranges[sys_idx]
            if calibrate:
                sections = calibrate_sections(prompt)
                candidate_draft = parse_system(sections["candidate_json"])
                before = candidate_draft["measures"]
                nums = {m["number"] for m in before}
                scope_label = "affected_measure_numbers"
            else:
                candidate_draft = parse_system(review_candidate_json(prompt))
                before = candidate_draft["measures"]
                nums = set(range(sys_range[0], sys_range[1] + 1))
                scope_label = "system_range"
            # The captured candidate is the exact `before` list passed to mergeReviewMeasures.
            cur_in_scope = [m for m in measures if m["number"] in nums]
            check({m["number"]: m for m in cur_in_scope} == {m["number"]: m for m in before},
                  f"call {c['call_index']}: current state differs from prompt candidate")
            check({m["number"] for m in before}.issubset(set(range(sys_range[0], sys_range[1] + 1))),
                  f"call {c['call_index']}: candidate outside system range")
            valid_crops = crop_ids_from_prompt(prompt)
            state_before = state_digest(measures, next_unc)
            before_by = {m["number"]: m for m in before}
            returned_by = {m["number"]: m for m in d["measures"]}  # associateBy keeps last
            applied: list[int] = []
            noop: list[int] = []
            bbox_only: list[int] = []
            rejected = []
            missing = []
            accepted_transitions = []
            for m in before:
                after = returned_by.get(m["number"])
                if after is None:
                    missing.append({"measure": m["number"], "issue": "REVIEW_MISSING_MEASURE"})
                    continue
                if same_musical_content(after, m):
                    noop.append(m["number"])
                    if after["bbox"] != m["bbox"]:
                        bbox_only.append({"measure": m["number"], "issue": "bbox_only_change_ignored_by_sameMusicalContent"})
                    continue
                evidence = [ch for ch in d["changes"] if ch["measure"] == m["number"] and ch["evidence"].strip() != ""]
                bad = next((ch for ch in evidence if ch["crop_id"] is not None and ch["crop_id"] not in valid_crops), None)
                if not evidence or bad is not None:
                    rejected.append({
                        "measure": m["number"],
                        "reason": "UNEXPLAINED_CHANGE" if not evidence else "bad_crop_id",
                        "detail": "no change with nonblank evidence" if not evidence else f"crop_id {bad['crop_id']!r} not among valid crops {sorted(valid_crops)}",
                        "proposed": proposed_delta(m, after),
                    })
                    continue
                acceptance = proposed_delta(m, after)
                acceptance["measure"] = m["number"]
                accepted_transitions.append(acceptance)
                cur_map = {x["number"]: x for x in measures}
                cur_map[m["number"]] = after
                measures = [cur_map[k] for k in sorted(cur_map)]
                applied.append(m["number"])
            # Kotlin associates before by number; returnedBy duplicates are collapsed already.
            out_of_range = [{"measure": m["number"], "issue": "REVIEW_OUT_OF_RANGE"} for m in d["measures"] if m["number"] not in before_by]
            recorded_here: list[dict] = []
            final_indices: list[int] = []
            if applied:
                if calibrate:
                    chosen = [ch for ch in d["changes"] if ch["measure"] in nums]
                else:
                    chosen = [ch for ch in d["changes"] if sys_range[0] <= ch["measure"] <= sys_range[1]]
                for ch in chosen:
                    idx = len(changes_accum)
                    changes_accum.append(ch)
                    change_owner.append(c["call_index"])
                    final_indices.append(idx)
                    recorded_here.append({"final_change_index": idx, "change": {**{k: ch[k] for k in ("measure", "location", "before", "after", "evidence")}, "crop_id": ch["crop_id"]}})
            # phantom = change entry that can have no effect under merge semantics.
            phantom = []
            applied_set = set(applied)
            # recorded changes are in same order as chosen; map index by matching position in chosen.
            recorded_index_map = {}
            if applied:
                chosen_iter = [ch for ch in d["changes"] if (ch["measure"] in nums if calibrate else sys_range[0] <= ch["measure"] <= sys_range[1])]
                for j, ch in enumerate(chosen_iter):
                    recorded_index_map[id(ch)] = final_indices[j]
            for ch in d["changes"]:
                is_start_attr = ch["location"].strip().lower().startswith("start_attributes")
                effective = (ch["measure"] in applied_set) and not is_start_attr
                if not effective:
                    rec_idx = recorded_index_map.get(id(ch))
                    if is_start_attr:
                        reason = "start_attributes_not_read_by_mergeReviewMeasures"
                    else:
                        reason = "measure_not_applied_by_this_call"
                    phantom.append({
                        "measure": ch["measure"],
                        "location": ch["location"],
                        "recorded_in_final_changes": rec_idx is not None,
                        "final_change_index": rec_idx,
                        "reason": reason,
                    })
            # Uncertainty replacement (LlmRecognitionEngine.kt:301-304, 360-362).
            if calibrate:
                next_unc = [u for u in next_unc if not (u["measure"] is None or u["measure"] in nums)]
                next_unc.extend([u for u in d["uncertainties"] if u["measure"] is None or u["measure"] in nums])
            else:
                next_unc = [u for u in next_unc if not (u["measure"] is None or sys_range[0] <= u["measure"] <= sys_range[1])]
                next_unc.extend([u for u in d["uncertainties"] if u["measure"] is None or sys_range[0] <= u["measure"] <= sys_range[1]])
            state_after = state_digest(measures, next_unc)
            if applied:
                classification = "accepted" if not (rejected or missing or out_of_range) else "mixed"
            elif rejected:
                classification = "rejected"
            else:
                classification = "no-op"
            records[c["call_index"]] = {
                "call_index": c["call_index"],
                "stage": c["stage"],
                "round": c["round"],
                "system_index": sys_idx,
                "label": c["label"],
                "classification": classification,
                "system_range": list(sys_range),
                "scope": scope_label,
                "scope_measure_numbers": sorted(nums),
                "candidate_measure_numbers": [m["number"] for m in before],
                "returned_measure_numbers": [m["number"] for m in d["measures"]],
                "applied_measure_numbers": applied,
                "noop_measure_numbers": noop,
                "bbox_only_noop": bbox_only,
                "rejected_measures": rejected,
                "missing_measures": missing,
                "out_of_range_measures": out_of_range,
                "accepted_transitions": accepted_transitions,
                "declared_changes": len(d["changes"]),
                "recorded_changes": recorded_here,
                "recorded_final_change_indices": final_indices,
                "phantom_changes": phantom,
                "start_attributes_returned": attrs_to_json(d["start_attributes"]),
                "start_attributes_in_candidate": attrs_to_json(candidate_draft["start_attributes"]),
                "uncertainties_returned": len(d["uncertainties"]),
                "valid_crop_ids": sorted(valid_crops),
                "measures_state_sha256_before": state_before,
                "state_sha256_after": state_after,
            }
        uncertainties = distinct_uncertainties(next_unc)
        stage_row = add_stage_row(score_name, score_name, measures, uncertainties, [c["call_index"] for c in stage_calls])
        return stage_calls, parsed_calls

    cal_calls, cal_parsed = run_stage("calibrate", None, "calibrated", True)
    audit_calls, audit_parsed = run_stage("final_audit", None, "final_audit", False)
    verify1_calls, verify1_parsed = run_stage("verify", 1, "verify_1", False)
    verify2_calls, verify2_parsed = run_stage("verify", 2, "verify_2", False)

    # ── 4. Prompt statistics over the six calibrate calls (extracted text only).
    prompt_rows = []
    prompt_diff_total = 0
    prompt_chars_total = 0
    for c in sorted(cal_calls, key=lambda c: c["call_index"]):
        prompt = c["request_user"]
        sec = calibrate_sections(prompt)
        candidate_json = sec["candidate_json"]
        diff_text = sec["diff_text"]
        cand = parse_system(candidate_json)
        src_diffs = parse_diff_lines(diff_text)
        replayed_sub = [(m, kind) for m, kind in replayed_diffs if m in {x["number"] for x in cand["measures"]}]
        check(src_diffs == replayed_sub, f"call {c['call_index']}: prompt diff lines differ from DraftDiffer replay")
        kinds = Counter(kind for _, kind in src_diffs)
        n_prompt = len(prompt)
        d_chars = len(diff_text)
        row = {
            "call_index": c["call_index"],
            "system_index": c["system_index"],
            "label": c["label"],
            "prompt_chars": n_prompt,
            "candidate_json_chars": len(candidate_json),
            "diff_text_chars": d_chars,
            "diff_lines": len(src_diffs),
            "diff_share_of_prompt": d_chars / n_prompt,
            "diff_line_kinds": {k: kinds[k] for k in sorted(kinds)},
            "validation_text_chars": len(sec["issue_text"]),
            "uncertainty_text_chars": len(sec["unc_text"]),
            "crops_text_chars": len(sec["crops_text"]),
            "fixed_other_chars": n_prompt - len(candidate_json) - d_chars - len(sec["issue_text"]) - len(sec["unc_text"]) - len(sec["crops_text"]),
            "replayed_diff_lines": len(replayed_sub),
            "prompt_diff_matches_replay": src_diffs == replayed_sub,
        }
        prompt_rows.append(row)
        prompt_diff_total += d_chars
        prompt_chars_total += n_prompt
    prompt_summary = {
        "calibrate_calls": len(prompt_rows),
        "prompt_chars_total": prompt_chars_total,
        "diff_text_chars_total": prompt_diff_total,
        "diff_lines_total": sum(r["diff_lines"] for r in prompt_rows),
        "diff_share_of_prompt_total": prompt_diff_total / prompt_chars_total if prompt_chars_total else 0,
        "replayed_diff_lines_total": len(replayed_diffs),
        "replayed_diff_kind_counts": dict(sorted(Counter(k for _, k in replayed_diffs).items())),
        "all_prompt_diff_lines_match_replay": all(r["prompt_diff_matches_replay"] for r in prompt_rows),
        "call_with_most_diff_lines": max(prompt_rows, key=lambda r: r["diff_lines"])["call_index"] if prompt_rows else None,
        "max_diff_lines": max(r["diff_lines"] for r in prompt_rows) if prompt_rows else 0,
    }
    prompt_stats = {
        "schema": SCHEMA_PROMPTS,
        "generator": relpath(SCRIPT),
        "inputs": {
            "calls.json": {"path": relpath(calls_path), "sha256": sha256_file(calls_path), "bytes": calls_path.stat().st_size},
        },
        "definitions": {
            "diff_text_chars": "Kotlin interpolated `diffText` variable in Prompts.calibrate: the text between `程序差异：\\n` and `\\n\\n程序硬校验红点：\\n`; excludes both markers.",
            "diff_share_of_prompt": "diff_text_chars / prompt_chars where prompt_chars = len(request_user) in Python code points (the captured text is BMP, so this equals Kotlin UTF-16 length).",
            "diff_lines": "lines in diffText beginning with `- m`; one line per DraftDiff entry.",
            "fixed_other_chars": "prompt_chars minus candidate JSON, diffText, issueText, uncertaintyText and cropsText lengths; contains SCHEMA, RULES, fixed labels/markers/newlines.",
            "replayed_diff_lines": "independently reconstructed with DraftDiffer.diff + system_attributes extraDiffs and filtered to the prompt candidate measures; compared in order to prompt lines.",
        },
        "summary": prompt_summary,
        "calls": prompt_rows,
    }

    # ── 5. Cross-check final state, uncertainty list and full change ledger.
    final_measures = [parse_measure(m) for m in final_draft["measures"]]
    final_unc = [parse_uncertainty(u) for u in final_draft["uncertainties"]]
    final_changes = [parse_change(ch) for ch in final_draft["changes"]]
    final_checks = {
        "final_measures_equal": measures == final_measures,
        "final_initial_attributes_equal": page_initial == parse_attributes(final_draft["initial_attributes"]),
        "final_uncertainties_equal": [unc_public(u) for u in uncertainties] == [unc_public(u) for u in final_unc],
        "final_changes_equal": changes_accum == final_changes,
        "final_nonrest_event_count": sum(1 for m in measures for e in m["events"] if not e["rest"]),
        "final_measure_count": len(measures),
        "final_uncertainty_count": len(uncertainties),
        "final_change_count": len(changes_accum),
    }
    check(final_checks["final_measures_equal"], "replayed measures != final-draft measures")
    check(final_checks["final_initial_attributes_equal"], "replayed page initial != final-draft.initial_attributes")
    check(final_checks["final_uncertainties_equal"], "replayed uncertainties != final-draft.uncertainties")
    check(final_checks["final_changes_equal"], "replayed changes != final-draft.changes")

    # ── 6. Assemble replay report.
    merge_records = [r for r in records.values() if r["stage"] in ("calibrate", "final_audit", "verify") and r.get("classification") != "parse_failed"]
    classification_counts = Counter(r["classification"] for r in records.values())
    applied_calls = [r["call_index"] for r in sorted(records.values(), key=lambda r: r["call_index"]) if r.get("applied_measure_numbers")]
    phantom_all = []
    for r in merge_records:
        for ph in r.get("phantom_changes", []):
            phantom_all.append({"call_index": r["call_index"], **ph})
    summary = {
        "calls_total": len(calls),
        "call_classifications": {k: classification_counts[k] for k in sorted(classification_counts)},
        "initial_calls": len(initial_calls),
        "blind_calls": len(blind_calls),
        "merge_calls_parsed": len(merge_records),
        "merge_calls_with_applied_changes": len(applied_calls),
        "applied_call_indices": applied_calls,
        "accepted_measure_transitions": sum(len(r.get("applied_measure_numbers", [])) for r in merge_records),
        "noop_measure_observations": sum(len(r.get("noop_measure_numbers", [])) for r in merge_records),
        "rejected_measure_observations": sum(len(r.get("rejected_measures", [])) for r in merge_records),
        "missing_measure_observations": sum(len(r.get("missing_measures", [])) for r in merge_records),
        "out_of_range_measure_observations": sum(len(r.get("out_of_range_measures", [])) for r in merge_records),
        "declared_changes_total": sum(r.get("declared_changes", 0) for r in merge_records),
        "recorded_changes_total": len(changes_accum),
        "phantom_changes_declared_total": len(phantom_all),
        "phantom_changes_recorded_total": sum(1 for p in phantom_all if p["recorded_in_final_changes"]),
        "phantom_changes_suppressed_total": sum(1 for p in phantom_all if not p["recorded_in_final_changes"]),
        "registered_changes_that_are_phantom_total": sum(1 for r in merge_records for p in r.get("phantom_changes", []) if p["recorded_in_final_changes"]),
        "calls_with_start_attributes_returned": sum(1 for r in merge_records if r.get("start_attributes_returned") is not None),
    }
    replay = {
        "schema": SCHEMA_REPLAY,
        "generator": relpath(SCRIPT),
        "run_dir": relpath(run_dir),
        "inputs": {
            "calls.json": {"path": relpath(calls_path), "sha256": sha256_file(calls_path), "bytes": calls_path.stat().st_size},
            "final-draft.json": {"path": relpath(final_path), "sha256": sha256_file(final_path), "bytes": final_path.stat().st_size},
            "stage-scores.json": {"path": relpath(stage_scores_path), "sha256": sha256_file(stage_scores_path), "bytes": stage_scores_path.stat().st_size},
        },
        "source_semantics_hashes": make_source_hashes(),
        "semantics": {
            "initial": "initial calls processed in ascending system_index; measures concatenated by mergeInitial; only the first system's start_attributes is pageInitial; later system starts are used only for inheritance/diagnostics.",
            "blind": "blind calls run in parallel; results are appended in ascending system_index. Blind measures are never merged; they feed DraftDiffer.diff and are unioned into uncertainties only.",
            "review_call_order": "review calls processed in source task order (ascending system_index), not calls.json completion order; failed parse calls are skipped because callParsed retries separately.",
            "sameMusicalContent": "a.number == b.number && a.events == b.events && a.attributes == b.attributes; bbox and start_attributes are ignored. Event list equality is order-sensitive after Kotlin defaults normalization.",
            "evidence_gate": "A changed measure is accepted iff at least one declared change has that measure and nonblank evidence, and every such nonblank-evidence change with a non-null crop_id names a crop actually offered this call. Evidence text is never checked against the image or the proposed delta.",
            "start_attributes": "Draft.startAttributes is never read by mergeReviewMeasures and never copied into a measure; a start_attributes-only proposal cannot change state. If another measure of the same call is accepted, its start_attributes change record can still enter final-draft.changes because changes are appended wholesale for the call scope.",
            "changes_ledger": "draft.changes is appended only when accepted.applied > 0: calibrate filters change.measure in affected nums; review filters change.measure in system range. There is no per-change check that the named measure actually changed or that the described delta matches the returned events.",
            "uncertainties": "For each task, old uncertainties with measure==null or in task scope are unconditionally removed, then that draft's uncertainties in scope are appended. After all calls of a stage, distinctUncertainties dedupes by raw key, trims detail, drops blanks.",
            "classifications": {
                "accepted": "at least one changed measure accepted; no rejected/missing/out-of-range issue in the call",
                "mixed": "at least one changed measure accepted and at least one rejected/missing/out-of-range issue",
                "rejected": "no measure accepted and at least one changed measure rejected",
                "no-op": "no measure accepted and no rejected changed measure (returned measures equal candidates or were missing)",
                "parse_failed": "calls.json parsed=false; no draft, merge or uncertainty update exists for this call",
                "initial_merged": "initial transcription concatenated; not evidence-gated",
                "blind_not_merged": "diagnostic blind transcription; never enters answer state",
            },
            "phantom_definition": "A declared change is phantom here iff location starts with start_attributes (merge never reads it) or its measure is not in this call's accepted measures. This is a target-level check, not a text-to-event semantic matcher within an accepted measure. recorded_in_final_changes says whether it nevertheless appears in final-draft.changes.",
        },
        "checks": {
            "assertions_failed": assertion_failures,
            "final": final_checks,
            "stages": [
                {"stage": row["stage"], "nonrest_event_count": row["pitched_nonrest_event_count"], "uncertainty_count": row["uncertainty_count"],
                 "matches_stage_scores": row["pitched_nonrest_event_count"] == row["stage_scores_reference"]["note_count"] and row["uncertainty_count"] == row["stage_scores_reference"]["uncertainty_count"]}
                for row in stage_rows
            ],
            "prompt": prompt_summary,
        },
        "summary": summary,
        "stages": stage_rows,
        "calls": [records[c["call_index"]] for c in sorted(calls, key=lambda c: c["call_index"])],
        "phantom_changes": phantom_all,
    }
    if assertion_failures:
        for msg in assertion_failures:
            print("ASSERTION FAILED:", msg, file=sys.stderr)
        return 2

    replay_text = json.dumps(replay, ensure_ascii=False, indent=2) + "\n"
    prompt_text = json.dumps(prompt_stats, ensure_ascii=False, indent=2) + "\n"
    replay_out = out_dir / "merge_replay.json"
    prompt_out = out_dir / "prompt_diff_stats.json"
    if args.check_only:
        ok = True
        for path, expected in ((replay_out, replay_text), (prompt_out, prompt_text)):
            if not path.exists():
                print(f"MISSING: {path}", file=sys.stderr)
                ok = False
            elif path.read_text(encoding="utf-8") != expected:
                print(f"DIFFERS: {path}", file=sys.stderr)
                ok = False
        if not ok:
            return 3
        print("OK: replay checks passed and outputs are byte-identical")
        return 0
    replay_out.write_text(replay_text, encoding="utf-8")
    prompt_out.write_text(prompt_text, encoding="utf-8")
    print(json.dumps({
        "wrote": [relpath(replay_out), relpath(prompt_out)],
        "summary": summary,
        "final_checks": final_checks,
        "prompt_summary": prompt_summary,
    }, ensure_ascii=False, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
