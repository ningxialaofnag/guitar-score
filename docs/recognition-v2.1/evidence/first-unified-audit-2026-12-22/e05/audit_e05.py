#!/usr/bin/env python3
"""E-05 只读审计：生产识别入口、替换残词与封存包可见提示。

只读取当前生产源集和 M5 封存 App 可执行文件，不写产品、不执行 App、
不请求模型或网络。输出确定性 JSON 到 stdout，供主会话保存和复核。
"""
from __future__ import annotations

import hashlib
import json
import plistlib
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[5]
APP = ROOT / "ios/build/GuitarScore-debug.app"
SOURCE_SETS = ["commonMain", "iosMain", "androidMain", "jvmMain"]
EXPECTED_BINARY_SHA = "789b37bb535d072fa297db06c0c6930a6c89eecd4ae065100ecf32523c40668f"

LEGACY_IDENTIFIERS = [
    "recognizeWithLlm",
    "LlmOmrAdapter",
    "LlmRecognitionEngine",
    "ModelProviderScreen",
    "llm-provider.json",
    "GUITAR_SCORE_LLM_CONFIG",
    "--model-config",
    "识别模型与 API Key",
]

OLD_MODEL_VISIBLE = [
    "DeepSeek Flash · 识谱模型",
    "本应用默认通过 DeepSeek API 调用多模态模型 DeepSeek-V4.1-Flash",
    "也可在设置中接入其他兼容模型",
    "DeepSeek 模型许可",
]
OLD_RECOGNITION_WORDING = [
    "旧识别队列任务已移除",
    "旧识别不会兜底",
]
NEW_RUNTIME_MARKERS = [
    "新识别：已验证本地检测器",
    "新识别：本地检测器读取第 ",
    "新识别：校正、裁切、分行",
    "copisteria/copista-28m+v12-geometry",
    "no-llm-prompt/v2.3-v12-s1-adapter",
]


def rel(path: Path) -> str:
    return path.relative_to(ROOT).as_posix()


def occurrences(files: list[Path], needle: str) -> list[dict]:
    out = []
    for path in files:
        for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
            if needle in line:
                out.append({"path": rel(path), "line": number, "text": line.strip()[:320]})
    return out


def matches(files: list[Path], pattern: str) -> list[dict]:
    regexp = re.compile(pattern)
    out = []
    for path in files:
        for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
            for match in regexp.finditer(line):
                out.append({
                    "path": rel(path),
                    "line": number,
                    "match": match.group(0),
                    "text": line.strip()[:260],
                })
    return out


def byte_count(blob: bytes, text: str, encoding: str) -> dict:
    needle = text.encode(encoding)
    count = blob.count(needle)
    return {
        "count": count,
        "first_offset": blob.find(needle) if count else None,
    }


def main() -> int:
    source_dirs = [ROOT / "ios/app/src" / s for s in SOURCE_SETS]
    files = sorted(
        p for d in source_dirs for p in d.rglob("*.kt")
        if p.is_file()
    )
    blob = (APP / "GuitarScore").read_bytes()
    with (APP / "Info.plist").open("rb") as handle:
        info = plistlib.load(handle)
    binary_sha = hashlib.sha256(blob).hexdigest()
    identity = "copisteria/copista-28m+v12-geometry"

    legacy_source = {term: occurrences(files, term) for term in LEGACY_IDENTIFIERS}
    all_entry_calls = matches(files, r"recognizePickedFile\(")
    runtime_calls = matches(files, r"NewRecognitionRuntime\.recognize\(")
    runtime_installs = matches(files, r"NewRecognitionRuntime\.install\(")
    engine_impls = []
    for path in files:
        for impl in re.finditer(
            r"class\s+(\w+)\s*\(.*?\)\s*:\s*NewRecognitionEngine\b",
            path.read_text(encoding="utf-8"),
            re.S,
        ):
            line = path.read_text(encoding="utf-8")[: impl.start()].count("\n") + 1
            engine_impls.append({"path": rel(path), "line": line, "match": impl.group(0)})
    engine_inits = matches(files, r"V21NewRecognitionEngine\(\)")
    host_config = occurrences(files, "GUITAR_SCORE_RECOGNITION_HOST")

    dead_transport_path = ROOT / (
        "ios/app/src/commonMain/kotlin/com/guitarscore/app/recognition/v21/"
        "RecognitionModelHttpTransport.kt"
    )
    other_sources = [p for p in files if p != dead_transport_path]
    dead_transport_refs = occurrences(other_sources, "RecognitionModelHttpTransport")

    stale_source = occurrences(files, "DeepSeek")
    wording_source = {term: occurrences(files, term) for term in OLD_RECOGNITION_WORDING}

    source_entries_without_decl = [
        m for m in all_entry_calls if "fun recognizePickedFile(" not in m["text"]
    ]
    wiring_ok = (
        not any(legacy_source.values())
        and len(all_entry_calls) == 3
        and len(source_entries_without_decl) == 2
        and len(runtime_calls) == 1
        and not runtime_installs
        and len(engine_impls) == 1
        and len(engine_inits) == 1
        and dead_transport_refs == []
    )

    bundle_marker = {
        "legacy_entry_identifiers": {
            term: {
                "utf8": byte_count(blob, term, "utf-8"),
                "utf16le": byte_count(blob, term, "utf-16le"),
            }
            for term in LEGACY_IDENTIFIERS
        },
        "old_model_visible": {
            term: byte_count(blob, term, "utf-16le") for term in OLD_MODEL_VISIBLE
        },
        "old_recognition_wording": {
            term: byte_count(blob, term, "utf-16le") for term in OLD_RECOGNITION_WORDING
        },
        "new_runtime_markers": {
            term: byte_count(blob, term, "utf-16le") for term in NEW_RUNTIME_MARKERS
        },
    }
    legacy_bundle_clear = all(
        counts[enc]["count"] == 0
        for counts in bundle_marker["legacy_entry_identifiers"].values()
        for enc in ("utf8", "utf16le")
    )
    new_markers_present = all(
        counts["count"] > 0 for counts in bundle_marker["new_runtime_markers"].values()
    )
    stale_model_visible = any(
        counts["count"] > 0 for counts in bundle_marker["old_model_visible"].values()
    )
    old_wording_visible = any(
        counts["count"] > 0 for counts in bundle_marker["old_recognition_wording"].values()
    )

    findings = []
    if stale_model_visible and stale_source:
        findings.append({
            "id": "D-103",
            "relation": "existing_from_AP19_reproduced_in_M5_bundle_scan",
            "summary": "关于与许可仍宣称已退出的 DeepSeek Flash 云端模型及可接其他兼容模型。",
        })
    if old_wording_visible and wording_source["旧识别队列任务已移除"]:
        findings.append({
            "id": "D-105",
            "relation": "new_in_E05",
            "summary": "新识别任务失败后整理同一原谱，保存回执仍写旧识别队列任务已移除；失败说明也写旧识别不会兜底。",
        })

    result = {
        "schema": "guitar-score-first-unified-audit/e05/1",
        "plan": "docs/recognition-v2.1/FIRST-UNIFIED-AUDIT.md E-05",
        "phase": "第一次统一审计（只读）",
        "scope": {
            "production_source_sets": SOURCE_SETS,
            "production_kotlin_files": len(files),
            "app": rel(APP),
            "bundle_version": f"{info['CFBundleShortVersionString']} ({info['CFBundleVersion']})",
            "executable": rel(APP / info["CFBundleExecutable"]),
            "executable_bytes": len(blob),
            "executable_sha256": binary_sha,
            "expected_m5_binary_sha256": EXPECTED_BINARY_SHA,
            "matches_m5_sealed_binary": binary_sha == EXPECTED_BINARY_SHA,
        },
        "source_invariants": {
            "legacy_identifier_occurrences": legacy_source,
            "legacy_identifier_clear": not any(legacy_source.values()),
            "recognition_entry_occurrences_including_declaration": all_entry_calls,
            "recognition_entry_call_count_excluding_declaration": len(source_entries_without_decl),
            "new_runtime_call_occurrences": runtime_calls,
            "new_runtime_install_occurrences_in_production": runtime_installs,
            "new_engine_implementation_occurrences": engine_impls,
            "new_engine_default_init_occurrences": engine_inits,
            "host_override_env_occurrences": host_config,
            "only_recognition_entry_funnels_into_new_runtime": wiring_ok,
        },
        "non_entry_dead_code_boundary": {
            "path": rel(dead_transport_path),
            "other_production_references": dead_transport_refs,
            "executable_marker": {
                "utf8": byte_count(blob, "RecognitionModelHttpTransport", "utf-8"),
                "utf16le": byte_count(blob, "RecognitionModelHttpTransport", "utf-16le"),
            },
            "note": "该历史实验传输只在自身声明，未被产品入口实例化；不把未调用类当作旧识别调用、配置入口或兜底。",
        },
        "bundle_scan": bundle_marker,
        "checks": {
            "new_runtime_is_only_wired_entry": wiring_ok,
            "legacy_entry_or_config_symbols_absent_from_bundle": legacy_bundle_clear,
            "new_local_detector_identity_visible_in_bundle": new_markers_present,
            "visible_copy_clean": not stale_model_visible and not old_wording_visible,
        },
        "old_model_visible": stale_model_visible,
        "old_recognition_wording_visible": old_wording_visible,
        "findings": findings,
        "conclusion": (
            "pass"
            if wiring_ok and legacy_bundle_clear and new_markers_present
            and not (stale_model_visible or old_wording_visible)
            else "partial_pass"
            if wiring_ok and legacy_bundle_clear and new_markers_present
            else "review"
        ),
        "conclusion_zh": (
            "部分通过：入口接线与新本地运行时干净；包内仍有既有 D-103 旧模型文案和 E-05 新登记 D-105 旧识别措辞。"
            if (wiring_ok and legacy_bundle_clear and (stale_model_visible or old_wording_visible))
            else "通过或需重查"
        ),
    }
    print(json.dumps(result, ensure_ascii=False, indent=2, sort_keys=False))
    return 0 if wiring_ok and legacy_bundle_clear and new_markers_present else 1


if __name__ == "__main__":
    sys.exit(main())
