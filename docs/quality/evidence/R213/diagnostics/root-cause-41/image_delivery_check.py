#!/usr/bin/env python3
"""记录本机交付给模型的实际图像字节/尺寸，排除“本地缩图/漏图”的猜测。只读。"""
from __future__ import annotations

import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
P01 = HERE.parents[1] / "runs" / "p01"


def main() -> None:
    pre = json.loads((P01 / "preprocess.json").read_text())
    calls = json.loads((P01 / "calls.json").read_text())
    systems = []
    for s in pre["systems"]:
        n = s["index"]
        full = P01 / "model-inputs" / f"s{n:02d}-full.jpg"
        left = P01 / "model-inputs" / f"s{n:02d}-left.jpg"
        right = P01 / "model-inputs" / f"s{n:02d}-right.jpg"
        sha = hashlib.sha256(full.read_bytes()).hexdigest()
        systems.append({"system": n, "full_bytes": full.stat().st_size, "left_bytes": left.stat().st_size,
                        "right_bytes": right.stat().st_size, "full_sha256": sha,
                        "matches_preprocess_jpeg_sha256": sha == s["jpeg_sha256"],
                        "declared_width_height": [s["width"], s["height"]]})
    crops = sorted((P01 / "crops").glob("*.jpg"))
    out = {
        "local_encoder": {
            "page_dpi": 600,
            "page_input": "4960x7016 px（原始 input-raw.png）",
            "system_images": "每系统 3 张：4100×系统高 的 full，与 2378×系统高 的 left/right；无本地 resize",
            "jpeg_quality_param": 0.95,
            "crop_padding_px": 12,
            "crop_source": "模型返回的 measure bbox，归一化后乘 system 图宽高，只加 12px padding；程序未验证 bbox 是否完整",
        },
        "systems": systems,
        "crop_count": len(crops),
        "crop_files": [{"name": p.name, "bytes": p.stat().st_size} for p in crops],
        "calls_with_images": {
            "initial": sorted({len(c["image_ids"]) for c in calls if c["stage"] == "initial"}),
            "blind": sorted({len(c["image_ids"]) for c in calls if c["stage"] == "blind"}),
            "calibrate": sorted({len(c["image_ids"]) for c in calls if c["stage"] == "calibrate"}),
            "final_or_verify": sorted({len(c["image_ids"]) for c in calls if c["stage"] in {"final_audit", "verify"}}),
        },
        "initial_usage_observed": [
            {"call": i, "input_tokens": c["usage"].get("input_tokens"), "cache_read_tokens": c["usage"].get("cache_read_tokens"),
             "image_count": len(c["image_ids"])}
            for i, c in enumerate(calls) if c["stage"] == "initial"
        ],
        "limitations": [
            "calls.json 记录图像 id/尺寸文本与 usage，不保存服务端解码后的像素。服务端是否缩放无法从这里直接观测。",
            "因此不能把模型的“压缩图”措辞当成已证实本地缩图；没有证据表明本地丢图或缩小。",
            "裁块来自模型自己的近似 bbox；个别裁块可见切边（例如 s02-m07 左缘切入 XII 和弦）；裁块不作为唯一图像，完整 full/left/right 始终同时发送。",
        ],
    }
    (HERE / "image-delivery.json").write_text(json.dumps(out, ensure_ascii=False, indent=2) + "\n")
    print(json.dumps({"systems": systems[:1], "crop_count": len(crops), "dimensions_unique": out["calls_with_images"]}, ensure_ascii=False))


if __name__ == "__main__":
    main()
