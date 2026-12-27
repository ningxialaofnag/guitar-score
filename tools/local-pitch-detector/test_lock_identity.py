#!/usr/bin/env python3
"""Regression: the committed lock and App pin must match the real worker.

The identity is measured in a fresh real worker process, not by comparing the
lock and App constant only to each other. Any change to the locked detector
source/weights/runtime must therefore refresh both pins or fail these tests.
"""
from __future__ import annotations

import json
import re
import subprocess
import sys
import unittest
from pathlib import Path


HERE = Path(__file__).resolve().parent
REPO = HERE.parents[1]
APP_HOST = (
    REPO
    / "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/"
    "LocalRecognitionHost.kt"
)


def measure_real_worker_identity() -> dict:
    proc = subprocess.run(
        [sys.executable, str(HERE / "worker.py"), "--print-identity"],
        cwd=REPO,
        capture_output=True,
        text=True,
        timeout=180,
        check=False,
    )
    if proc.returncode != 0:
        raise AssertionError(
            "无法实测真实 worker 身份；请用带 Copisteria 运行时的 venv Python 运行。"
            f"\nexit={proc.returncode}\nstdout={proc.stdout}\nstderr={proc.stderr}"
        )
    try:
        identity = json.loads(proc.stdout)
    except json.JSONDecodeError as exc:
        raise AssertionError(
            f"真实 worker 的 --print-identity 不是 JSON：{exc}\nstdout={proc.stdout}"
        ) from exc
    if not isinstance(identity, dict) or "error" in identity:
        raise AssertionError(f"真实 worker 没有返回身份：{identity!r}")
    return identity


class LockIdentityRegressionTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.real_identity = measure_real_worker_identity()

    def test_lock_file_is_exactly_the_identity_measured_from_real_worker(self):
        lock = json.loads((HERE / "lock.json").read_text(encoding="utf-8"))
        if lock != self.real_identity:
            diff = {
                key: {"lock": lock.get(key), "real_worker": self.real_identity.get(key)}
                for key in sorted(set(lock) | set(self.real_identity))
                if lock.get(key) != self.real_identity.get(key)
            }
            self.fail(
                "lock.json 与真实 worker 实测身份不一致；必须刷新 lock.json，"
                f"不能只让 lock/App 相互自洽：{json.dumps(diff, ensure_ascii=False, indent=2)}"
            )

    def test_app_verified_source_digest_matches_real_worker(self):
        source = APP_HOST.read_text(encoding="utf-8")
        pinned = re.findall(r'sourceSha256\s*=\s*"([0-9a-f]{64})"', source)
        self.assertEqual(
            1,
            len(pinned),
            f"期望 LocalRecognitionHost.kt 中有且仅有一个 sourceSha256 常量，实际 {pinned}",
        )
        self.assertEqual(
            self.real_identity["source_sha256"],
            pinned[0],
            "App 的 VERIFIED_LOCAL_DETECTOR_IDENTITY.sourceSha256 与真实 worker 不一致；"
            "真实握手会拒绝。",
        )


if __name__ == "__main__":
    unittest.main()
