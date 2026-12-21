#!/usr/bin/env python3
"""用与 strict_compare 相同的 Event/DP 对齐口径，给两个 s06 单变量探针打分。

只评 m24–m25 的 60 个真值发声音符；不改真值。结果与归档 initial call5=17/60 对照。
"""
from __future__ import annotations
import json
import sys
from fractions import Fraction
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[5]
sys.path.insert(0, str(REPO / "tools/omr-corpus"))
import strict_compare as sc  # noqa: E402

TRUTH = sc._page_truth(
    sc.parse_musicxml(
        REPO / "docs/quality/truth/un-sueno-en-la-floresta/truth.musicxml"
    ),
    1,
    25,
)


def events_for_measure(m):
    groups = {}
    for e in m["events"]:
        onset = Fraction(str(e["onset"]))
        voice = str(e.get("voice", "1"))
        staff = str(e.get("staff", 1))
        groups.setdefault((onset, voice, staff), []).append(e)
    out = []
    for i, e in enumerate(m["events"]):
        onset = Fraction(str(e["onset"]))
        dur = Fraction(str(e["duration"]))
        rest = bool(e.get("rest", False))
        grace = bool(e.get("grace", False))
        voice = str(e.get("voice", "1"))
        staff = str(e.get("staff", 1))
        if rest:
            written = step = octave = sounding = alter = None
        else:
            step = e["step"]
            alter = int(e.get("alter", 0))
            octave = int(e["octave"])
            written = (octave + 1) * 12 + sc.PC[step] + alter
            sounding = written - 12  # 本页 G 谱号 octave_change=-1
        tm = (
            (int(e["tuplet"]["actual"]), int(e["tuplet"]["normal"]))
            if e.get("tuplet")
            else None
        )
        ties = tuple(
            sorted(
                "start" if e.get(k) else "stop"
                for k in ["tie_start", "tie_stop"]
                if e.get(k)
            )
        )
        same = groups[(onset, voice, staff)]
        prior = sum(1 for x in same[:i] if not x.get("grace", False))
        chord = prior > 0 and not grace
        sig = tuple(
            sorted(
                (
                    ((int(x.get("octave", 0)) + 1) * 12 + sc.PC[x["step"]] + int(x.get("alter", 0)) - 12)
                    if not x.get("rest", False)
                    else -1,
                    ((int(x.get("octave", 0)) + 1) * 12 + sc.PC[x["step"]] + int(x.get("alter", 0)))
                    if not x.get("rest", False)
                    else None,
                    int(x.get("octave", 0)) if not x.get("rest", False) else None,
                )
                for x in same
            )
        )
        out.append(
            sc.Event(
                measure=m["number"] - 24,
                order=i,
                onset=onset,
                duration=Fraction(0) if grace else dur,
                is_rest=rest,
                sounding=sounding,
                written=written,
                step=step,
                alter=alter,
                octave=octave,
                voice=voice,
                staff=staff,
                grace=grace,
                tie=ties,
                timemod=tm,
                chord=chord,
                chord_group=sig,
            )
        )
    return out


def score_text(text: str) -> dict:
    d = json.loads(text)
    correct = total = wrong = miss = extra = 0
    for mi in [23, 24]:
        m = next((x for x in d["measures"] if x["number"] == mi + 1), None)
        if m is None:
            total += sum(not e.is_rest for e in TRUTH[mi].events)
            miss += sum(not e.is_rest for e in TRUTH[mi].events)
            continue
        ev = events_for_measure(m)
        pairs, tu, pu = sc.align_events(TRUTH[mi].events, ev)
        for t, _p, diffs in pairs:
            if not t.is_rest:
                total += 1
                if not any(k in sc.NOTE_FIELDS for k in diffs):
                    correct += 1
                else:
                    wrong += 1
        for t in tu:
            if not t.is_rest:
                total += 1
                miss += 1
        extra += sum(not p.is_rest for p in pu)
    return {
        "correct": correct,
        "total": total,
        "wrong": wrong,
        "miss": miss,
        "extra": extra,
    }


def main():
    calls = json.loads(
        (
            REPO / "docs/quality/evidence/R213/runs/p01/calls.json"
        ).read_text()
    )
    out = {
        "metric": "strict pitched core fields (sc.NOTE_FIELDS), m24–m25, truth unchanged",
        "archived_initial_call5": score_text(calls[5]["response_text"]),
    }
    for name in ["anti-fingering", "single-full-image"]:
        p = HERE / "prompt-probes" / (name + ".json")
        o = json.loads(p.read_text())
        out[name] = {
            "status": o["status"],
            "elapsed_s": round(o["elapsed_s"], 1),
            "usage": o.get("usage"),
            **score_text(o["response_text"]),
        }
    (HERE / "prompt-probes/summary.json").write_text(
        json.dumps(out, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    print(json.dumps(out, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
