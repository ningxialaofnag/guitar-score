"""Verify the R213 observation-first ten-page closure manifest against frozen evidence.

Read-only: this module inventories existing files and never calls a model or edits
predictions, truth layers, thresholds, or production code.
"""

from __future__ import annotations

import hashlib
import json
import re
from pathlib import Path
from typing import Any


MANIFEST = (
    "docs/quality/evidence/R213/observation-first-stage-closure/manifest.json"
)
DEFECTS = "docs/DEFECTS.md"


def _load(root: Path, relative: str) -> Any:
    return json.loads((root / relative).read_text(encoding="utf-8"))


def _dig(value: Any, pointer: str) -> Any:
    for part in pointer.split("."):
        value = value[part]
    return value


def _sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as handle:
        for block in iter(lambda: handle.read(1 << 20), b""):
            digest.update(block)
    return digest.hexdigest()


def _aggregate_records(records: list[dict], kind: str) -> dict[str, dict]:
    """Aggregate physical-only scores and predicted/truth counts by page."""
    assert kind in {"prediction_records", "scorecard_per_measure"}, kind
    pages: dict[str, dict] = {}
    for record in records:
        page = str(record.get("page", "p01"))
        entry = pages.setdefault(
            page, {"measures": [], "truth": 0, "predicted": 0, "correct": 0}
        )
        entry["measures"].append(int(record["measure"]))
        score = record["score_physical"]
        entry["truth"] += int(score["truth"])
        entry["predicted"] += len(record["predicted"])
        entry["correct"] += int(score["exact_matches"])
        # The score must agree with the row it was computed from.
        assert int(score["predicted"]) == len(record["predicted"]), (
            page,
            record["measure"],
        )
    return pages


def _first_pages(root: Path, evidence: dict) -> dict[str, dict] | int:
    if evidence["kind"] == "summary_single_page":
        summary = _load(root, evidence["source"])["physical_unique_truth_summary"]
        return int(summary["exact_matches"])
    assert evidence["kind"] in {"prediction_records", "scorecard_per_measure"}
    records = _load(root, evidence["source"])["records" if evidence["kind"] == "prediction_records" else "per_measure"]
    return _aggregate_records(records, evidence["kind"])


def verify(root: Path) -> dict:
    root = Path(root)
    manifest = _load(root, MANIFEST)
    assert manifest["schema"] == "r213-observation-first-stage-closure-v1"
    assert manifest["status"] == "limited_stage_closure_signed"
    assert manifest["gate_signed"] is True
    decision = manifest["owner_decision"]
    assert decision["date"] == "2026-12-22"
    assert decision["user_reply"] == "好，全部按建议。"
    assert decision["effective"] is True
    assert decision["selected"] == {
        "P-01": "A",
        "P-02a": "A",
        "P-02b": "A",
        "P-03": "A",
        "P-04": "A",
        "P-05": "A",
    }
    assert manifest["p01_primary_denominator"] == {
        "decision": "P-01 A",
        "name": "printed_unique_pitched_noteheads",
        "count": 219,
        "parallel_xml_event_count": 243,
    }
    truth_usage = manifest["canonical_truth_usage"]
    assert truth_usage["decision"] == "P-03 A"
    assert truth_usage["old_canonical_truth_not_valid_for_scoring_or_training"] == [
        "p04", "p05", "p10"
    ]
    assert truth_usage["files_unchanged"] is True
    assert truth_usage["full_rebuild"] == "separate future round; not started by P-05 A"
    assert manifest["open_disputes"] == ["D-037"]
    assert manifest["authorized_repair_order"] == ["D-038", "D-039", "D-041"]

    # All inventoried files still have the exact frozen bytes.
    for relative, expected in manifest["locked_files"].items():
        path = root / relative
        assert path.is_file(), f"missing locked file: {relative}"
        assert path.stat().st_size == expected["bytes"], f"size changed: {relative}"
        assert _sha256(path) == expected["sha256"], f"hash changed: {relative}"

    assert [group["id"] for group in manifest["groups"]] == [
        "p01", "p02p03", "p04p05", "p06p07", "p08p09", "p10"
    ]
    expected_pages = {page["page"] for page in manifest["pages"]}
    assert expected_pages == {f"p{i:02d}" for i in range(1, 11)}

    # Every accepted physical score in the manifest is re-read from its artifact.
    stage_count = 0
    for group in manifest["groups"]:
        ids = [stage["stage"] for stage in group["stages"]]
        assert len(ids) == len(set(ids)), group["id"]
        assert group["first_physical_stage"] in ids
        assert group["final_stage"] == ids[-1]
        for stage in group["stages"]:
            summary = _dig(_load(root, stage["source"]), stage["pointer"])
            assert stage["truth"] == summary["truth"], (group["id"], stage["stage"], "truth")
            assert stage["predicted"] == summary["predicted"], (
                group["id"], stage["stage"], "predicted"
            )
            assert stage["correct"] == summary["exact_matches"], (
                group["id"], stage["stage"], "correct"
            )
            assert 0 <= stage["correct"] <= stage["truth"]
            assert 0 <= stage["correct"] <= stage["predicted"]
            stage_count += 1
        if "first_xml_only_observation" in group:
            first_xml = group["first_xml_only_observation"]
            stats = _load(root, first_xml["source"])["stats"]
            for key, expected in first_xml["stats"].items():
                assert stats[key] == expected, (group["id"], "first_xml", key)
        if "final_xml_dual" in group:
            dual = group["final_xml_dual"]
            summary = _load(root, dual["source"])["xml_truth_summary"]
            assert summary["truth"] == dual["truth"]
            assert summary["predicted"] == dual["predicted"]
            assert summary["exact_matches"] == dual["correct"]
            assert summary["unmatched_truth"] == dual["unmatched_truth"]

    # First: each page's first physical unique-head score. Final: final records /
    # scorecards. Both are aggregated from rows, not copied from prose.
    first_by_group: dict[str, Any] = {}
    final_by_group: dict[str, dict] = {}
    page_by_group = {page: group for group in manifest["groups"] for page in group["pages"]}
    for group in manifest["groups"]:
        first = _first_pages(root, group["first_evidence"])
        first_by_group[group["id"]] = first
        final_evidence = group["final_evidence"]
        if final_evidence["kind"] == "scorecard_per_measure":
            final_records = _load(root, final_evidence["source"])["per_measure"]
        else:
            final_records = _load(root, final_evidence["source"])["records"]
        final = _aggregate_records(final_records, final_evidence["kind"])
        final_by_group[group["id"]] = final
        assert set(final) == set(group["pages"]), (group["id"], sorted(final))

    computed = {"pages": 0, "measures": 0, "printed_unique_heads": 0}
    for page in manifest["pages"]:
        name = page["page"]
        group = page_by_group[name]
        first = first_by_group[group["id"]]
        if isinstance(first, int):
            assert group["pages"] == [name]
            first_correct = first
        else:
            first_correct = first[name]["correct"]
        final = final_by_group[group["id"]][name]
        expected_measures = list(
            range(int(page["first_measure"]), int(page["last_measure"]) + 1)
        )
        assert sorted(final["measures"]) == expected_measures, name
        assert len(final["measures"]) == len(expected_measures) == page["measures"], name
        assert final["truth"] == page["printed_unique_heads"], name
        assert final["correct"] == page["final_correct"], name
        assert final["predicted"] == page["final_predicted"], name
        assert first_correct == page["first_correct"], name
        assert 0 <= final["correct"] <= final["truth"]
        computed["pages"] += 1
        computed["measures"] += len(expected_measures)
        computed["printed_unique_heads"] += final["truth"]

    assert computed == manifest["totals"], (computed, manifest["totals"])
    assert sum(page["measures"] for page in manifest["pages"]) == 146
    assert sum(page["printed_unique_heads"] for page in manifest["pages"]) == 2685
    assert sum(page["final_predicted"] for page in manifest["pages"]) == 2685

    # P-02a is an owner-approved, versioned point correction.  The current
    # p04/p05 final scorecard must hash and score the v2 overlay; the v1
    # overlay and its 493/495 scorecard stay locked as historical evidence.
    p04_group = next(group for group in manifest["groups"] if group["id"] == "p04p05")
    p04_final = _load(root, p04_group["final_evidence"]["source"])
    v2_overlay = (
        "docs/quality/evidence/R213/truth-dispute-p04p05/"
        "print-literal-p04p05-v2.json"
    )
    assert p04_final["truth_overlay"].endswith("print-literal-p04p05-v2.json")
    assert p04_final["truth_sha256"] == _sha256(root / v2_overlay)
    assert p04_final["physical_unique_truth_summary"]["exact_matches"] == 494
    assert p04_final["by_page"]["p04"]["physical_unique"]["exact_matches"] == 304
    assert p04_final["by_page"]["p05"]["physical_unique"]["exact_matches"] == 190

    # The defect IDs cited by closure exist in the living register. The register
    # itself is not hash-locked because later rounds may append new findings.
    defects_text = (root / DEFECTS).read_text(encoding="utf-8")
    for defect_id in manifest["defect_ids"]:
        assert re.search(
            rf"^\| {re.escape(defect_id)} \|", defects_text, flags=re.MULTILINE
        ), f"missing defect: {defect_id}"
    for page in manifest["pages"]:
        for defect_id in page["related_defects"]:
            assert defect_id in manifest["defect_ids"]
    for group in manifest["groups"]:
        for defect_id in group["related_defects"]:
            assert defect_id in manifest["defect_ids"]

    return {
        "pages": computed["pages"],
        "measures": computed["measures"],
        "printed_unique_heads": computed["printed_unique_heads"],
        "groups": len(manifest["groups"]),
        "stages": stage_count,
        "locked_files": len(manifest["locked_files"]),
        "gate_signed": manifest["gate_signed"],
    }


if __name__ == "__main__":
    root = Path(__file__).resolve().parents[3]
    result = verify(root)
    print(json.dumps(result, ensure_ascii=False, sort_keys=True))
