"""Re-render the already-frozen D-037 crop without smoothing, for fresh blind review.

Read-only with respect to source evidence; writes only into this directory.
Uses the same p05 system-04 image and crop rectangles as r11. No prediction,
truth, annotation or threshold fitting is involved; the binary preview is only
a review aid at an explicitly recorded 190 grayscale threshold.
"""

from __future__ import annotations

import hashlib
import json
from pathlib import Path

import cv2
import numpy as np


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[5]
SYSTEM = (
    ROOT
    / "docs/quality/evidence/R213/runs/p05/preprocess/p05-system-04.png"
)
EXPECTED_SYSTEM_SHA256 = (
    "7895644b57b94f5399391f13b9359fe4da21488b3f92d4d27b0b8b391a2ea84f"
)
SYSTEM_RECT = (60, 80, 1369, 664)
DETAIL_RECT_IN_MEASURE = (260, 190, 620, 360)
ZOOM = 4
BINARY_THRESHOLD = 190


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main() -> None:
    actual = sha256(SYSTEM)
    if actual != EXPECTED_SYSTEM_SHA256:
        raise SystemExit(f"unexpected system image: {actual}")
    image = cv2.imread(str(SYSTEM), cv2.IMREAD_GRAYSCALE)
    if image is None:
        raise SystemExit(f"cannot read {SYSTEM}")
    left, top, right, bottom = SYSTEM_RECT
    measure = image[top:bottom, left:right]
    left, top, right, bottom = DETAIL_RECT_IN_MEASURE
    native = measure[top:bottom, left:right]
    if tuple(native.shape) != (170, 360):
        raise AssertionError(native.shape)

    nearest = cv2.resize(
        native, None, fx=ZOOM, fy=ZOOM, interpolation=cv2.INTER_NEAREST
    )
    binary = (native >= BINARY_THRESHOLD).astype(np.uint8) * 255
    binary = cv2.resize(
        binary, None, fx=ZOOM, fy=ZOOM, interpolation=cv2.INTER_NEAREST
    )
    outputs = {
        "native-nearest-4x.png": nearest,
        "native-binary-190-4x.png": binary,
    }
    metadata = {
        "source_system": str(SYSTEM.relative_to(ROOT)),
        "source_system_sha256": actual,
        "system_rect_in_image": list(SYSTEM_RECT),
        "measure_crop_shape": list(measure.shape),
        "detail_rect_in_measure": list(DETAIL_RECT_IN_MEASURE),
        "native_crop_shape": list(native.shape),
        "zoom": ZOOM,
        "interpolation": "INTER_NEAREST (no smoothing)",
        "binary_threshold": BINARY_THRESHOLD,
        "files": {},
    }
    for name, array in outputs.items():
        path = HERE / name
        if not cv2.imwrite(str(path), array):
            raise SystemExit(f"write failed: {path}")
        metadata["files"][name] = {
            "bytes": path.stat().st_size,
            "shape": list(array.shape),
            "sha256": sha256(path),
        }
    (HERE / "native-previews-meta.json").write_text(
        json.dumps(metadata, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    print(json.dumps(metadata, ensure_ascii=False, sort_keys=True))


if __name__ == "__main__":
    main()
