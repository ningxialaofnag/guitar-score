#!/usr/bin/env python3
"""契约 schema 的机器校验 —— 只用 Python 标准库，不需要 jsonschema 包。

用法：
    python3 contracts/validate_schemas.py

检查项：
1. 每个 schema 是合法 JSON 对象，`$schema` 是 draft 2020-12；
2. 每个 schema 文件顶层带 semver 形式的 `version`；
3. 所有相对 `$ref` 指向的文件存在；
4. 所有对象默认 `additionalProperties: false`（根对象与 `$defs` 递归检查）；
5. 契约结构哨兵：
   - event 同时有 tie 与 slur_ids，且不是同一个 key（F-03）；
   - layout-result 的 system_layout 有 event_x 与 linear_index_span（F-04）；
   - fingering-result 的 cost_breakdown 有七个固定键；
   - practice-report 有 confidence/tier/error_type。

退出码 0 = 全部通过；1 = 有失败项（打印到 stderr）。
"""

from __future__ import annotations

import json
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent / "schema"
DRAFT = "https://json-schema.org/draft/2020-12/schema"
SEMVER = re.compile(r"^\d+\.\d+\.\d+$")
failures: list[str] = []


def fail(msg: str) -> None:
    failures.append(msg)


def load_all() -> dict[str, dict]:
    docs: dict[str, dict] = {}
    for path in sorted(ROOT.glob("*.json")):
        try:
            docs[path.name] = json.loads(path.read_text(encoding="utf-8"))
        except Exception as exc:  # noqa: BLE001 - 报告原始错误即可
            fail(f"{path.name}: 不是合法 JSON: {exc}")
    return docs


def check_top_level(name: str, doc: dict) -> None:
    if doc.get("$schema") != DRAFT:
        fail(f"{name}: $schema 必须是 {DRAFT}")
    version = doc.get("version")
    if not isinstance(version, str) or not SEMVER.match(version):
        fail(f"{name}: 顶层 version 必须是 semver 字符串，实际 {version!r}")
    if not doc.get("$id"):
        fail(f"{name}: 缺少 $id")
    if doc.get("type") != "object":
        fail(f"{name}: 根类型必须是 object")


def walk(node, name: str, path: str = "$") -> None:
    if isinstance(node, dict):
        if node.get("type") == "object" and "properties" in node:
            if node.get("additionalProperties") is not False:
                fail(f"{name}: {path} 对象未设置 additionalProperties:false")
        ref = node.get("$ref")
        if isinstance(ref, str) and not ref.startswith(("http://", "https://", "#")):
            target = ref.split("#", 1)[0]
            if not (ROOT / target).is_file():
                fail(f"{name}: {path} 的 $ref 指向不存在的文件 {target}")
        for key, value in node.items():
            walk(value, name, f"{path}.{key}")
    elif isinstance(node, list):
        for index, value in enumerate(node):
            walk(value, name, f"{path}[{index}]")


def check_sentinels(docs: dict[str, dict]) -> None:
    event = docs.get("event.schema.json", {})
    props = event.get("properties", {})
    if "tie" not in props or "slur_ids" not in props:
        fail("event.schema.json: 必须同时有 tie 与 slur_ids 两个独立字段（F-03）")
    required_event = set(event.get("required", []))
    for key in ("tie", "slur_ids"):
        if key not in required_event:
            fail(f"event.schema.json: {key} 必须在 required 里")

    layout = docs.get("layout-result.schema.json", {})
    system = layout.get("$defs", {}).get("system_layout", {})
    system_props = system.get("properties", {})
    for key in ("event_x", "linear_index_span", "measure_span"):
        if key not in system_props:
            fail(f"layout-result.schema.json: system_layout 缺少 {key}")

    fingering = docs.get("fingering-result.schema.json", {})
    cost = fingering.get("$defs", {}).get("cost_breakdown", {})
    cost_props = set(cost.get("properties", {}))
    expected = {"move", "stretch", "hold", "melody", "righthand", "barre", "position"}
    if not expected.issubset(cost_props):
        fail(f"fingering-result.schema.json: cost_breakdown 缺键 {sorted(expected - cost_props)}")

    practice = docs.get("practice-report.schema.json", {})
    judgement = practice.get("$defs", {}).get("note_judgement", {})
    judgement_props = set(judgement.get("properties", {}))
    for key in ("confidence", "tier", "error_type", "judgement"):
        if key not in judgement_props:
            fail(f"practice-report.schema.json: note_judgement 缺字段 {key}")


def main() -> int:
    if not ROOT.is_dir():
        fail(f"目录不存在: {ROOT}")
    docs = load_all()
    if not docs:
        fail("没有找到任何 schema")
    for name, doc in docs.items():
        check_top_level(name, doc)
        walk(doc, name)
        # 根对象的必填字段必须非空
        if not doc.get("required"):
            fail(f"{name}: 根对象 required 为空")
    check_sentinels(docs)

    if failures:
        print("契约校验失败：", file=sys.stderr)
        for item in failures:
            print(f"  ✗ {item}", file=sys.stderr)
        return 1
    print(f"契约校验通过：{len(docs)} 个 schema（draft 2020-12，全部 $ref 可解析，F-03/F-04 哨兵存在）")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
