#!/usr/bin/env python3
"""Summarize the DSH session events behind the 2026-12-21 full-page reading sample.

Reads the local zstd session log read-only. Prints a small, secret-free summary of
tool calls in turn 221 (the 299-note reading run), including the timed-reading
subset between the start marker and the freeze step.
"""

from __future__ import annotations

import argparse
import collections
import datetime as dt
import json
import os
import pathlib
import subprocess


SESSION = (
    pathlib.Path.home()
    / ".dsh/sessions/--Users-kevin-.dsh-qqbot-workspace--"
    / "session-10c96599-e342-4dba-a7ff-844bdc64f5ca"
    / "session.v4.jsonl.zstd"
)
TZ = dt.timezone(dt.timedelta(hours=8))


def events(path: pathlib.Path):
    p = subprocess.Popen(
        ["zstdcat", str(path)], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL
    )
    assert p.stdout is not None
    for raw in p.stdout:
        try:
            yield json.loads(raw)
        except json.JSONDecodeError:
            continue
    p.wait()


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--session", type=pathlib.Path, default=SESSION)
    ap.add_argument("--out", type=pathlib.Path)
    ap.add_argument("--turn", type=int, default=221)
    args = ap.parse_args()

    calls = []
    headers = []
    for e in events(args.session):
        typ = e.get("type")
        data = e.get("data") or {}
        if typ == "tool/call" and data.get("turn") == args.turn:
            calls.append(
                {
                    "seq": e.get("seq"),
                    "time": e.get("time"),
                    "step": data.get("step"),
                    "name": data.get("name"),
                    "arguments": data.get("arguments"),
                }
            )
        elif typ == "request/header":
            headers.append((e.get("time", 0), data))

    if not calls:
        raise SystemExit(f"turn {args.turn}: no tool/call events")

    start = next(
        c["time"] for c in calls if c["step"] == 30 and c["name"] == "bash"
    )
    freeze = next(
        c["time"] for c in calls if c["step"] == 98 and c["name"] == "bash"
    )

    def stats(items):
        return dict(sorted(collections.Counter(c["name"] for c in items).items()))

    def local(ms):
        return dt.datetime.fromtimestamp(ms / 1000, TZ).isoformat(timespec="seconds")

    timed = [c for c in calls if start <= c["time"] <= freeze]
    read_images = [c for c in calls if c["name"] == "read_image"]

    def read_category(c):
        try:
            p = json.loads(c["arguments"]).get("file_path", "")
        except json.JSONDecodeError:
            p = ""
        if "/bach-thumbs/" in p:
            return "page_thumbnails_before_timer"
        if "/measure-crops/" in p:
            return "measure_crops"
        if "/blind2/" in p:
            return "local_zooms_or_annotations"
        return "other"

    header = None
    for tm, data in headers:
        if tm <= start:
            h = data.get("header") or {}
            if "config" in h:
                header = h
    config = (header or {}).get("config", {})

    summary = {
        "source_session": "session-10c96599-e342-4dba-a7ff-844bdc64f5ca",
        "turn": args.turn,
        "start": local(start),
        "freeze": local(freeze),
        "timed_seconds": round((freeze - start) / 1000),
        "model_config_before_start": {
            k: config.get(k)
            for k in ("provider", "model", "reasoningEffort", "maxTokens")
        },
        "all_turn_tool_calls": stats(calls),
        "timed_reading_tool_calls": stats(timed),
        "timed_read_image_count": sum(1 for c in timed if c["name"] == "read_image"),
        "read_image_categories_whole_turn": dict(
            sorted(collections.Counter(read_category(c) for c in read_images).items())
        ),
        "skill_calls": sum(1 for c in calls if c["name"] == "skill"),
        "non_builtin_reading_tools": sorted(
            {c["name"] for c in calls if c["name"] not in {"bash", "read_image", "present"}}
        ),
    }
    text = json.dumps(summary, ensure_ascii=False, indent=2) + "\n"
    if args.out:
        args.out.parent.mkdir(parents=True, exist_ok=True)
        args.out.write_text(text)
    print(text, end="")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
