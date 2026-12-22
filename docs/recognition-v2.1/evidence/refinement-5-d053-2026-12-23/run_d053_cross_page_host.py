#!/usr/bin/env python3
"""Drive real S1 pages through the persistent local-recognition host in page order.

This is a measurement harness, not a recognizer and not an acceptance gate.  It
starts the rebuilt `recognition-cli local-host` (one worker process), sends the
original unmodified S1 manifests/crops in physical page/system order, and saves
the returned strict LineResult JSON strings byte-for-byte with their SHA-256.
"""
from __future__ import annotations

import argparse
import base64
import hashlib
import json
from pathlib import Path
import subprocess
import time
import urllib.error
import urllib.request


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--cli", type=Path, required=True)
    parser.add_argument("--lock", type=Path, required=True)
    parser.add_argument("--worker", type=Path, required=True)
    parser.add_argument("--worker-script", type=Path, required=True)
    parser.add_argument("--s1-dir", type=Path, required=True)
    parser.add_argument("--manifest", type=Path, action="append", required=True)
    parser.add_argument("--out-dir", type=Path, required=True)
    parser.add_argument("--artifact-prefix", default="ordered-host")
    parser.add_argument("--log-dir", type=Path, required=True)
    parser.add_argument("--timeout-ms", type=int, default=300000)
    args = parser.parse_args()
    args.out_dir.mkdir(parents=True, exist_ok=True)
    args.log_dir.mkdir(parents=True, exist_ok=True)

    stdout_log = args.log_dir / "host-sequence.stdout"
    stderr_log = args.log_dir / "host-sequence.stderr"
    stderr_handle = stderr_log.open("wb")
    proc = subprocess.Popen(
        [
            str(args.cli), "local-host",
            "--lock", str(args.lock),
            "--worker", str(args.worker),
            "--worker-arg", str(args.worker_script),
            "--port", "0",
            "--timeout-ms", str(args.timeout_ms),
        ],
        stdout=subprocess.PIPE, stderr=stderr_handle,
    )
    started = time.monotonic()
    rows = []
    try:
        assert proc.stdout is not None
        first_line = proc.stdout.readline()
        if not first_line:
            raise RuntimeError("local-host exited before announcing its port")
        startup = json.loads(first_line.decode("utf-8"))
        base = f"http://127.0.0.1:{int(startup['port'])}"
        with urllib.request.urlopen(base + "/v1/identity", timeout=30) as response:
            identity = json.loads(response.read().decode("utf-8"))
        stdout_log.write_bytes(first_line)
        for manifest_path in args.manifest:
            manifest_text = manifest_path.read_text(encoding="utf-8")
            manifest = json.loads(manifest_text)
            page_id = manifest["page_id"]
            for system in sorted(manifest["systems"], key=lambda item: item["order"]):
                system_id = system["system_id"]
                crop = (args.s1_dir / system["crop_ref"]).read_bytes()
                body = json.dumps({
                    "protocol_version": "local-recognition-host/1.0",
                    "manifest_json": manifest_text,
                    "system_id": system_id,
                    "crop_png_base64": base64.b64encode(crop).decode("ascii"),
                }, ensure_ascii=False, separators=(",", ":")).encode("utf-8")
                request = urllib.request.Request(
                    base + "/v1/recognize-system", data=body,
                    headers={"content-type": "application/json", "accept": "application/json"},
                )
                try:
                    with urllib.request.urlopen(request, timeout=args.timeout_ms / 1000) as response:
                        payload = json.loads(response.read().decode("utf-8"))
                except urllib.error.HTTPError as error:
                    detail = error.read().decode("utf-8", "replace")
                    raise RuntimeError(f"{system_id}: HTTP {error.code} {detail}") from error
                if payload["identity"] != identity:
                    raise RuntimeError(f"{system_id}: host identity mismatch")
                line_json = payload["line_result_json"]
                line_bytes = line_json.encode("utf-8")
                if sha256_bytes(line_bytes) != payload["line_result_sha256"]:
                    raise RuntimeError(f"{system_id}: line_result SHA mismatch")
                parsed = json.loads(line_json)
                if parsed["system_id"] != system_id:
                    raise RuntimeError(f"{system_id}: result system_id mismatch")
                if parsed["crop_sha256"] != system["crop_sha256"]:
                    raise RuntimeError(f"{system_id}: result crop SHA mismatch")
                page_dir = args.out_dir / args.artifact_prefix / f"r160-{page_id}"
                page_dir.mkdir(parents=True, exist_ok=True)
                (page_dir / f"{system_id}.json").write_bytes(line_bytes)
                rows.append({
                    "system_id": system_id,
                    "events": sum(len(m["events"]) for m in parsed["measures"]),
                    "measures": len(parsed["measures"]),
                    "uncertainties": len(parsed["uncertainties"]),
                    "result_sha256": payload["line_result_sha256"],
                })
        summary = {
            "protocol_version": identity["protocol_version"],
            "model_id": identity["model_id"],
            "model_version": identity["model_version"],
            "prompt_version": identity["prompt_version"],
            "source_sha256": identity["source_sha256"],
            "weights_sha256": identity["weights_sha256"],
            "params_hash": identity["params_hash"],
            "device": identity["device"],
            "systems_recognized": len(rows),
            "elapsed_ms": round((time.monotonic() - started) * 1000.0, 3),
            "systems": rows,
        }
        (args.out_dir / args.artifact_prefix / "summary.json").write_text(
            json.dumps(summary, ensure_ascii=False, indent=2) + "\n", encoding="utf-8",
        )
        print(json.dumps({
            "systems_recognized": len(rows),
            "source_sha256": identity["source_sha256"],
            "elapsed_ms": summary["elapsed_ms"],
        }, ensure_ascii=False))
    finally:
        proc.terminate()
        try:
            remaining, _ = proc.communicate(timeout=10)
        except subprocess.TimeoutExpired:
            proc.kill()
            remaining, _ = proc.communicate()
        if remaining:
            with stdout_log.open("ab") as handle:
                handle.write(remaining)
        stderr_handle.close()


if __name__ == "__main__":
    main()
