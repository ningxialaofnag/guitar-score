#!/usr/bin/env python3
"""v57 read-only audit: freeze the observed S5 gap and check the written proposal covers it.

This script does not implement S5, a context DTO, an encoder, or a Score assembler.
It reads current contracts/source and prints a deterministic JSON design-audit report.
"""
from __future__ import annotations

import hashlib
import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]

SOURCES = [
    "contracts/schema/score.schema.json",
    "contracts/schema/event.schema.json",
    "contracts/idl/Model.kt",
    "contracts/recognition/schema/line-result-1.1.schema.json",
    "core/musicxml/src/commonMain/kotlin/com/guitarscore/core/musicxml/PitchCodec.kt",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/RecognitionServices.kt",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/ScoreAssemblyAudit.kt",
    "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/assemble/FailClosedScoreAssembler.kt",
]

# The proposed source category for each required Score property. None is approved or implemented.
FIELD_SOURCES = [
    ("version", "contract_version_constant", "建议由 core MODEL_VERSION 派生；仍待批，不从页面猜"),
    ("score_id", "caller_or_store_explicit", "缺失/空串拒绝；不由页号、标题、时间或随机数生成"),
    ("score_revision", "caller_or_store_explicit", "缺失/非法拒绝；纯装配器不自增"),
    ("meta", "caller_explicit", "整个对象缺失拒绝；已显式提供时各字段 null 合法，不OCR补写"),
    ("source", "host_import_facts", "保留真实 provenance/type/ref/raw_assets；无事实不填空"),
    ("tuning", "caller_instrument_setup", "缺失拒绝；未知 id 不得静默回退 standard"),
    ("capo", "caller_instrument_setup", "缺失拒绝；显式 0 才表示无变调夹"),
    ("ticks_per_quarter", "caller_clock_setting", "缺失拒绝；不自动选 480/960；范围 24..3840"),
    ("parts", "caller_arrangement", "至少一个显式 Part；不按页/结果数合成默认吉他声部"),
    ("measures", "verified_lines_plus_verified_timing", "真实小节/时值齐备才映射；占位桶、未知小节时长拒绝"),
    ("playback_map", "verified_structure", "未知终止线或未证反复/一二房/跳转即阻塞；空表示已证没有"),
    ("slurs", "verified_cross_line_refs", "ID 成对、跨页解析成功才映射；空表示已证没有"),
    ("tempo_map", "verified_marks_or_user_confirmed", "只收已核标记/明确用户事实；空表示已证没有"),
    ("key_signatures", "verified_measure_attributes", "只收真实读数/变更并解析作用域；不默认 C/Am"),
    ("time_signatures", "verified_measure_attributes", "只收真实拍号与变更；不默认 4/4"),
    ("rehearsal_marks", "verified_text_or_user_confirmed", "只收已核标记/明确用户事实；空表示已证没有"),
    ("revision_history", "caller_or_host_audit_log", "由宿主给出真实历史/时钟；装配器不造时间戳"),
    ("unparsed_nodes", "lossless_upstream_ledger", "缺原片段/路径/顺序即阻塞；未知内容不丢弃"),
]

# Event-level mapping groups that a top-level field audit alone would miss.
EVENT_GROUPS = [
    ("pitch", "step/alter/octave from semantic event; written pitch_name; sounding MIDI by explicit policy"),
    ("clock", "onset/duration rationals times explicit TPQ; measure start/duration from verified timing"),
    ("placement", "page/system/measure order; part/staff/voice from explicit binding; no placeholder"),
    ("tie_slur", "pair semantic starts/stops across lines/pages; rewrite globally unique note IDs"),
    ("printed_display", "accidental_display/stem/dots/notehead/technique from verified evidence only"),
    ("loss_ledger", "texts/unknown symbols/observations accounted as mapped or lossless unparsed node"),
]

# Future tests. Nothing below is executed by this report.
PLANNED_TESTS = [
    ("S5CTX-01", "G1-positive", "完整显式上下文 + 完整语义的合成页（将来）可产出通过冻结 Score schema 的对象"),
    ("S5CTX-02", "G1-block", "无上下文对象：不产 Score，返回 missing_context"),
    ("S5CTX-03", "G1-block", "字段缺失与显式 null/空数组分开；保留类型允许的显式空值"),
    ("S5CTX-04", "G1-version", "版本只按已批 contract constant 规则；未经批准不固化新政策"),
    ("S5CTX-05", "G1-identity", "score_id 缺失/空串拒绝，不由页码、标题、时间或随机数补"),
    ("S5CTX-06", "G1-identity", "score_revision 缺失/小于1/非整数拒绝，纯装配不自增"),
    ("S5CTX-07", "G1-identity", "显式全 null meta 可接受；模型 OCR 标题不自动写入；缺 meta 拒绝"),
    ("S5CTX-08", "G1-source", "source 必须来自导入事实；校验 provenance/type/ref/assets 与真实哈希"),
    ("S5CTX-09", "G1-setup", "定弦缺失/未知 id 拒绝而非回退；六弦 id 唯一且快照自洽才过"),
    ("S5CTX-10", "G1-setup", "capo 缺失不等于 0；显式0可接受，-1/25拒绝"),
    ("S5CTX-11", "G1-clock", "TPQ 缺失或越界拒绝；不自动选480/960；显式区间内值才可用"),
    ("S5CTX-12", "G1-setup", "parts 非空、part_id 唯一、引用存在；不按页数生成默认声部"),
    ("S5CTX-13", "G1-pitch", "缺音高换算政策拒绝；不默认 -12；书写名不变；capo只加一次；MIDI 0..127"),
    ("S5CTX-14", "G1-clock", "quarter=1 的有理数×显式TPQ须为精确整数；不可整除拒绝不取整；装饰音0"),
    ("S5CTX-15", "G1-clock", "小节 start_tick/duration_ticks 来自已证时序，不由拍号/最大事件时刻猜"),
    ("S5CTX-16", "G1-history", "revision_history 仅宿主真实历史与时中；初始空历史政策未批前不补造"),
    ("S5CTX-17", "G2-pitch-only", "仅音高占位数据（duration/onset/voice等空）阻塞，不填0/默认声部"),
    ("S5CTX-18", "G2-structure", "任一 barline_end=unknown 阻塞；不从缺失推断无反复"),
    ("S5CTX-19", "G2-structure", "只将已验证反复/房/跳转按全局小节下标映射；volta观察不自动变结构"),
    ("S5CTX-20", "G2-relations", "tie/slur 跨行跨页成对解析；悬空/未闭合引用拒绝；空仅已证没有"),
    ("S5CTX-21", "G2-signatures", "调号/拍号变更按真实作用域跨页延续；占位4/4或C/Am不写入"),
    ("S5CTX-22", "G2-marks", "tempo/rehearsal/harmony 只收已核事实；缺失与已证不存在区分"),
    ("S5CTX-23", "G2-lossless", "未知文字/符号不丢；unparsed_nodes 必须有原始片段、路径、顺序；无源则阻塞"),
    ("S5CTX-24", "G2-relation-ids", "跨系统重复局部ID映射到全局唯一note_id，引用同步改写；冲突拒绝"),
    ("S5CTX-25", "G2-safety", "未决 pending/uncertainty/violation 保留且按建议阻塞；不静默消音"),
    ("S5CTX-26", "G2-order", "页/系统/小节顺序、覆盖、重复/缺页校验；错序拒绝不重排成成功"),
    ("S5CTX-27", "G2-evidence", "五条accidental观察不被当最终alter/显示号自动写入；缺显示证明不猜"),
    ("S5CTX-28", "G2-completeness", "可空的事件属性若上游有内容或有观测，不得静默丢弃或不映射"),
    ("S5CTX-29", "determinism", "同输入同输出；不改输入对象、不改页证据、保留pending/evidence顺序"),
    ("S5CTX-30", "schema-integration", "将来批准并实现后，成功输出用冻结 score.schema.json 严格验证，不新增契约字段"),
]

CONVERSION_POLICIES = [
    ("PITCH", "soundingMidi = writtenMidi + explicitWrittenToSoundingSemitones + capo；pitch_name/step/alter/octave 保持书写侧"),
    ("TICK", "duration_tick/onset_tick = 精确有理数(quarter=1) × ticks_per_quarter；必须整除，不四舍五入"),
    ("MEASURE_CLOCK", "start_tick/duration_ticks 由已证小节时序/弱起给出；不由拍号或最后事件猜"),
    ("IDENTITY", "score_id/revision/history 由宿主显式提供；装配器保持纯函数"),
    ("IDS", "保留可追溯的全局唯一 note_id 映射并同步改写 tie/slur 引用"),
    ("EMPTY_MEANS_VERIFIED_EMPTY", "必需集合为空只能是已核实的“没有”；缺输入、未知或未映射不是空集合默认"),
]

NOT_CLAIMED = [
    "no_context_dto_or_contract_added",
    "no_Score_produced_or_read_from_real_ocr",
    "no_accuracy_speed_or_K1_K6_acceptance",
    "no_user_approval_of_the_proposed_policies",
    "no_native_or_Android_test_run_this_round",
]


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load_json(rel: str) -> dict:
    return json.loads((ROOT / rel).read_text(encoding="utf-8"))


score = load_json("contracts/schema/score.schema.json")
event = load_json("contracts/schema/event.schema.json")
line = load_json("contracts/recognition/schema/line-result-1.1.schema.json")
score_required = score["required"]
score_properties = list(score["properties"])
event_required = event["required"]
field_names = [row[0] for row in FIELD_SOURCES]

assert len(score_required) == 18 and len(score_properties) == 19
assert score_properties == score_required + ["harmonies"]
assert field_names == score_required, "proposal must cover each required Score property once, in schema order"
assert len(event_required) == 32
assert score["properties"]["capo"]["minimum"] == 0 and score["properties"]["capo"]["maximum"] == 24
assert score["properties"]["ticks_per_quarter"]["minimum"] == 24
assert score["properties"]["ticks_per_quarter"]["maximum"] == 3840
assert line["$defs"]["event"]["properties"]["duration"] is not None
assert line["$defs"]["measure"]["properties"]["barline_end"]["enum"][-1] == "unknown"

core_src = ROOT / "core/recognition/src/commonMain/kotlin"
all_kt = "\n".join(p.read_text(encoding="utf-8") for p in sorted(core_src.rglob("*.kt")))
context_type_count = len(re.findall(r"\b(?:data\s+)?class\s+ScoreAssemblyContext\b|\bdata\s+class\s+ScoreAssemblyInput\b", all_kt))
assert context_type_count == 0

services = (ROOT / SOURCES[5]).read_text(encoding="utf-8")
assert re.search(r"fun assembleScore\(pages: List<AcceptedPage>\): AssembledDraft", services)
assert len(re.findall(r"\bfun assembleScore\s*\(", services)) == 1

audit_kt = (ROOT / SOURCES[6]).read_text(encoding="utf-8")
policy_groups = re.findall(r'ScoreAssemblyPolicyGap\(\s*"([^"]+)"', audit_kt)
assert len(policy_groups) == 4
fail_closed = (ROOT / SOURCES[7]).read_text(encoding="utf-8")
assert "score = null" in fail_closed

pitch_codec = (ROOT / SOURCES[4]).read_text(encoding="utf-8")
assert "pitch_midi` 保存**发声音高**" in pitch_codec
assert "pitch_name` 的唯一来源" in pitch_codec and "书写侧" in pitch_codec

assert len({t[0] for t in PLANNED_TESTS}) == len(PLANNED_TESTS)
assert len({g[0] for g in EVENT_GROUPS}) == len(EVENT_GROUPS)
assert all(all(part for part in row) for row in PLANNED_TESTS + FIELD_SOURCES)

report = {
    "audit_id": "v21.203.s5.explicit-context-proposal/57",
    "date": "2026-12-22",
    "status": "read_only_proposal_only_not_approved_not_implemented",
    "source_hashes": {p: sha256(ROOT / p) for p in SOURCES},
    "baseline": {
        "score_property_count": len(score_properties),
        "score_required_count": len(score_required),
        "score_required_fields": score_required,
        "optional_score_fields": [p for p in score_properties if p not in score_required],
        "event_required_count": len(event_required),
        "capo_schema_range": [0, 24],
        "ticks_per_quarter_schema_range": [24, 3840],
        "context_type_definitions_in_core": context_type_count,
        "assembler_interface_method_count": 1,
        "implementations": "FailClosedScoreAssembler only; returns score=null",
        "policy_gap_groups": policy_groups,
    },
    "proposal": {
        "approval_state": "pending_user_review",
        "approved": False,
        "implemented": False,
        "new_contract_or_dto": False,
        "field_sources": [
            {"field": f, "proposed_source": mode, "rule": note, "status": "proposed_unapproved"}
            for f, mode, note in FIELD_SOURCES
        ],
        "event_mapping_groups": [
            {"group": g, "proposed_rule": note, "implemented": False} for g, note in EVENT_GROUPS
        ],
        "conversion_policies": [
            {"id": i, "proposed_rule": note, "approved": False, "implemented": False}
            for i, note in CONVERSION_POLICIES
        ],
        "planned_test_count": len(PLANNED_TESTS),
    },
    "planned_tests_not_executed": [
        {"id": i, "group": g, "expectation": e, "executed": False, "passed": None}
        for i, g, e in PLANNED_TESTS
    ],
    "executed_new_tests": 0,
    "not_claimed": NOT_CLAIMED,
}

print(json.dumps(report, ensure_ascii=False, sort_keys=True, separators=(",", ":")))
