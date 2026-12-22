#!/usr/bin/env python3
"""Read-only audit of the artifacts left by the D-100 real-app acceptance."""
from __future__ import annotations

import base64
import hashlib
import json
import plistlib
from pathlib import Path
import xml.etree.ElementTree as ET

HERE = Path(__file__).resolve().parent
A = HERE / "artifacts"


def digest(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def xml_summary(path: Path) -> dict:
    root = ET.parse(path).getroot()
    measures = root.findall("./part/measure")
    return {
        "sha256": digest(path),
        "bytes": path.stat().st_size,
        "measures": len(measures),
        "notes_including_rests": len(root.findall(".//note")),
        "rests": len(root.findall(".//rest")),
    }


def reader_prefs(path: Path) -> dict:
    with path.open("rb") as handle:
        prefs = plistlib.load(handle)
    result: dict = {}
    for key in ("reader.bookmarks", "reader.positions"):
        raw = prefs.get(f"com.guitarscore.{key}")
        rows = []
        if isinstance(raw, str):
            for line in raw.splitlines()[1:]:
                token, *rest = line.split(" ")
                rows.append({"score": base64.b64decode(token).decode(), "values": rest})
        result[key] = rows
    zooms = []
    raw = prefs.get("com.guitarscore.original.zoomPreferences")
    if isinstance(raw, str):
        for line in raw.splitlines()[1:]:
            token, value = line.split(" ")
            zooms.append({"original": base64.b64decode(token).decode(), "zoom": value})
    result["original.zoomPreferences"] = zooms
    result["original.page.a6e7cf60922a8f95"] = prefs.get(
        "com.guitarscore.original.page.a6e7cf60922a8f95"
    )
    return result


def main() -> None:
    before = A / "before-rebuild-book.musicxml"
    before_page1 = A / "before-rebuild-rqp1.musicxml"
    after_rqp0 = A / "saved-musicxml/rqp-a6e7cf60922a8f95-0.musicxml"
    after_rqp1 = A / "saved-musicxml/rqp-a6e7cf60922a8f95-1.musicxml"
    after_book = A / "saved-musicxml/mx-book-9b595584d4560e93.musicxml"
    report = {
        "pre_rebuild": {
            "book": xml_summary(before),
            "page1_of_old_proof": xml_summary(before_page1),
            "pending_file": {
                "name": "pre-rebuild-pending.migration",
                "sha256": digest(A / "pre-rebuild-pending.migration"),
                "bytes": (A / "pre-rebuild-pending.migration").stat().st_size,
            },
            "links": (A / "links-before-rebuild.tsv").read_text().splitlines(),
            "reader": reader_prefs(A / "preferences-seeded-before-rebuild.plist"),
        },
        "post_rebuild": {
            "new_first_page_proof": xml_summary(after_rqp0),
            "migrated_old_second_page_proof": xml_summary(after_rqp1),
            "rebuilt_linked_book": xml_summary(after_book),
            "old_proof_byte_identical": after_rqp1.read_bytes() == before_page1.read_bytes(),
            "pending_file_count": int((A / "pending-file-count-after.txt").read_text().strip()),
            "links": (A / "links-after-rebuild.tsv").read_text().splitlines(),
            "reader_after_reopen": reader_prefs(A / "preferences-after-rebuild.plist"),
        },
        "expected": {
            "old_bookmark_and_position_page_index": "1",
            "migrated_bookmark_and_position_page_index": "3",
            "rebuilt_display_page_count": 4,
            "associated_page": "old proof moved from original page 0 to original page 1; its 38 measures become the last 38 of the rebuilt 76-measure book",
        },
    }
    print(json.dumps(report, ensure_ascii=False, indent=2) + "\n")


if __name__ == "__main__":
    main()
