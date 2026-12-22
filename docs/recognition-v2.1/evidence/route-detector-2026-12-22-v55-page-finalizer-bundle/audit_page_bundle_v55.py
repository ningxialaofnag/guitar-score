#!/usr/bin/env python3
"""Independent, read-only recomputation for the v55 synthetic page bundle fixture.

Reads only the four stored bundle files and the repository schemas. It does not
import or run Kotlin code, does not call a model, and never touches product data.
Requires jsonschema in PYTHONPATH for the optional JSON Schema part; a missing
module is reported honestly as schema_validated=false (the recomputation still
runs). Exits 1 only on a failed independent check.
"""
from __future__ import annotations

import hashlib
import json
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parent
BUNDLE = ROOT / "bundle"
SCHEMA_DIR = ROOT.parents[3] / "contracts" / "recognition" / "schema"
ORDER = ["manifest.json", "result.json", "evidence.json", "checksums.json"]
EXPECTED_ROOT = "a9a2b97f86ee4d3baa56a407cbfd50a19bfb03ff7f947c91c492b6c2eef1e804"
VERSION = "recognition.page_evidence_bundle/1"


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def checksum_text(payloads: list[tuple[str, bytes]], hashes: list[str]) -> str:
    entries = []
    for (name, data), digest in zip(payloads, hashes):
        entries.append(json.dumps({"name": name, "bytes": len(data), "sha256": digest}, ensure_ascii=False, separators=(",", ":")))
    return '{"schema_version":"' + VERSION + '","files":[' + ",".join(entries) + "]}"


def schema_check(bundle: dict[str, bytes]) -> tuple[bool, list[dict]]:
    try:
        from referencing import Registry, Resource
        from referencing.jsonschema import DRAFT202012
        from jsonschema import Draft202012Validator
    except Exception as exc:  # noqa: BLE001
        return False, [{"schema": "jsonschema unavailable", "detail": type(exc).__name__ + ": " + str(exc)}]
    docs = {p.name: json.loads(p.read_text(encoding="utf-8")) for p in sorted(SCHEMA_DIR.glob("*.json"))}
    pairs = []
    for d in docs.values():
        r = Resource.from_contents(d, default_specification=DRAFT202012)
        pairs.append((d["$id"], r))
        # frozen recognition-evidence.schema.json uses a relative violation.schema.json ref;
        # register aliases only so the existing frozen file can be checked unchanged.
        pairs.append((next((n for n, x in docs.items() if x is d), d["$id"]), r))
    registry = Registry().with_resources(pairs)
    mapping = {
        "manifest.json": "page-manifest.schema.json",
        "result.json": "page-result.schema.json",
        "evidence.json": "recognition-evidence.schema.json",
        "checksums.json": "page-evidence-bundle.schema.json",
    }
    errors: list[dict] = []
    for name, schema_name in mapping.items():
        data = json.loads(bundle[name].decode("utf-8"))
        v = Draft202012Validator(docs[schema_name], registry=registry)
        for e in sorted(v.iter_errors(data), key=lambda e: list(e.path)):
            errors.append({"file": name, "schema": schema_name, "path": list(e.path), "message": e.message})
    return not errors, errors


def main() -> int:
    actual_names = sorted(p.name for p in BUNDLE.iterdir() if p.is_file())
    if actual_names != sorted(ORDER):
        print("FAIL file set", actual_names, file=sys.stderr)
        return 1
    bundle = {name: (BUNDLE / name).read_bytes() for name in ORDER}
    hashes = [sha(bundle[name]) for name in ORDER]
    checks = {}
    checks["four_payload_hashes"] = hashes
    checks["checksums_canonical"] = bundle["checksums.json"].decode("utf-8") == checksum_text(
        [(ORDER[i], bundle[ORDER[i]]) for i in range(3)], hashes[:3]
    )
    checks["external_root"] = sha((VERSION + "\n" + "".join(f"{ORDER[i]}:{hashes[i]}\n" for i in range(4))).encode()) == EXPECTED_ROOT
    checks["file_bytes"] = [len(bundle[name]) for name in ORDER]
    manifest = json.loads(bundle["manifest.json"].decode("utf-8"))
    result = json.loads(bundle["result.json"].decode("utf-8"))
    evidence = json.loads(bundle["evidence.json"].decode("utf-8"))
    checks["manifest_sha_matches_result"] = result["manifest_sha256"] == hashes[0]
    checks["result_json_sha_matches_evidence"] = evidence["result_json_sha256"] == hashes[1]
    checks["line_count_matches_manifest"] = len(result["lines"]) == len(manifest["systems"]) == 2
    checks["line_order_crop_ids"] = all(
        line["system_id"] == system["system_id"] and line["crop_sha256"] == system["crop_sha256"]
        for line, system in zip(result["lines"], manifest["systems"])
    )
    checks["mixed_versions_preserved"] = [line["schema_version"] for line in result["lines"]] == [
        "recognition.line_result/1.0", "recognition.line_result/1.1"
    ]
    checks["observations_preserved"] = result["lines"][0].get("observations", []) == [] and len(result["lines"][1]["observations"]) == 1
    checks["uncertainties_preserved"] = len(result["lines"][0]["uncertainties"]) == 0 and len(result["lines"][1]["uncertainties"]) == 1
    checks["totals_calls_tokens_wall_consistent"] = (
        evidence["totals"]["calls"] == len(evidence["calls"]) == 2
        and evidence["totals"]["token_in"] == sum(c["token_in"] for c in evidence["calls"]) == 32
        and evidence["totals"]["token_out"] == sum(c["token_out"] for c in evidence["calls"]) == 7
        and evidence["totals"]["wall_ms"] == 1250
        and abs(evidence["totals"]["cost_usd"] - 0.03) < 1e-12
    )
    schema_ok, schema_errors = schema_check(bundle)
    checks["schema_validated"] = schema_ok
    checks["schema_errors"] = schema_errors
    ok = all(v is True for k, v in checks.items() if k not in ("schema_errors", "four_payload_hashes", "file_bytes")) and bool(checks["schema_validated"])
    report = {
        "schema": "guitar-score.recognition.page-bundle-audit/1",
        "scope": "synthetic stored fixture only; independent Python recomputation; not recognition/K1-K6/Score acceptance",
        "bundle_files": [{"name": name, "bytes": len(bundle[name]), "sha256": hashes[i]} for i, name in enumerate(ORDER)],
        "external_root_sha256": EXPECTED_ROOT,
        "checks": checks,
        "ok": ok,
    }
    out = ROOT / "page-finalizer-audit-v55.json"
    out.write_text(json.dumps(report, ensure_ascii=False, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    print(json.dumps({"ok": ok, "report": out.name, "report_sha256": sha(out.read_bytes()), "schema_validated": schema_ok}, ensure_ascii=False))
    return 0 if ok else 1


if __name__ == "__main__":
    raise SystemExit(main())
