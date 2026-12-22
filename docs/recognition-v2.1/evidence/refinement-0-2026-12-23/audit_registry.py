#!/usr/bin/env python3
"""Independent read-only checks for the精修 0 registry and queue."""
from __future__ import annotations

import json
import re
import subprocess
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
LEDGER = ROOT / "docs/DEFECTS.md"
REG_MD = ROOT / "docs/recognition-v2.1/REFINEMENT-REGISTRY.md"
REG_JSON = ROOT / "docs/recognition-v2.1/refinement-registry.json"
OUT = Path(__file__).with_name("registry-audit.json")
BASE = "a8c42d864cc60245f646d8a7535b6906df85548b"


def git(*args: str) -> str:
    return subprocess.check_output(["git", *args], cwd=ROOT, text=True)


def cells(line: str) -> list[str]:
    return [x.strip() for x in re.split(r"(?<!\\)\|", line.strip())[1:-1]]


def main() -> None:
    checks: list[dict[str, object]] = []

    def check(name: str, ok: bool, detail: object) -> None:
        checks.append({"check": name, "ok": bool(ok), "detail": detail})
        if not ok:
            raise AssertionError(f"{name}: {detail}")

    ledger_lines = LEDGER.read_text(encoding="utf-8").splitlines()
    rows = {int(l.split("|")[1].strip()[2:]): l for l in ledger_lines if re.match(r"^\| D-\d{3} \|", l)}
    check("ledger_ids_D001_D106_once", sorted(rows) == list(range(1, 107)), {"count": len(rows), "min": min(rows), "max": max(rows)})
    bad = []
    for did, line in rows.items():
        if len(cells(line)) != 7:
            bad.append([did, len(cells(line))])
    check("ledger_each_row_7_cells", not bad, bad)

    original_094 = next(l for l in git("show", "375d6256:docs/DEFECTS.md").splitlines() if l.startswith("| D-094 |"))
    check("D094_exact_original_row_restored", rows[94] == original_094, {"chars": len(rows[94]), "source_commit": "375d6256"})
    check("D106_present_and_resolved", "| D-106 |" in rows[106] and "已在精修 0 原样恢复" in rows[106], "ledger-accounting incident restored, not a product code fix")

    data = json.loads(REG_JSON.read_text(encoding="utf-8"))
    entries = data["entries"]
    check("registry_106_entries", len(entries) == 106 and [e["id"] for e in entries] == [f"D-{i:03d}" for i in range(1, 107)], {"count": len(entries)})
    cls = Counter(e["class"] for e in entries)
    check("classes_mutually_partition", sum(cls.values()) == 106 and set(cls) == {"closed", "archive", "queue"}, dict(cls))
    check("json_counts_match", data["counts"] == {"total": 106, **cls}, data["counts"])
    q = sorted((e for e in entries if e["class"] == "queue"), key=lambda e: e["queue_position"])
    positions = sorted(e["queue_position"] for e in q)
    check("queue_positions_1_to_54_unique", positions == list(range(1, 55)), {"count": len(q), "first_id": q[0]["id"], "last_id": q[-1]["id"]})
    check("first_queue_item_D098", q[0]["id"] == "D-098" and data["first_queue_item"] == "D-098", q[0]["title"])
    check("queue_entry_has_acceptance_owner_priority", all(e.get("acceptance") and e.get("owner") and e.get("priority") for e in q), len(q))
    check("nonqueue_entries_have_disposition", all(e.get("disposition") for e in entries if e["class"] != "queue"), len(entries) - len(q))

    reg_text = REG_MD.read_text(encoding="utf-8")
    missing_md = [e["id"] for e in entries if e["id"] not in reg_text]
    check("markdown_lists_all_ids", not missing_md, missing_md)
    q_lines = [l for l in reg_text.splitlines() if re.match(r"^\| \d+ \| D-\d{3} \|", l)]
    check("markdown_queue_has_54_rows", len(q_lines) == 54, len(q_lines))

    product_paths = ["ios/app/src", "tools/local-pitch-detector", "core/recognition"]
    changed = git("diff", "--name-only", BASE, "--", *product_paths).splitlines()
    check("product_sources_identical_to_frozen_product_commit", not changed, {"base": BASE, "changed": changed})
    dirty = [l for l in git("status", "--porcelain", "--", *product_paths).splitlines() if l.strip()]
    check("no_uncommitted_product_source_changes", not dirty, dirty)

    sidebar = json.loads((ROOT / "docs/sidebar-progress.json").read_text(encoding="utf-8"))
    scards = [c for c in sidebar["cards"] if c["id"].startswith("FIX-D-")]
    check("sidebar_has_54_queue_cards", len(scards) == 54 and all(e["id"] in c["title"] for e, c in zip(q, scards)), len(scards))
    doing = [c["id"] for c in sidebar["cards"] if c["status"] == "doing"]
    check("sidebar_only_D098_doing", doing == ["FIX-D-098"] and scards[0]["status"] == "doing" and all(c["status"] == "todo" for c in scards[1:]), doing)

    result = {
        "schema_version": "refinement-registry-audit/1.0",
        "date": "2026-12-23",
        "ok": all(c["ok"] for c in checks),
        "counts": {"total": 106, **cls},
        "priority_counts": dict(Counter(e["priority"] for e in q)),
        "product_base": BASE,
        "checks": checks,
    }
    OUT.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"ok": result["ok"], "checks": len(checks), "counts": result["counts"], "priority_counts": result["priority_counts"]}, ensure_ascii=False))


if __name__ == "__main__":
    main()
