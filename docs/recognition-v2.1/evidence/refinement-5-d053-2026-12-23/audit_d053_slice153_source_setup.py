#!/usr/bin/env python3
"""Read-only audit of the slice153 neutral source-pixel preparation for marking truth.

It verifies source identity, 15 rendered page dimensions/hashes, neutral reading
helpers and OCR-candidate inventory.  It deliberately does NOT call the prepared
inputs ground truth and records that no double-blind read had completed at stop.
"""
from __future__ import annotations
import hashlib, json
from pathlib import Path
from PIL import Image

ROOT = Path.cwd()
E = ROOT / "docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23"
D = E / "artifacts/after-slice153"
PDF = Path("/Users/kevin/Downloads/古典吉他谱全集/彝族舞曲（杨雪霏版）.pdf")
PDF_SHA = "36f29a89b7d1cbfb741156110353855701d40c02a328da0f703181042bf370b1"

def sha(p: Path) -> str:
    h = hashlib.sha256()
    with p.open("rb") as f:
        for b in iter(lambda: f.read(1 << 20), b""):
            h.update(b)
    return h.hexdigest()

checks = []
def check(name, ok, detail):
    checks.append({"name": name, "ok": bool(ok), "detail": detail})

check("source_pdf_sha256", PDF.is_file() and sha(PDF) == PDF_SHA,
      {"path": str(PDF), "sha256": PDF_SHA})
manifest = json.loads((D / "source-page-manifest.json").read_text())
check("manifest_schema_and_unfrozen",
      manifest.get("schema") == "d053.marking-source-pages/1.0"
      and manifest.get("truth_frozen") is False
      and manifest.get("blind_truth_reads_completed") == [],
      {"schema": manifest.get("schema"), "truth_frozen": manifest.get("truth_frozen"),
       "blind_truth_reads_completed": manifest.get("blind_truth_reads_completed")})
pages = manifest.get("pages", [])
check("source_page_count_15", len(pages) == 15, len(pages))
page_ok = []
for i, row in enumerate(pages, 1):
    p = D / "source-pages" / f"p{i:03d}.png"
    with Image.open(p) as im:
        size = list(im.size)
    ok = (row.get("page") == i and p.is_file() and row.get("sha256") == sha(p)
          and size == [2380, 3368] and row.get("width") == 2380 and row.get("height") == 3368)
    page_ok.append({"page": i, "ok": ok, "size": size, "sha256": row.get("sha256")})
check("all_15_rendered_pages_2380x3368_with_manifest_sha256",
      all(x["ok"] for x in page_ok), page_ok)
check("neutral_page1_bands_4", len(list((D / "neutral-page1-bands").glob("*.png"))) == 4,
      sorted(p.name for p in (D / "neutral-page1-bands").glob("*.png")))
check("neutral_page2_bands_4", len(list((D / "neutral-page2-bands").glob("*.png"))) == 4,
      sorted(p.name for p in (D / "neutral-page2-bands").glob("*.png")))
check("grid_overlays_1_4", sorted(p.name for p in (D / "grid-overlays").glob("*.png"))
      == [f"p{i:03d}-grid.png" for i in range(1, 5)],
      sorted(p.name for p in (D / "grid-overlays").glob("*.png")))
ocr_counts = {}
for i in range(1, 16):
    p = D / "ocr" / f"p{i:03d}-ocr.json"
    ocr_counts[i] = len(json.loads(p.read_text()).get("items", []))
check("ocr_candidate_files_15_readable", len(ocr_counts) == 15,
      {"count": len(ocr_counts), "candidate_rows_by_page": ocr_counts,
       "warning": "OCR candidates are not truth and Vision missed small text in this score."})
check("helper_scripts_saved",
      (D / "render_source_pages.swift").is_file() and (D / "ocr_source_pages.swift").is_file(),
      [str(D / "render_source_pages.swift"), str(D / "ocr_source_pages.swift")])
blind_truth = sorted(str(p.relative_to(D)) for p in (D / "blind").glob("p*-?.json")) if (D / "blind").exists() else []
check("no_blind_truth_completed_at_stop", blind_truth == [], blind_truth)

audit = {"schema": "d053.marking-source-setup-audit/1.0", "checks_total": len(checks),
         "checks_passed": sum(c["ok"] for c in checks), "all_pass": all(c["ok"] for c in checks),
         "checks": checks,
         "scope_note": "Audits preparation only, not marking truth or product recognition."}
(D / "audit-marking-source-setup.json").write_text(json.dumps(audit, ensure_ascii=False, indent=2) + "\n")
state = {"schema": "d053.current-round-state/1.0", "stage": "D-053",
         "round": "marking-truth-source-preparation",
         "status": "interrupted_by_user_to_save_and_reopen_window",
         "product_changed": False, "new_truth_files": [], "independent_defects_added": 0,
         "prepared_source_pages": 15, "neutral_page_bands": [1, 2],
         "grid_overlay_pages": [1, 2, 3, 4], "ocr_candidate_pages": 15,
         "blind_reads_completed": [],
         "interruption_note": "Host restarted twice while blind readers were running; no blind JSON was produced. Attempts are not evidence and must not be cited as truth.",
         "next_step": "Start fresh independent blind readers one page at a time (p001 A/B, then p002 A/B, ...), compare, arbitrate only disagreements, freeze per-page marking truth with source-page coordinates and system/measure/span links; then audit and proceed to p003+."}
(D / "current-round-state.json").write_text(json.dumps(state, ensure_ascii=False, indent=2) + "\n")
print(json.dumps({"checks_passed": audit["checks_passed"], "checks_total": audit["checks_total"],
                  "all_pass": audit["all_pass"], "audit": str(D / "audit-marking-source-setup.json")},
                 ensure_ascii=False))
raise SystemExit(0 if audit["all_pass"] else 1)
