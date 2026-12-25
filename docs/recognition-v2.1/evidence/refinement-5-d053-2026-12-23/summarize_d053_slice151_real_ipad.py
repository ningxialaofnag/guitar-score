#!/usr/bin/env python3
"""Summarize the real-iPad R208 continuation (UI pages 8-14) from captured files.

This is a read-only evidence reducer.  It does not import the recognizer or the
app and does not infer a UI state that was never captured.  In particular:
page 14's four HTTP responses completed, but no proofreading screenshot was
taken before the user stopped the test, so its UI completion is unknown.
"""
from __future__ import annotations

import hashlib
import json
from datetime import datetime
from pathlib import Path


HERE = Path(__file__).resolve().parent
A150 = HERE / "artifacts" / "after-slice150"
A151 = HERE / "artifacts" / "after-slice151"
CAP = A151 / "app-request-capture-ipad-p8-15"
TIMINGS = A151 / "logs" / "proxy-ipad-timings-p8-15.jsonl"
IDENTITY = A151 / "logs" / "host-identity-ipad-p8.json"
OUT = A151 / "real-ipad-p8-14-summary.json"


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


# Visual brackets come from the retained selected frame images.  Times are
# relative to the start of the screen recording; a bracket means the last frame
# before the UI changed and the first frame where the new state is visible.
PAGE_INFO = {
    8: {
        "page_id": "p007",
        "state": "proofreading_ready_observed",
        "touch_bracket": [1.55, 1.60],
        "ready_bracket": [13.50, 13.55],
        "frames": ["f1.55.png", "f1.60.png", "f13.50.png", "f13.55.png"],
    },
    9: {
        "page_id": "p008",
        "state": "proofreading_ready_observed",
        "touch_bracket": [1.45, 1.50],
        "ready_bracket": [13.05, 13.10],
        "frames": ["f1.45.png", "f1.50.png", "f13.05.png", "f13.10.png"],
    },
    10: {
        "page_id": "p009",
        "state": "proofreading_ready_observed",
        "touch_bracket": [1.60, 1.65],
        "ready_bracket": [12.25, 12.30],
        "frames": ["f1.60.png", "f1.65.png", "f12.25.png", "f12.30.png"],
    },
    11: {
        "page_id": "p010",
        "state": "proofreading_ready_observed",
        "touch_bracket": [1.65, 1.66],
        "ready_bracket": [12.15, 12.16],
        "frames": ["f1.65.png", "f1.66.png", "f12.15.png", "f12.16.png"],
    },
    12: {
        "page_id": "p011",
        "state": "proofreading_ready_observed",
        "touch_bracket": [1.70, 1.75],
        "ready_bracket": [18.60, 18.65],
        "frames": ["f1.70.png", "f1.75.png", "f18.60.png", "f18.65.png"],
    },
    13: {
        "page_id": "p012",
        "state": "recognition_failed_before_proofreading",
        "touch_bracket": [1.55, 1.60],
        "failure_bracket": [12.25, 12.30],
        "frames": ["f000032.png", "f000033.png", "f000246.png", "f000247.png"],
    },
    14: {
        "page_id": "p013",
        "state": "http_responses_completed_ui_ready_unobserved",
        "screenshot": "p14-preflight.png",
        "note": (
            "第13页错误页点“下一页”后自动进入第14页识别；p14-preflight.png 显示"
            "“正在识别·本地检测器读取第1/5行”。四系统响应全部完成，但用户叫停时"
            "没有截取到校对页或录屏，所以只报告 HTTP 区间，不声称 UI 已可校对。"
        ),
    },
}


def main() -> None:
    host = load(IDENTITY)
    rows = [json.loads(line) for line in TIMINGS.read_text().splitlines() if line.strip()]
    assert len(rows) == 30, len(rows)
    assert [row["sequence"] for row in rows] == list(range(1, 31))
    assert all(row["status"] == 200 for row in rows)
    seen_sources: set[str] = set()

    by_page: dict[int, list[dict]] = {page: [] for page in range(8, 15)}
    for row in rows:
        sid = row["system_id"]
        prefix = int(sid[1:4])
        page = prefix + 1
        response = CAP / f"{row['sequence']:03d}-{sid}.response.raw.json"
        manifest = CAP / f"{row['sequence']:03d}-{sid}.manifest.json"
        request_meta = CAP / f"{row['sequence']:03d}-{sid}.request-meta.json"
        crop = CAP / f"{row['sequence']:03d}-{sid}.crop.png"
        for path in (response, manifest, request_meta, crop):
            assert path.is_file(), path

        envelope = load(response)
        text = envelope["line_result_json"]
        assert hashlib.sha256(text.encode("utf-8")).hexdigest() == envelope["line_result_sha256"]
        assert envelope["identity"] == host
        seen_sources.add(envelope["identity"]["source_sha256"])
        line = json.loads(text)
        assert line["system_id"] == sid
        events = [event for measure in line["measures"] for event in measure["events"]]
        nulls = {
            "duration": [e["id"] for e in events if e.get("duration") is None],
            "onset": [e["id"] for e in events if e.get("onset") is None],
            "type": [e["id"] for e in events if e.get("type") is None],
            "voice": [
                e["id"] for e in events
                if e.get("voice") in (None, "", "unassigned", "unspecified")
            ],
        }
        meta = load(request_meta)
        man = load(manifest)
        system = next(item for item in man["systems"] if item["system_id"] == sid)
        assert meta["system_id"] == sid
        assert meta["manifest_sha256"] == sha256(manifest)
        assert meta["crop_sha256"] == system["crop_sha256"] == sha256(crop)
        by_page[page].append({
            "sequence": row["sequence"],
            "system_id": sid,
            "events": len(events),
            "measures": len(line["measures"]),
            "nulls": nulls,
            "line_result_sha256": envelope["line_result_sha256"],
            "crop_sha256": meta["crop_sha256"],
            "crop_size_px": system["crop_size_px"],
        })

    assert seen_sources == {host["source_sha256"]}, seen_sources

    pages = []
    for page in range(8, 15):
        info = PAGE_INFO[page]
        systems = by_page[page]
        r = [row for row in rows if int(row["system_id"][1:4]) + 1 == page]
        assert len(r) == len(systems)
        first = r[0]["t_received"]
        last = r[-1]["t_response_sent"]
        item = {
            "ui_page": page,
            "page_id": info["page_id"],
            "state": info["state"],
            "systems": [s["system_id"] for s in systems],
            "events": sum(s["events"] for s in systems),
            "http_200": len(r),
            "first_received_epoch": first,
            "last_response_epoch": last,
            "first_to_last_response_s": round(last - first, 4),
            "upstream_sum_s": round(sum(row["upstream_s"] for row in r), 4),
            "all_rhythm_fields_complete": all(
                not any(s["nulls"].values()) for s in systems
            ),
        }
        if "frames" in info:
            frame_dir = A151 / ("frames-p13" if page == 13 else f"frames-p{page}")
            for name in info["frames"]:
                assert (frame_dir / name).is_file(), frame_dir / name
            item["frame_scan"] = {
                "video": f"p{page}-run.mp4",
                "analysis": "retained frames; bracket = last previous state to first new state",
                "frames": [str((frame_dir / name).relative_to(A151)) for name in info["frames"]],
                "touch_frame_interval_s": info["touch_bracket"],
            }
        if "ready_bracket" in info:
            item["frame_scan"]["first_proofreading_ready_frame_interval_s"] = info["ready_bracket"]
            lo = info["ready_bracket"][0] - info["touch_bracket"][1]
            hi = info["ready_bracket"][1] - info["touch_bracket"][0]
            item["touch_to_proofreading_interval_s"] = [round(lo, 2), round(hi, 2)]
            item["within_10s"] = hi <= 10.0
            item["above_10s_proven"] = lo > 10.0
        if "failure_bracket" in info:
            item["frame_scan"]["first_failure_frame_interval_s"] = info["failure_bracket"]
            lo = info["failure_bracket"][0] - info["touch_bracket"][1]
            hi = info["failure_bracket"][1] - info["touch_bracket"][0]
            item["touch_to_failure_interval_s"] = [round(lo, 2), round(hi, 2)]
            item["within_10s"] = None
            item["above_10s_proven"] = None
        if page == 14:
            item["screenshot"] = info["screenshot"]
            item["note"] = info["note"]
            # The first request is made after the touch.  Therefore the elapsed
            # time from touch to last response is at least first->last.
            item["http_lower_bound_from_first_request_to_last_response_s"] = item["first_to_last_response_s"]
            item["within_10s"] = False
            item["above_10s_proven"] = item["first_to_last_response_s"] > 10.0
        pages.append(item)

    p13_first = next(
        s for s in by_page[13] if s["system_id"] == "p012-s01"
    )
    fatal = {
        "system_id": "p012-s01",
        "event_id": "n012",
        "duration": None,
        "type": None,
        "onset": None,
        "voice": "unassigned",
        "uncertainty": "sem-missing-001: v12 raw note row missing; rhythm/voice not asserted",
        "app_error": "新识别事件 p012-s01/n012 缺少可解析时值，拒绝合成占位谱",
        "adapter_rule": "ios/app/src/commonMain/kotlin/com/guitarscore/app/omr/NewRecognitionAdapter.kt:150-161 (fail-closed)",
    }
    assert p13_first["nulls"]["duration"] == ["n012", "n015"]
    assert p13_first["nulls"]["onset"] == ["n012", "n013", "n014", "n015", "n016"]
    assert p13_first["nulls"]["type"] == ["n012", "n015"]
    assert p13_first["nulls"]["voice"] == ["n012", "n015"]

    r208_path = A150 / "real-ipad-r208-summary.json"
    r208 = load(r208_path)
    report = {
        "schema": "d053.slice151.real-ipad-p8-14/1.0",
        "generated_at": datetime.now().astimezone().isoformat(timespec="seconds"),
        "time_window_recorded": "2026-12-25 11:18–11:27 Asia/Shanghai",
        "source": {
            "r208_summary": str(r208_path.relative_to(HERE)),
            "r208_summary_sha256": sha256(r208_path),
            "capture_dir": str(CAP.relative_to(HERE)),
            "proxy_timings": str(TIMINGS.relative_to(HERE)),
            "host_identity": str(IDENTITY.relative_to(HERE)),
        },
        "device": r208["device"],
        "app_device_binary_sha256": r208["app"]["device_binary_sha256"],
        "host": host,
        "capture": {
            "requests": len(rows),
            "http_200": sum(row["status"] == 200 for row in rows),
            "all_source_sha256": host["source_sha256"],
            "sequences": [row["sequence"] for row in rows],
            "response_envelope_identity_equal": True,
        },
        "pages": pages,
        "page13_fatal_fields": fatal,
        "page14_note": (
            "Page 14's 4 requests completed in 11.9917s first-to-last; the first "
            "request is necessarily after the touch, so touch-to-last-response "
            "is >=11.9917s and cannot meet <=10.0s. No UI-ready screenshot was "
            "retained before the user stopped the test."
        ),
        "not_tested": [15],
        "stopped_by_user": {
            "at_local": "2026-12-25 about 11:26–11:27 CST",
            "reason": "boarding; user would leave the iPad at another house",
            "processes_cleaned": True,
            "no_ipad_available_after_return": True,
        },
        "status": {
            "real_ipad_continuation_tested": True,
            "real_ipad_proofreading_observed_pages_8_to_12": True,
            "real_ipad_page13_failed": True,
            "real_ipad_page14_http_only": True,
            "real_ipad_all15_pass": False,
            "GB_claimed": False,
            "GA_claimed": False,
            "D053_closed": False,
            "D110_fixed": False,
            "product_changed": False,
            "new_independent_defects": 0,
        },
        "limitations": [
            "Pages 8–12 UI timing brackets come from retained screen frames and the measured HID touch; one frame step is 0.05s (p11 has 0.01s refinement around the transition).",
            "Page 13's first failing system is the real iPad's p012-s01 response; it never reached the proofreading page.",
            "Page 14's four responses were captured after tapping next on page13's error page, but no later screenshot/video exists; do not call its UI completion observed.",
            "Page 15 has no measurement. The full 15-page iPad G-B is not met or completed.",
        ],
    }
    OUT.write_text(
        json.dumps(report, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({
        "output": str(OUT),
        "sha256": sha256(OUT),
        "pages": [
            {k: p.get(k) for k in (
                "ui_page", "state", "touch_to_proofreading_interval_s",
                "first_to_last_response_s", "above_10s_proven", "within_10s",
            )}
            for p in pages
        ],
    }, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
