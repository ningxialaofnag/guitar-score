#!/usr/bin/env python3
"""Re-evaluate the staff-line gate on D-050 and every recorded real crop."""
from __future__ import annotations

import hashlib
import importlib.util
import json
from pathlib import Path

import cv2

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
PRIOR = ROOT / "docs/recognition-v2.1/evidence/refinement-2-d100-2026-12-23"
ADAPTER = (
    ROOT
    / "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v13-s1-adapter/"
    "run_s1_local_adapter.py"
)


def digest(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load(path: Path) -> dict:
    return json.loads(path.read_text(encoding="utf-8"))


def main() -> None:
    spec = importlib.util.spec_from_file_location("s1_local_adapter", ADAPTER)
    assert spec and spec.loader
    adapter = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(adapter)
    baseline = load(PRIOR / "artifacts/grid-regression.json")

    def manifest_systems(root: Path) -> dict[str, tuple[Path, dict]]:
        out = {}
        for mf in sorted((root / "manifests/v21-s1-0.2").glob("*.json")):
            m = load(mf)
            for system in m["systems"]:
                out[system["system_id"]] = (root / system["crop_ref"], system)
        return out

    prior_systems: list[tuple[Path, dict]] = []
    for root in (Path("/private/tmp/r5-s1-all"), Path("/private/tmp/r5-s1-sor500")):
        prior_systems.extend(manifest_systems(root).values())
    d098_systems = manifest_systems(Path("/private/tmp/d098-real-s1"))
    d100_systems = manifest_systems(Path("/private/tmp/d100-real-s1-a"))

    def result_for(path: Path, hint: float) -> dict:
        gray = cv2.imread(str(path), cv2.IMREAD_GRAYSCALE)
        assert gray is not None
        try:
            top, bottom = adapter.find_five_staff_lines(gray, hint)
            return {"ok": True, "grid": [top, bottom]}
        except ValueError as exc:
            return {"ok": False, "error": str(exc)}

    prior_rows = []
    for path, system in sorted(prior_systems, key=lambda item: str(item[0])):
        system_id = system["system_id"]
        actual = result_for(path, float(system["line_spacing_px"]))
        expected = baseline["new"].get(str(path))
        prior_rows.append({
            "system_id": system_id,
            "crop_sha256": digest(path),
            "hint": float(system["line_spacing_px"]),
            "actual": actual,
            "recorded_after_d100": expected,
            "unchanged": expected is not None and actual == expected,
        })

    def compare_recorded(entries: list[dict], systems: dict[str, tuple[Path, dict]]) -> list[dict]:
        rows = []
        for entry in entries:
            sid = entry["system_id"]
            path, _system = systems[sid]
            actual = result_for(path, float(entry["hint"]))
            rows.append({
                "system_id": sid,
                "crop_sha256": digest(path),
                "hint": float(entry["hint"]),
                "actual": actual,
                "recorded_after_d100": entry["new"],
                "unchanged": actual == entry["new"],
            })
        return rows

    d098_rows = compare_recorded(baseline["d098"], d098_systems)
    d100_rows = compare_recorded(baseline["d100"], d100_systems)
    d050_manifest = load(HERE / "input/manifests/v21-s1-0.2/p002.manifest.json")
    d050_system = d050_manifest["systems"][0]
    d050_path = HERE / "input/derived/v21-s1-0.2/p002/p002-s01.png"
    d050_actual = result_for(d050_path, float(d050_system["line_spacing_px"]))
    d050_recorded_before = baseline["d050"]["old"]

    checks = {
        "prior_98_all_recorded": len(prior_rows) == 98,
        "prior_98_all_unchanged": all(row["unchanged"] for row in prior_rows),
        "d098_8_all_recorded": len(d098_rows) == 8,
        "d098_8_all_unchanged": all(row["unchanged"] for row in d098_rows),
        "d100_6_all_recorded": len(d100_rows) == 6,
        "d100_6_all_unchanged": all(row["unchanged"] for row in d100_rows),
        "d050_was_rejected_before_fix": d050_recorded_before.get("ok") is False,
        "d050_now_finds_five_lines": d050_actual == {"ok": True, "grid": [186.0, 338.0]},
        "d050_crop_sha256_matches_manifest": (
            digest(d050_path) == d050_system["crop_sha256"]
        ),
        "only_d050_changed_from_fixed_baseline": (
            sum(not row["unchanged"] for row in prior_rows + d098_rows + d100_rows) == 0
        ),
    }
    out = {
        "scope": "D-050 staff-line gate and unchanged-grid regression audit",
        "adapter_sha256": digest(ADAPTER),
        "prior_baseline_json_sha256": digest(PRIOR / "artifacts/grid-regression.json"),
        "checks": checks,
        "all_checks_pass": all(checks.values()),
        "prior_98": prior_rows,
        "d098_8": d098_rows,
        "d100_6": d100_rows,
        "d050": {
            "system_id": d050_system["system_id"],
            "crop_sha256": digest(d050_path),
            "hint": d050_system["line_spacing_px"],
            "recorded_before": d050_recorded_before,
            "actual_after": d050_actual,
        },
    }
    print(json.dumps(out, ensure_ascii=False, indent=2))
    raise SystemExit(0 if out["all_checks_pass"] else 1)


if __name__ == "__main__":
    main()
