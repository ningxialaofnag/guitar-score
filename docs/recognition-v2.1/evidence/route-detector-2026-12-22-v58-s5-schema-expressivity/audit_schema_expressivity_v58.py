#!/usr/bin/env python3
"""v58 read-only schema-expressivity audit for the 30 v57 S5 test intentions.

Each probe mutates a tiny synthetic object in memory only and validates it against the
frozen Score/Event schemas. These are NOT S5 test executions and no object is emitted
as a deliverable Score. Output is deterministic JSON; requires test-only jsonschema.
"""
from __future__ import annotations

import copy
import hashlib
import importlib.metadata
import json
from pathlib import Path

import jsonschema
from jsonschema import Draft202012Validator, FormatChecker
from referencing import Registry, Resource
from referencing.jsonschema import DRAFT202012

ROOT = Path(__file__).resolve().parents[4]
SCORE = ROOT / "contracts/schema/score.schema.json"
EVENT = ROOT / "contracts/schema/event.schema.json"
V57 = ROOT / "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v57-s5-explicit-context-proposal/explicit-context-proposal-v57.json"

score_schema = json.loads(SCORE.read_text(encoding="utf-8"))
event_schema = json.loads(EVENT.read_text(encoding="utf-8"))
registry = Registry().with_resources([
    (score_schema["$id"], Resource.from_contents(score_schema, default_specification=DRAFT202012)),
    (event_schema["$id"], Resource.from_contents(event_schema, default_specification=DRAFT202012)),
])
validator = Draft202012Validator(score_schema, registry=registry, format_checker=FormatChecker())
DATE_TIME_CHECKER_AVAILABLE = "date-time" in FormatChecker.checkers

# Minimal structurally-valid probe template. It is not an accepted product Score:
# no context provenance/assembly occurred and none of the proposed S5 gates ran.
EVENT_TEMPLATE = {
    "note_id": "probe-n1", "measure_index": 0, "voice_index": 0, "staff_index": 0,
    "onset_tick": 0, "duration_tick": 480, "pitch_midi": 60, "pitch_name": "C4",
    "step": "C", "alter": 0, "octave": 4, "accidental_display": None,
    "is_rest": False, "is_grace": False, "grace_steal_time": None, "chord_id": None,
    "tie": None, "slur_ids": [], "articulations": [], "ornaments": [],
    "techniques": None, "dynamics": None, "velocity": None, "stem_direction": None,
    "beam_group_id": None, "string_id": None, "fret": None, "left_finger": None,
    "right_finger": None, "fingering_confidence": None, "fingering_source": None,
    "review_status": None, "dots": None, "grace_type": None, "grace_slash": None,
}
TUNING_STRINGS = [
    (64, "E4"), (59, "B3"), (55, "G3"), (50, "D3"), (45, "A2"), (40, "E2"),
]
SCORE_TEMPLATE = {
    "version": "1.4.0", "score_id": "schema-probe-not-a-result", "score_revision": 1,
    "meta": {"title": None, "composer": None, "arranger": None, "copyright": None, "source_note": None},
    "source": {"provenance": "omr", "type": "image", "source_file_ref": None, "musicxml_version": None, "raw_assets": []},
    "tuning": {"version": "1.4.0", "tuning_id": "explicit-probe", "name": "explicit probe tuning",
               "strings": [{"string_id": i, "open_pitch_midi": m, "open_pitch_name": n, "open_string_label": f"s{i}"}
                           for i, (m, n) in enumerate(TUNING_STRINGS, 1)]},
    "capo": 0, "ticks_per_quarter": 480,
    "parts": [{"part_id": "p1", "name": "guitar", "instrument": "classical_guitar", "staff_count": 1}],
    "measures": [{"measure_index": 0, "number": "1", "start_tick": 0, "duration_ticks": 480,
                  "voices": [{"voice_index": 0, "part_id": "p1", "staff_index": 0,
                              "events": [EVENT_TEMPLATE]}]}],
    "playback_map": {"repeats": [], "voltas": [], "jumps": []}, "slurs": [],
    "tempo_map": [], "key_signatures": [], "time_signatures": [], "rehearsal_marks": [],
    "revision_history": [], "unparsed_nodes": [],
}


def event(s):
    return s["measures"][0]["voices"][0]["events"][0]


def add_valid_history(s):
    s["revision_history"] = [{"revision": 1, "timestamp_utc": "2026-12-22T00:00:00Z",
                              "actor": "host-probe", "change_kind": "new", "note": None}]


def add_asset(s, sha):
    s["source"]["raw_assets"] = [{"asset_id": "asset-1", "kind": "original", "file_ref": "probe://original",
                                  "sha256": sha, "width_px": 10, "height_px": 10}]


def add_unparsed(s, raw_fragment):
    s["unparsed_nodes"] = [{"node_id": "node-1", "parent_path": "/score", "order_index": 0,
                            "source_format": "image", "raw_fragment": raw_fragment, "reason": "unmapped probe"}]


def append_gap_measure(s):
    m = copy.deepcopy(s["measures"][0])
    m["measure_index"] = 2
    m["number"] = "3"
    m["start_tick"] = 960
    m["voices"][0]["events"][0]["measure_index"] = 2
    s["measures"].append(m)


def duplicate_event(s):
    s["measures"][0]["voices"][0]["events"].append(copy.deepcopy(event(s)))


# (probe id, v57 test id, mutation, expected schema-valid, role).
# role=schema_guard: schema rejects this structurally illegal shape.
# role=schema_blind_spot: schema accepts but future S5 must still reject/qualify it.
# role=valid_shape: schema accepts a proposed/neutral valid shape; no S5 acceptance implied.
PROBES = [
    ("P01-minimal-synthetic", "S5CTX-01", lambda s: None, True, "valid_shape"),

    ("P03-required-missing", "S5CTX-03", lambda s: s.pop("capo"), False, "schema_guard"),
    ("P03-meta-explicit-null", "S5CTX-03", lambda s: s["meta"].update({k: None for k in s["meta"]}), True, "valid_shape"),
    ("P03-harmonies-explicit-empty", "S5CTX-03", lambda s: s.update({"harmonies": []}), True, "valid_shape"),
    ("P03-harmonies-omitted", "S5CTX-03", lambda s: None, True, "valid_shape"),

    ("P04-other-semver", "S5CTX-04", lambda s: s.update({"version": "9.9.9"}), True, "schema_blind_spot"),
    ("P04-bad-semver", "S5CTX-04", lambda s: s.update({"version": "1.4"}), False, "schema_guard"),

    ("P05-id-missing", "S5CTX-05", lambda s: s.pop("score_id"), False, "schema_guard"),
    ("P05-id-empty", "S5CTX-05", lambda s: s.update({"score_id": ""}), False, "schema_guard"),
    ("P05-id-looks-like-page", "S5CTX-05", lambda s: s.update({"score_id": "p000"}), True, "schema_blind_spot"),

    ("P06-revision-missing", "S5CTX-06", lambda s: s.pop("score_revision"), False, "schema_guard"),
    ("P06-revision-zero", "S5CTX-06", lambda s: s.update({"score_revision": 0}), False, "schema_guard"),
    ("P06-revision-fraction", "S5CTX-06", lambda s: s.update({"score_revision": 1.5}), False, "schema_guard"),
    ("P06-revision-high-empty-history", "S5CTX-06", lambda s: s.update({"score_revision": 99}), True, "schema_blind_spot"),

    ("P07-meta-missing", "S5CTX-07", lambda s: s.pop("meta"), False, "schema_guard"),
    ("P07-meta-all-null", "S5CTX-07", lambda s: s["meta"].update({k: None for k in s["meta"]}), True, "valid_shape"),
    ("P07-title-arbitrary-string", "S5CTX-07", lambda s: s["meta"].update({"title": "OCR TITLE"}), True, "schema_blind_spot"),

    ("P08-provenance-import", "S5CTX-08", lambda s: s["source"].update({"provenance": "import"}), True, "schema_blind_spot"),
    ("P08-provenance-unknown", "S5CTX-08", lambda s: s["source"].update({"provenance": "scanner"}), False, "schema_guard"),
    ("P08-asset-valid-shape", "S5CTX-08", lambda s: add_asset(s, "a" * 64), True, "schema_blind_spot"),
    ("P08-asset-bad-hash", "S5CTX-08", lambda s: add_asset(s, "not-a-hash"), False, "schema_guard"),

    ("P09-tuning-missing", "S5CTX-09", lambda s: s.pop("tuning"), False, "schema_guard"),
    ("P09-tuning-five-strings", "S5CTX-09", lambda s: s["tuning"]["strings"].pop(), False, "schema_guard"),
    ("P09-tuning-unknown-id", "S5CTX-09", lambda s: s["tuning"].update({"tuning_id": "totally-unknown"}), True, "schema_blind_spot"),
    ("P09-tuning-duplicate-string-id", "S5CTX-09", lambda s: s["tuning"]["strings"][1].update({"string_id": 1}), True, "schema_blind_spot"),

    ("P10-capo-missing", "S5CTX-10", lambda s: s.pop("capo"), False, "schema_guard"),
    ("P10-capo-explicit-zero", "S5CTX-10", lambda s: s.update({"capo": 0}), True, "valid_shape"),
    ("P10-capo-negative", "S5CTX-10", lambda s: s.update({"capo": -1}), False, "schema_guard"),
    ("P10-capo-over-max", "S5CTX-10", lambda s: s.update({"capo": 25}), False, "schema_guard"),

    ("P11-tpq-missing", "S5CTX-11", lambda s: s.pop("ticks_per_quarter"), False, "schema_guard"),
    ("P11-tpq-under-min", "S5CTX-11", lambda s: s.update({"ticks_per_quarter": 23}), False, "schema_guard"),
    ("P11-tpq-over-max", "S5CTX-11", lambda s: s.update({"ticks_per_quarter": 3841}), False, "schema_guard"),
    ("P11-tpq-nonadvisory-in-range", "S5CTX-11", lambda s: s.update({"ticks_per_quarter": 481}), True, "valid_shape"),

    ("P12-parts-missing", "S5CTX-12", lambda s: s.pop("parts"), False, "schema_guard"),
    ("P12-parts-empty", "S5CTX-12", lambda s: s.update({"parts": []}), False, "schema_guard"),
    ("P12-parts-duplicate-id", "S5CTX-12", lambda s: s["parts"].append(copy.deepcopy(s["parts"][0])), True, "schema_blind_spot"),
    ("P12-voice-dangling-part", "S5CTX-12", lambda s: s["measures"][0]["voices"][0].update({"part_id": "missing"}), True, "schema_blind_spot"),

    ("P13-midi-128", "S5CTX-13", lambda s: event(s).update({"pitch_midi": 128}), False, "schema_guard"),
    ("P13-wrong-octave-in-range", "S5CTX-13", lambda s: event(s).update({"pitch_midi": 72}), True, "schema_blind_spot"),
    ("P13-name-disagrees-step", "S5CTX-13", lambda s: event(s).update({"pitch_name": "D4"}), True, "schema_blind_spot"),
    ("P13-null-pitch-nonrest", "S5CTX-13", lambda s: event(s).update({"pitch_midi": None}), False, "schema_guard"),

    ("P14-negative-duration", "S5CTX-14", lambda s: event(s).update({"duration_tick": -1}), False, "schema_guard"),
    ("P14-noninteger-duration", "S5CTX-14", lambda s: event(s).update({"duration_tick": 480.5}), False, "schema_guard"),
    ("P14-rounded-looking-integer", "S5CTX-14", lambda s: event(s).update({"duration_tick": 69}), True, "schema_blind_spot"),
    ("P14-grace-nonzero-duration", "S5CTX-14", lambda s: event(s).update({"is_grace": True, "grace_steal_time": 0.5, "duration_tick": 480}), False, "schema_guard"),
    ("P14-grace-zero-duration", "S5CTX-14", lambda s: event(s).update({"is_grace": True, "grace_steal_time": 0.5, "duration_tick": 0}), True, "valid_shape"),

    ("P15-first-measure-starts-999", "S5CTX-15", lambda s: s["measures"][0].update({"start_tick": 999}), True, "schema_blind_spot"),
    ("P15-negative-measure-duration", "S5CTX-15", lambda s: s["measures"][0].update({"duration_ticks": -1}), False, "schema_guard"),
    ("P15-zero-measure-duration", "S5CTX-15", lambda s: s["measures"][0].update({"duration_ticks": 0}), True, "valid_shape"),

    ("P16-history-missing-timestamp", "S5CTX-16", lambda s: (add_valid_history(s), s["revision_history"][0].pop("timestamp_utc")), False, "schema_guard"),
    ("P16-history-bad-timestamp", "S5CTX-16", lambda s: (add_valid_history(s), s["revision_history"][0].update({"timestamp_utc": "not-a-date"})), True, "schema_blind_spot"),
    ("P16-history-valid-entry", "S5CTX-16", add_valid_history, True, "valid_shape"),
    ("P16-history-empty", "S5CTX-16", lambda s: s.update({"revision_history": []}), True, "schema_blind_spot"),

    ("P17-duration-null", "S5CTX-17", lambda s: event(s).update({"duration_tick": None}), False, "schema_guard"),
    ("P17-onset-null", "S5CTX-17", lambda s: event(s).update({"onset_tick": None}), False, "schema_guard"),
    ("P17-voice-null", "S5CTX-17", lambda s: event(s).update({"voice_index": None}), False, "schema_guard"),
    ("P17-placeholder-shaped-zeros", "S5CTX-17", lambda s: event(s).update({"duration_tick": 0, "onset_tick": 0, "voice_index": 0, "staff_index": 0}), True, "schema_blind_spot"),

    ("P18-playback-explicit-empty", "S5CTX-18", lambda s: s.update({"playback_map": {"repeats": [], "voltas": [], "jumps": []}}), True, "schema_blind_spot"),
    ("P18-playback-missing", "S5CTX-18", lambda s: s.pop("playback_map"), False, "schema_guard"),

    ("P19-repeat-target-99", "S5CTX-19", lambda s: s["playback_map"]["repeats"].append({"from_measure_index": 0, "to_measure_index": 99, "times": 2}), True, "schema_blind_spot"),
    ("P19-repeat-times-one", "S5CTX-19", lambda s: s["playback_map"]["repeats"].append({"from_measure_index": 0, "to_measure_index": 0, "times": 1}), False, "schema_guard"),

    ("P20-slur-dangling-from", "S5CTX-20", lambda s: s["slurs"].append({"slur_id": "sl1", "from_note_id": "missing", "to_note_id": "probe-n1", "kind": "legato"}), True, "schema_blind_spot"),
    ("P20-slur-id-unresolved", "S5CTX-20", lambda s: event(s).update({"slur_ids": ["no-such-slur"]}), True, "schema_blind_spot"),
    ("P20-hammer-target-has-right-finger", "S5CTX-20", lambda s: (event(s).update({"slur_ids": ["sl1"], "right_finger": "i"}), s["slurs"].append({"slur_id": "sl1", "from_note_id": "probe-n1", "to_note_id": "probe-n1", "kind": "hammer_on"})), True, "schema_blind_spot"),
    ("P20-duplicate-slur-ids", "S5CTX-20", lambda s: event(s).update({"slur_ids": ["x", "x"]}), False, "schema_guard"),

    ("P21-time-on-missing-measure", "S5CTX-21", lambda s: s["time_signatures"].append({"measure_index": 99, "beats": 4, "beat_type": 4}), True, "schema_blind_spot"),
    ("P21-invalid-beat-type", "S5CTX-21", lambda s: s["time_signatures"].append({"measure_index": 0, "beats": 4, "beat_type": 3}), False, "schema_guard"),
    ("P21-key-fifths-8", "S5CTX-21", lambda s: s["key_signatures"].append({"measure_index": 0, "fifths": 8, "mode": "major"}), False, "schema_guard"),
    ("P21-default-looking-44", "S5CTX-21", lambda s: s["time_signatures"].append({"measure_index": 0, "beats": 4, "beat_type": 4}), True, "schema_blind_spot"),

    ("P22-tempo-on-missing-measure", "S5CTX-22", lambda s: s["tempo_map"].append({"measure_index": 99, "tick_in_measure": 0, "bpm": 120.0, "text": None}), True, "schema_blind_spot"),
    ("P22-tempo-zero-bpm", "S5CTX-22", lambda s: s["tempo_map"].append({"measure_index": 0, "tick_in_measure": 0, "bpm": 0, "text": None}), False, "schema_guard"),
    ("P22-rehearsal-empty-text", "S5CTX-22", lambda s: s["rehearsal_marks"].append({"measure_index": 0, "text": ""}), False, "schema_guard"),
    ("P22-all-mark-collections-empty", "S5CTX-22", lambda s: (s["tempo_map"].clear(), s["rehearsal_marks"].clear()), True, "schema_blind_spot"),

    ("P23-unparsed-complete-shape", "S5CTX-23", lambda s: add_unparsed(s, "original image fragment"), True, "valid_shape"),
    ("P23-unparsed-missing-raw", "S5CTX-23", lambda s: (add_unparsed(s, "x"), s["unparsed_nodes"][0].pop("raw_fragment")), False, "schema_guard"),
    ("P23-unparsed-empty-raw", "S5CTX-23", lambda s: add_unparsed(s, ""), True, "schema_blind_spot"),

    ("P24-duplicate-note-id", "S5CTX-24", duplicate_event, True, "schema_blind_spot"),

    ("P25-pending-review-status-accepted", "S5CTX-25", lambda s: event(s).update({"review_status": "pending"}), True, "schema_blind_spot"),
    ("P25-pending-array-not-in-score", "S5CTX-25", lambda s: s.update({"pending_items": [{"id": "p0"}]}), False, "schema_guard"),

    ("P26-measure-index-gap", "S5CTX-26", append_gap_measure, True, "schema_blind_spot"),

    ("P27-display-sharp-with-natural-alter", "S5CTX-27", lambda s: event(s).update({"accidental_display": "sharp"}), True, "schema_blind_spot"),
    ("P27-display-invalid-enum", "S5CTX-27", lambda s: event(s).update({"accidental_display": "quartertone"}), False, "schema_guard"),

    ("P28-optional-articulation-present", "S5CTX-28", lambda s: event(s).update({"articulations": ["staccato"]}), True, "schema_blind_spot"),

    ("P30-wrapper-shape-valid", "S5CTX-30", lambda s: None, True, "valid_shape"),
    ("P30-extra-top-level-field", "S5CTX-30", lambda s: s.update({"pending_policy": {"approved": False}}), False, "schema_guard"),
]

# test id -> (category, concise boundary judgment). Every S5 test remains NOT executed here.
ASSESSMENTS = {
    "S5CTX-01": ("POSITIVE_SHAPE_ONLY", "仅证明最小合成形状可被冻结 schema 接受；无上下文/真实上游，不是 S5 通过。"),
    "S5CTX-02": ("NON_SCHEMA_CONTEXT_OR_RUNTIME", "缺上下文时是否不产 Score 是接口/控制流，单份 Score 的 schema 无法观察。"),
    "S5CTX-03": ("MIXED_SCHEMA_AND_SEMANTIC", "必填缺失由 schema 拦；显式 null/空与缺省来源的区分仍要上下文/运行时。"),
    "S5CTX-04": ("SEMANTIC_REQUIRED", "schema 只验 semver 形状，9.9.9 也接受；必须由 S5 调优常量政策拒绝。"),
    "S5CTX-05": ("MIXED_SCHEMA_AND_SEMANTIC", "schema 拦缺失/空串；不能识别由页号/标题生成，需上下文来源。"),
    "S5CTX-06": ("MIXED_SCHEMA_AND_SEMANTIC", "schema 拦缺失/0/小数；不自增、与历史一致等语义需 S5/宿主。"),
    "S5CTX-07": ("MIXED_SCHEMA_AND_SEMANTIC", "schema 拦缺 meta；显式全 null 可接受；不写 OCR 猜值需 S5 证明来源。"),
    "S5CTX-08": ("MIXED_SCHEMA_AND_SEMANTIC", "schema 只验枚举/哈希格式；真实导入关系、路径/哈希真实性和本路径 OMR 限制需宿主/S5。"),
    "S5CTX-09": ("MIXED_SCHEMA_AND_SEMANTIC", "schema 验六弦数量和基本类型；未知 id、重复弦号、快照自洽与禁回退需 S5。"),
    "S5CTX-10": ("MIXED_SCHEMA_AND_SEMANTIC", "schema 拦缺 capo 与越界；缺失与显式0的输入语义、禁猜默认由上下文/调用边界保证。"),
    "S5CTX-11": ("MIXED_SCHEMA_AND_SEMANTIC", "schema 拦缺失/越界；481 也合法，禁自动选480/960是行为策略。"),
    "S5CTX-12": ("MIXED_SCHEMA_AND_SEMANTIC", "schema 拦缺 parts/空数组；重复 part_id、voice 悬空引用、禁合成吉他需 S5。"),
    "S5CTX-13": ("SEMANTIC_REQUIRED", "schema 拦 MIDI 越界/非休止空音；MIDI与书写八度/拼写不一致仍通过，换算政策须 S5。"),
    "S5CTX-14": ("MIXED_SCHEMA_AND_SEMANTIC", "schema 拦负数/非整数、装饰音非0；取整后的69照样通过，有理数精确换算/不取整须 S5。"),
    "S5CTX-15": ("SEMANTIC_REQUIRED", "schema 只验非负；首小节 start_tick=999 也通过，小节连续/来源/弱起时长须 S5。"),
    "S5CTX-16": ("MIXED_SCHEMA_AND_SEMANTIC", "schema 验历史条目必填/类型；本机缺可选日期格式检查器，坏时间戳也通过；空历史合法，真实时间/初始政策须宿主/ S5。"),
    "S5CTX-17": ("MIXED_SCHEMA_AND_SEMANTIC", "schema 拦 null 必填；全0占位形也通过，必须由 S5 拒绝拿占位填默认。"),
    "S5CTX-18": ("SEMANTIC_REQUIRED", "Score 无 barline/unknown 字段；空 playback_map 合法，无法区分已证无反复与未识别。"),
    "S5CTX-19": ("MIXED_SCHEMA_AND_SEMANTIC", "schema 验 times≥2/枚举等局部约束；to_measure_index=99 仍接受，范围/房组/跳转正确性须 S5。"),
    "S5CTX-20": ("SEMANTIC_REQUIRED", "schema 不查跨对象引用或 hammer 右手约束；悬空 slur、同音 hammer 且右手指仍通过。"),
    "S5CTX-21": ("MIXED_SCHEMA_AND_SEMANTIC", "schema 验五度/拍号枚举；measure_index=99 仍接受，4/4占位也合法，作用域/来源须 S5。"),
    "S5CTX-22": ("MIXED_SCHEMA_AND_SEMANTIC", "schema 验条目基本范围；缺失小节引用仍过，空集合无法证明已核无标记。"),
    "S5CTX-23": ("MIXED_SCHEMA_AND_SEMANTIC", "schema 验必填存在；raw_fragment=\"\" 也通过，非空真实性/未漏节点需上游无损账本与 S5。"),
    "S5CTX-24": ("SEMANTIC_REQUIRED", "schema 不查事件 ID 唯一；同 note_id 两个事件仍通过，全局唯一映射须 S5。"),
    "S5CTX-25": ("SEMANTIC_OR_RUNTIME_REQUIRED", "schema 不表达 pending/uncertainty；允许 review_status=pending，且额外 pending_items 会被拒，保留/阻止须 S5/上游。"),
    "S5CTX-26": ("SEMANTIC_REQUIRED", "schema 不要求小节 index 连续/无重复；从0跳到2且缺1仍通过，顺序覆盖须 S5。"),
    "S5CTX-27": ("SEMANTIC_REQUIRED", "schema 只验显示号枚举；alter=0 可同时写 sharp，观察适用/最终值一致性须 S5。"),
    "S5CTX-28": ("SEMANTIC_REQUIRED", "schema 接受存在或省略可选属性；静默丢失上游内容在结果上不可见，须 S5 完整性审计。"),
    "S5CTX-29": ("NON_SCHEMA_CONTEXT_OR_RUNTIME", "确定性、原子性、不修改输入/保留证据顺序是运行时行为，单实例 schema 无法表达。"),
    "S5CTX-30": ("POSITIVE_SHAPE_ONLY", "只证明探针形状过冻结 schema 且额外顶层字段被拒；未来实际输出/契约不改不能由此断言。"),
}

v57 = json.loads(V57.read_text(encoding="utf-8"))
v57_ids = [t["id"] for t in v57["planned_tests_not_executed"]]
assert list(ASSESSMENTS) == v57_ids and len(v57_ids) == 30
assert {p[1] for p in PROBES} | {"S5CTX-02", "S5CTX-29"} == set(v57_ids)
assert len({p[0] for p in PROBES}) == len(PROBES)


def jpath(error):
    return "/" + "/".join(str(p) for p in error.absolute_path) if error.absolute_path else "/"


probe_results = []
for probe_id, test_id, mutate, expected, role in PROBES:
    candidate = copy.deepcopy(SCORE_TEMPLATE)
    mutate(candidate)
    errors = sorted(validator.iter_errors(candidate), key=lambda e: (jpath(e), e.message))
    actual = not errors
    assert actual == expected, (probe_id, expected, actual, [e.message for e in errors[:3]])
    assert not (role == "schema_guard" and actual)
    assert not (role == "schema_blind_spot" and not actual)
    probe_results.append({
        "id": probe_id, "test_id": test_id, "role": role,
        "expected_schema_valid": expected, "observed_schema_valid": actual,
        "error_count": len(errors),
        "first_error_path": jpath(errors[0]) if errors else None,
        "first_error_keyword": errors[0].validator if errors else None,
    })

by_test = {tid: [] for tid in v57_ids}
for p in probe_results:
    by_test[p["test_id"]].append(p["id"])

test_assessments = []
for t in v57["planned_tests_not_executed"]:
    tid = t["id"]
    category, judgment = ASSESSMENTS[tid]
    test_assessments.append({
        "id": tid, "group": t["group"], "v57_intention": t["expectation"],
        "category": category, "schema_boundary_judgment": judgment,
        "schema_probe_ids": by_test[tid],
        "s5_test_executed": False, "s5_test_passed": None,
    })

category_counts = {}
for a in test_assessments:
    category_counts[a["category"]] = category_counts.get(a["category"], 0) + 1
probe_role_counts = {}
for p in probe_results:
    probe_role_counts[p["role"]] = probe_role_counts.get(p["role"], 0) + 1
assert len(probe_results) == sum(probe_role_counts.values())

report = {
    "audit_id": "v21.203.s5.schema-expressivity/58",
    "date": "2026-12-22",
    "status": "read_only_schema_probe_audit_not_s5_implementation_or_acceptance",
    "validator": {
        "draft": "2020-12", "jsonschema_version": importlib.metadata.version("jsonschema"),
        "format_checker_passed_to_validator": True,
        "date_time_checker_available": DATE_TIME_CHECKER_AVAILABLE,
        "format_note": "JSON Schema format is annotation here; the optional rfc3339 checker is absent, so timestamp syntax is not enforced by this run",
        "registry": "frozen score.schema.json + event.schema.json by $id",
    },
    "source_hashes": {
        "contracts/schema/score.schema.json": hashlib.sha256(SCORE.read_bytes()).hexdigest(),
        "contracts/schema/event.schema.json": hashlib.sha256(EVENT.read_bytes()).hexdigest(),
        "v57_planned_tests_report": hashlib.sha256(V57.read_bytes()).hexdigest(),
    },
    "score_schema_version": score_schema["version"],
    "disclaimer": "P01/P30 and all mutations are in-memory schema-only witnesses, not accepted Score outputs; no ScoreAssembler/context/DTO/encoder is called or implemented.",
    "summary": {
        "v57_test_intentions_audited": len(v57_ids),
        "schema_probe_count": len(probe_results),
        "probe_role_counts": probe_role_counts,
        "assessment_category_counts": category_counts,
        "end_to_end_s5_tests_fully_satisfied_by_frozen_schema_alone": 0,
        "executed_s5_tests_this_round": 0,
        "executed_new_kmp_or_cli_tests_this_round": 0,
        "tests_with_no_single_score_schema_probe_applicable": by_test["S5CTX-02"] == [] and by_test["S5CTX-29"] == [],
    },
    "test_assessments": test_assessments,
    "schema_probe_results": probe_results,
}
print(json.dumps(report, ensure_ascii=False, sort_keys=True, separators=(",", ":")))
