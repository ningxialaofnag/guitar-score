#!/usr/bin/env python3
"""Validate all 29 slice-53 real LineResult files against the frozen 1.1 schema."""
from __future__ import annotations

import hashlib
import json
from pathlib import Path

from jsonschema import Draft202012Validator


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
AFTER = HERE / "artifacts/after-slice53"
SCHEMA = ROOT / "contracts/recognition/schema/line-result-1.1.schema.json"


def main() -> None:
    schema = json.loads(SCHEMA.read_text(encoding="utf-8"))
    validator = Draft202012Validator(schema)
    rows = []
    for relative_dir in ("r5", "d050"):
        for path in sorted((AFTER / "results" / relative_dir).glob("*.json")):
            value = json.loads(path.read_text(encoding="utf-8"))
            errors = sorted(
                validator.iter_errors(value),
                key=lambda error: (list(error.absolute_path), error.message),
            )
            rows.append({
                "path": str(path.relative_to(AFTER)),
                "sha256": hashlib.sha256(path.read_bytes()).hexdigest(),
                "valid": not errors,
                "errors": [error.message for error in errors[:10]],
            })
    report = {
        "schema": "d053.schema-validation.slice53/1.0",
        "schema_path": str(SCHEMA.relative_to(ROOT)),
        "schema_sha256": hashlib.sha256(SCHEMA.read_bytes()).hexdigest(),
        "total": len(rows),
        "valid": sum(1 for row in rows if row["valid"]),
        "all_valid": len(rows) == 29 and all(row["valid"] for row in rows),
        "files": rows,
    }
    (AFTER / "schema-validation.json").write_text(
        json.dumps(report, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({"total": report["total"], "valid": report["valid"],
                      "all_valid": report["all_valid"]}, ensure_ascii=False))
    if not report["all_valid"]:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
