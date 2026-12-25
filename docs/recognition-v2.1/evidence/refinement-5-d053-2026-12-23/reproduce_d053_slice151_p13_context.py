#!/usr/bin/env python3
"""Isolated replay: does missing worker attribute context explain iPad p13 failure?

Run A: fresh local-host + actual iPad p012-s01 only.
Run B: fresh local-host + simulator R204 history through p011-s05, then the
       exact same actual iPad p012-s01 request.

No product code, model, threshold, truth or captured bytes are modified.  The
history uses the already captured R204 requests only to reproduce the resolved
2/4 carry state; the final request is the real iPad capture that failed.
"""
from __future__ import annotations

import base64
import hashlib
import http.client
import json
import os
import subprocess
import time
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
ACT = HERE / "artifacts/after-slice151/app-request-capture-ipad-p8-15"
SIM = HERE / "artifacts/after-slice145/app-request-capture-r204"
OUTDIR = HERE / "artifacts/after-slice151/p13-context-replay"
CLI = ROOT / "tools/recognition-cli/build/install/recognition-cli/bin/recognition-cli"
LOCK = ROOT / "tools/local-pitch-detector/lock.json"
WORKER = ROOT / "tools/local-pitch-detector/worker.py"
PY = Path("/Users/kevin/Documents/musvit-eval/copisteria/.venv/bin/python")


def load_request(directory: Path, prefix: str) -> tuple[dict, dict]:
    meta = json.loads((directory / f"{prefix}.request-meta.json").read_text(encoding="utf-8"))
    manifest = (directory / f"{prefix}.manifest.json").read_text(encoding="utf-8")
    crop = (directory / f"{prefix}.crop.png").read_bytes()
    assert hashlib.sha256(manifest.encode("utf-8")).hexdigest() == meta["manifest_sha256"]
    assert hashlib.sha256(crop).hexdigest() == meta["crop_sha256"]
    body = json.dumps({
        "protocol_version": "local-recognition-host/1.0",
        "manifest_json": manifest,
        "system_id": meta["system_id"],
        "crop_png_base64": base64.b64encode(crop).decode("ascii"),
    }, ensure_ascii=False).encode("utf-8")
    return {"prefix": prefix, "body": body, "system_id": meta["system_id"], "directory": directory}, meta


def http_call(port: int, path: str, body: bytes | None = None) -> tuple[int, bytes, float]:
    started = time.monotonic()
    conn = http.client.HTTPConnection("127.0.0.1", port, timeout=300)
    try:
        if body is None:
            conn.request("GET", path)
        else:
            conn.request("POST", path, body=body, headers={"Content-Type": "application/json"})
        resp = conn.getresponse()
        data = resp.read()
        return resp.status, data, time.monotonic() - started
    finally:
        conn.close()


def wait_identity(port: int, timeout: float = 120.0) -> tuple[dict, float]:
    started = time.monotonic()
    while True:
        try:
            status, data, _ = http_call(port, "/v1/identity")
            if status == 200:
                return json.loads(data.decode("utf-8")), time.monotonic() - started
        except OSError:
            pass
        if time.monotonic() - started > timeout:
            raise TimeoutError(f"local-host port {port} did not become ready")
        time.sleep(0.1)


def missing_fields(line: dict) -> dict:
    ev = [e for m in line.get("measures", []) for e in m.get("events", [])]
    return {
        "duration": [e["id"] for e in ev if e.get("duration") is None],
        "onset": [e["id"] for e in ev if e.get("onset") is None],
        "type": [e["id"] for e in ev if e.get("type") is None],
        "voice": [e["id"] for e in ev if e.get("voice") in (None, "", "unassigned", "unspecified")],
    }


def run_case(label: str, port: int, items: list[tuple[Path, str]]) -> dict:
    OUTDIR.mkdir(parents=True, exist_ok=True)
    stdout_path = OUTDIR / f"{label}.host.stdout.log"
    stderr_path = OUTDIR / f"{label}.host.stderr.log"
    env = os.environ.copy()
    env["JAVA_HOME"] = "/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home"
    with stdout_path.open("wb") as out, stderr_path.open("wb") as err:
        proc = subprocess.Popen(
            [str(CLI), "local-host", "--lock", str(LOCK),
             "--worker", str(PY), "--worker-arg", str(WORKER), "--port", str(port)],
            cwd=str(ROOT), env=env, stdout=out, stderr=err,
        )
        try:
            identity, ready_wait = wait_identity(port)
            rows = []
            for index, (directory, prefix) in enumerate(items):
                req, meta = load_request(directory, prefix)
                status, data, wall = http_call(port, "/v1/recognize-system", req["body"])
                envelope = json.loads(data.decode("utf-8"))
                text = envelope["line_result_json"]
                line = json.loads(text)
                digest = hashlib.sha256(text.encode("utf-8")).hexdigest()
                expected_file = directory / f"{prefix}.response.raw.json"
                expected = json.loads(expected_file.read_text())
                rows.append({
                    "index": index,
                    "input_directory": directory.name,
                    "prefix": prefix,
                    "system_id": req["system_id"],
                    "http_status": status,
                    "wall_s": round(wall, 4),
                    "elapsed_ms": envelope.get("elapsed_ms"),
                    "line_result_sha256": digest,
                    "expected_line_result_sha256": expected["line_result_sha256"],
                    "same_as_captured_response": digest == expected["line_result_sha256"],
                    "time": line.get("time"),
                    "time_uncertainties": [
                        u["id"] for u in line.get("uncertainties", [])
                        if str(u.get("id", "")).startswith("sem-time")
                    ],
                    "missing_fields": missing_fields(line),
                    "event_count": sum(len(m.get("events", [])) for m in line.get("measures", [])),
                    "line_result_json": text if index == len(items) - 1 else None,
                })
            return {
                "label": label,
                "port": port,
                "identity": identity,
                "ready_wait_s": round(ready_wait, 4),
                "stderr_bytes": stderr_path.stat().st_size,
                "requests": rows,
            }
        finally:
            proc.terminate()
            try:
                proc.wait(timeout=8)
            except subprocess.TimeoutExpired:
                proc.kill()
                proc.wait(timeout=5)


def main() -> None:
    history = sorted(
        (p.name.removesuffix(".request-meta.json"), p)
        for p in SIM.glob("*.request-meta.json")
        if int(p.name.split("-")[1][1:4]) <= 11
    )
    assert len(history) == 50, len(history)
    baseline = run_case(
        "isolated-actual-p012-s01", 19158,
        [(ACT, "023-p012-s01")],
    )
    controlled = run_case(
        "sim-history-50-then-actual-p012-s01", 19159,
        [(SIM, prefix) for prefix, _ in history] + [(ACT, "023-p012-s01")],
    )
    base_last = baseline["requests"][-1]
    ctrl_last = controlled["requests"][-1]
    history_rows = controlled["requests"][:-1]
    summary = {
        "schema": "d053.slice151.p13-context-replay/1.0",
        "diagnostic_only": True,
        "note": "Runs are separated by fresh local-host processes. The final request is the exact captured real iPad p012-s01; only the preceding in-process history differs.",
        "history_count": len(history_rows),
        "history_all_match_r204": all(r["same_as_captured_response"] for r in history_rows),
        "history_last": {k: history_rows[-1].get(k) for k in (
            "prefix", "line_result_sha256", "time", "time_uncertainties", "same_as_captured_response")},
        "baseline_isolated": {
            "same_as_real_ipad_capture": base_last["same_as_captured_response"],
            "time": base_last["time"],
            "time_uncertainties": base_last["time_uncertainties"],
            "missing_fields": base_last["missing_fields"],
            "event_count": base_last["event_count"],
            "line_result_sha256": base_last["line_result_sha256"],
        },
        "controlled_after_50_simulator_history": {
            "same_as_real_ipad_capture": ctrl_last["same_as_captured_response"],
            "time": ctrl_last["time"],
            "time_uncertainties": ctrl_last["time_uncertainties"],
            "missing_fields": ctrl_last["missing_fields"],
            "event_count": ctrl_last["event_count"],
            "line_result_sha256": ctrl_last["line_result_sha256"],
        },
        "comparison": {
            "isolated_reproduces_real_failure": (
                base_last["same_as_captured_response"]
                and bool(base_last["missing_fields"]["duration"])
            ),
            "same_actual_request_changed_by_history": (
                ctrl_last["line_result_sha256"] != base_last["line_result_sha256"]
            ),
            "controlled_has_no_missing_rhythm": not any(
                ctrl_last["missing_fields"].values()
            ),
            "baseline_fell_back_to_4_4": base_last["time"] == {"beats": 4, "beat_type": 4},
            "controlled_inherited_2_4": ctrl_last["time"] == {"beats": 2, "beat_type": 4},
            "history_all_match_r204": all(r["same_as_captured_response"] for r in history_rows),
        },
        "baseline_run": baseline,
        "controlled_run": controlled,
        "product_changed": False,
        "acceptance_claimed": False,
    }
    assert all(summary["comparison"].values()), summary["comparison"]
    path = OUTDIR / "summary.json"
    path.write_text(json.dumps(summary, ensure_ascii=False, indent=2) + "\n")
    print(json.dumps({
        "output": str(path),
        "sha256": hashlib.sha256(path.read_bytes()).hexdigest(),
        "history_count": summary["history_count"],
        "history_all_match_r204": summary["history_all_match_r204"],
        "baseline_isolated": summary["baseline_isolated"],
        "controlled_after_50_simulator_history": summary["controlled_after_50_simulator_history"],
        "comparison": summary["comparison"],
    }, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
