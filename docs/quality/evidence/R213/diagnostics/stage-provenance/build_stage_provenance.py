#!/usr/bin/env python3
"""只读回放 R213 p01 的逐事件阶段轨迹（不调用模型、不改生产代码/真值）。

输入：
- R213 p01 六个阶段快照的 MusicXML
- R213 真值（已仲裁的印刷字面口径）
- root-cause-41/blocker-41.json（UNCERTAIN 锚点）
- R212 round1 的 p01.musicxml（仅作为路径对照）

输出：
- event-stage-matrix.tsv：243 个真值发声音符在六阶段的 C/W/M
- uncertain-outside-116.tsv：116 个未落入 UNCERTAIN 锚点的最终错漏
- lost-correct-10.tsv：初识正确、终稿不正确的 10 个音
- stage-provenance-summary.json / .md
"""

from __future__ import annotations

import json
from collections import Counter
from fractions import Fraction
from pathlib import Path
import sys

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[5]  # .../guitar-score
sys.path.insert(0, str(REPO / "tools" / "omr-corpus"))
import strict_compare as sc  # noqa: E402

EVIDENCE = REPO / "docs/quality/evidence/R213"
RUN = EVIDENCE / "runs/p01"
TRUTH = REPO / "docs/quality/truth/un-sueno-en-la-floresta/truth.musicxml"
STAGES = [
    ("initial", "00-initial"),
    ("blind", "01-blind"),
    ("calibrated", "02-calibrated"),
    ("final_audit", "03-final_audit"),
    ("verify1", "04-verify_1"),
    ("verify2", "05-verify_2"),
]
ACTUAL_STAGES = ["initial", "calibrated", "final_audit", "verify1", "verify2"]


def sig(pred):
    if pred is None:
        return ""
    return f"{pred['pitch']}@{pred['onset']}/{pred['dur']}[v{pred['voice']}]"


def main() -> None:
    truth = sc._page_truth(sc.parse_musicxml(TRUTH), 1, 25)
    statuses: dict[tuple[int, int], dict[str, str]] = {}
    details: dict[tuple[int, int], dict[str, dict]] = {}

    for name, dirname in STAGES:
        pred = sc.parse_musicxml(RUN / "snapshots" / dirname / "p01.musicxml")
        for mi, tm in enumerate(truth):
            pm = pred.measures[mi] if mi < len(pred.measures) else None
            if pm is None:
                pairs, t_un, p_un = [], list(tm.events), []
            else:
                pairs, t_un, p_un = sc.align_events(tm.events, pm.events)
            for t, p, diffs in pairs:
                key = (mi, t.order)
                statuses.setdefault(key, {})[name] = (
                    "C" if not any(k in sc.NOTE_FIELDS for k in diffs) else "W"
                )
                details.setdefault(key, {})[name] = {
                    "diffs": diffs,
                    "pred": {
                        "pitch": f"{p.step}{p.alter}{p.octave}",
                        "onset": str(p.onset),
                        "dur": str(p.duration),
                        "voice": p.voice,
                    },
                    "truth": {
                        "pitch": f"{t.step}{t.alter}{t.octave}",
                        "onset": str(t.onset),
                        "dur": str(t.duration),
                        "voice": t.voice,
                        "rest": t.is_rest,
                    },
                }
            for t in t_un:
                key = (mi, t.order)
                statuses.setdefault(key, {})[name] = "M"
                details.setdefault(key, {})[name] = {
                    "diffs": ["miss"],
                    "pred": None,
                    "truth": {
                        "pitch": f"{t.step}{t.alter}{t.octave}",
                        "onset": str(t.onset),
                        "dur": str(t.duration),
                        "voice": t.voice,
                        "rest": t.is_rest,
                    },
                }

    pitched = [k for k in statuses if not details[k]["initial"]["truth"]["rest"]]
    assert len(pitched) == 243

    blocker = json.loads(
        (EVIDENCE / "diagnostics/root-cause-41/blocker-41.json").read_text()
    )
    anchors = {
        (it["measure"], str(it["voice"]), str(it["onset"]))
        for it in blocker["items"]
        if it.get("type") == "UNCERTAIN"
    }

    def truth_key(k):
        t = details[k]["initial"]["truth"]
        return (k[0] + 1, t["voice"], t["onset"])

    def row(k):
        t = details[k]["initial"]["truth"]
        return [
            k[0] + 1,
            k[1],
            t["pitch"],
            t["onset"],
            t["dur"],
            t["voice"],
            "yes" if truth_key(k) in anchors else "no",
            *[statuses[k].get(name, "?") for name, _ in STAGES],
            next((s for s in ACTUAL_STAGES if statuses[k].get(s) != "C"), "none"),
            " | ".join(sig(details[k].get(name, {}).get("pred")) for name, _ in STAGES),
        ]

    header = [
        "measure",
        "truth_order",
        "truth_pitch",
        "truth_onset",
        "truth_duration",
        "truth_voice",
        "in_uncertainty_anchor",
        "initial",
        "blind",
        "calibrated",
        "final_audit",
        "verify1",
        "verify2",
        "first_actual_bad",
        "pred_sig_initial|blind|calibrated|audit|verify1|verify2",
    ]
    with (HERE / "event-stage-matrix.tsv").open("w", encoding="utf-8") as f:
        f.write("\t".join(header) + "\n")
        for k in sorted(pitched):
            f.write("\t".join(map(str, row(k))) + "\n")

    unc = [
        k
        for k in pitched
        if statuses[k]["verify2"] != "C" and truth_key(k) not in anchors
    ]
    assert len(unc) == 116
    with (HERE / "uncertain-outside-116.tsv").open("w", encoding="utf-8") as f:
        f.write("\t".join(header) + "\n")
        for k in sorted(unc):
            f.write("\t".join(map(str, row(k))) + "\n")

    lost = [
        k
        for k in pitched
        if statuses[k]["initial"] == "C" and statuses[k]["verify2"] != "C"
    ]
    assert len(lost) == 10
    with (HERE / "lost-correct-10.tsv").open("w", encoding="utf-8") as f:
        f.write("\t".join(header) + "\n")
        for k in sorted(lost):
            f.write("\t".join(map(str, row(k))) + "\n")

    def transitions(a, b):
        return Counter((statuses[k].get(a, "?"), statuses[k].get(b, "?")) for k in pitched)

    summary = {
        "truth_pitched": len(pitched),
        "stage_correct": {
            name: sum(statuses[k].get(name) == "C" for k in pitched) for name, _ in STAGES
        },
        "stage_counts": {
            name: dict(Counter(statuses[k].get(name, "?") for k in pitched))
            for name, _ in STAGES
        },
        "actual_transitions": {
            f"{a}->{b}": {
                f"{left}->{right}": n
                for (left, right), n in transitions(a, b).items()
            }
            for a, b in zip(ACTUAL_STAGES, ACTUAL_STAGES[1:])
        },
        "final_bad": 156,
        "final_bad_in_uncertainty_anchor": 40,
        "final_bad_outside_uncertainty_anchor": 116,
        "outside116_initial_state": dict(
            Counter(statuses[k]["initial"] for k in unc)
        ),
        "outside116_first_actual_bad": dict(
            Counter(next(s for s in ACTUAL_STAGES if statuses[k].get(s) != "C") for k in unc)
        ),
        "outside116_by_measure": dict(Counter(str(k[0] + 1) for k in unc)),
        "initial_correct_final_bad": len(lost),
        "initial_bad_final_correct": sum(
            statuses[k]["initial"] != "C" and statuses[k]["verify2"] == "C"
            for k in pitched
        ),
    }

    # R212 round1 on the same corrected truth, for a per-system path comparison.
    r212 = sc.parse_musicxml(
        REPO / "docs/quality/evidence/R212/round1/p01.musicxml"
    )
    r213_initial = sc.parse_musicxml(RUN / "snapshots/00-initial/p01.musicxml")
    systems = [(0, 4), (5, 10), (11, 15), (16, 19), (20, 22), (23, 24)]

    def system_scores(pred):
        out = {}
        for a, b in systems:
            correct = total = 0
            for mi in range(a, b + 1):
                pairs, tun, _ = sc.align_events(
                    truth[mi].events,
                    pred.measures[mi].events if mi < len(pred.measures) else [],
                )
                for tnt, _p, diffs in pairs:
                    if not tnt.is_rest:
                        total += 1
                        if not any(k in sc.NOTE_FIELDS for k in diffs):
                            correct += 1
                total += sum(not x.is_rest for x in tun)
            out[f"m{a+1}-m{b+1}"] = {"correct": correct, "total": total}
        return out

    summary["same_image_path_comparison"] = {
        "R212_agent_read_image_round1": system_scores(r212),
        "R213_direct_api_initial": system_scores(r213_initial),
        "R212_round1_total": sum(
            v["correct"] for v in system_scores(r212).values()
        ),
        "R213_initial_total": sum(
            v["correct"] for v in system_scores(r213_initial).values()
        ),
        "note": "R212 image pixel sizes almost identical; path/tool/context and output contract differ.",
    }
    summary["initial_vs_blind_identical_requests"] = [
        {
            "system": i + 1,
            "initial_correct": sum(
                statuses[k]["initial"] == "C" for k in pitched if k[0] in range(*r)
            ),
            "blind_correct": sum(
                statuses[k]["blind"] == "C" for k in pitched if k[0] in range(*r)
            ),
            "total": sum(k[0] in range(*r) for k in pitched),
        }
        for i, r in enumerate([(0, 5), (5, 11), (11, 16), (16, 20), (20, 23), (23, 25)])
    ]
    summary["request_identity_initial_vs_blind"] = True
    calls = json.loads((RUN / "calls.json").read_text())
    summary["request_identity_initial_vs_blind"] = all(
        calls[a]["request_system"] == calls[b]["request_system"]
        and calls[a]["request_user"] == calls[b]["request_user"]
        and calls[a]["image_ids"] == calls[b]["image_ids"]
        and calls[a]["reasoning_effort"] == calls[b]["reasoning_effort"]
        for a, b in zip([0, 1, 2, 3, 4, 5], [9, 8, 7, 6, 10, 11])
    )
    (HERE / "stage-provenance-summary.json").write_text(
        json.dumps(summary, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    print(json.dumps(summary, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
