#!/usr/bin/env python3
"""Apply the owner-approved P-02a correction to a new overlay version.

The frozen v1 print-literal overlay is read only.  This writes v2 with exactly
one judged cell changed: p04 m60's fourth three-note chord top, index 20 in
both physical_by_measure and event_by_measure (Ab5 -> A5).  The canonical
truth.musicxml and page-map.json are never edited.
"""

from __future__ import annotations

import copy
import hashlib
import json
from pathlib import Path


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[4]
V1 = HERE / "print-literal-p04p05.json"
V2 = HERE / "print-literal-p04p05-v2.json"
V1_EXPECTED_SHA256 = (
    "a91492bd9cb0ff2d74e92e8fd9446032282207375013c2d5b044cb97c1f31192"
)
MEASURE = "60"
INDEX_ZERO_BASED = 20
BEFORE = "Ab5"
AFTER = "A5"


def file_sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main() -> None:
    original_bytes = V1.read_bytes()
    original_sha = hashlib.sha256(original_bytes).hexdigest()
    if original_sha != V1_EXPECTED_SHA256:
        raise SystemExit(f"unexpected v1 overlay hash: {original_sha}")
    v1 = json.loads(original_bytes.decode("utf-8"))
    v2 = copy.deepcopy(v1)
    for key in ("physical_by_measure", "event_by_measure"):
        before_list = v1[key][MEASURE]
        new_list = v2[key][MEASURE]
        if before_list[INDEX_ZERO_BASED] != BEFORE:
            raise AssertionError((key, before_list[INDEX_ZERO_BASED]))
        new_list[INDEX_ZERO_BASED] = AFTER
    v2["schema"] = "r213-print-literal-p04p05-overlay-v2"
    v2["version"] = 2
    v2["supersedes"] = (
        "docs/quality/evidence/R213/truth-dispute-p04p05/print-literal-p04p05.json"
    )
    v2["superseded_sha256"] = original_sha
    v2["owner_decision"] = {
        "decision": "P-02a option A",
        "user_reply": "好，全部按建议。",
        "result": "Accept D-036: p04 m60 chord 4 top is A natural 5 (A5), not Ab5.",
    }
    v2["status"] = (
        "Owner-approved version 2 print-literal comparison overlay (P-02a). "
        "Only D-036's p04 m60 chord-4 top was changed from Ab5 to A5 in both "
        "denominators; v1 remains frozen. D-037 remains unresolved; canonical "
        "truth.musicxml and page-map.json are NOT edited."
    )
    v2["notes"] = (
        "v2 inherits v1 verbatim except indexed D-036 correction. v1 仍保留原字节；"
        "本次订正只作用于 p04 m60 物理/事件两列的第20号（0基）元素 Ab5→A5；"
        "p05 m76 的 D-037 保持 v1 的 C#5 未决。完整时值/声部/读序重建仍另轮。 "
        "v1 原注：" + str(v1.get("notes", ""))
    )
    changes = []
    for key in ("physical_by_measure", "event_by_measure"):
        for i, (old, new) in enumerate(
            zip(v1[key][MEASURE], v2[key][MEASURE], strict=True)
        ):
            if old != new:
                changes.append(
                    {
                        "list": key,
                        "measure": 60,
                        "index_0based": i,
                        "before": old,
                        "after": new,
                    }
                )
    v2["changes_from_v1"] = changes
    assert len(changes) == 2
    assert all(c["measure"] == 60 and c["index_0based"] == 20 for c in changes)
    # Verify nothing other than the two judged list elements changed.
    a = copy.deepcopy(v1)
    b = copy.deepcopy(v2)
    for c in changes:
        a[c["list"]][str(c["measure"])][c["index_0based"]] = c["after"]
    for key in (
        "schema", "version", "supersedes", "superseded_sha256",
        "owner_decision", "status", "notes", "changes_from_v1",
    ):
        if key in v1:
            b[key] = v1[key]
        else:
            b.pop(key, None)
    assert a == b
    V2.write_text(json.dumps(v2, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    print(
        json.dumps(
            {
                "output": str(V2.relative_to(ROOT)),
                "sha256": file_sha256(V2),
                "superseded_sha256": original_sha,
                "changes": changes,
            },
            ensure_ascii=False,
        )
    )


if __name__ == "__main__":
    main()
