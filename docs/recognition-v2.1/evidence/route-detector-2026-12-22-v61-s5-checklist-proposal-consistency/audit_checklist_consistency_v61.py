#!/usr/bin/env python3
"""v61 read-only consistency closure: v60 G1/G2 checklist against the v57 proposal.

Binds the committed v57/v58/v59/v60 reports and the two prose documents by SHA-256,
then checks:
  * the 25 v57 planned policy tests assigned by v60 (S5CTX-04..28) versus all 30 plans;
  * every one of 28 v57 policy fields / conversions / obligations against the v60
    decision texts and planned tests;
  * the 2026-12-22 user directives (tuning defaults to standard unless the score marks
    non-standard; routine conventions are decided by the agent, not asked back);
  * 15 wording/plan gaps found here, each with a concrete standard-convention resolution
    assigned to the next specification step. None asks the user a question.

This is a documentation audit only. It implements nothing, approves no contract, runs no
S5/KMP/CLI test, calls no model, and produces no Score. Stdlib only; single-line JSON stdout.
"""
from __future__ import annotations

import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
EV = ROOT / "docs/recognition-v2.1/evidence"
V57 = EV / "route-detector-2026-12-22-v57-s5-explicit-context-proposal/explicit-context-proposal-v57.json"
V57_MD = ROOT / "docs/recognition-v2.1/V21-203-S5-EXPLICIT-CONTEXT-PROPOSAL.md"
V58 = EV / "route-detector-2026-12-22-v58-s5-schema-expressivity/schema-expressivity-v58.json"
V59 = EV / "route-detector-2026-12-22-v59-s5-blindspot-validator-map/blindspot-validator-map-v59.json"
V60 = EV / "route-detector-2026-12-22-v60-s5-g1g2-approval-checklist/g1g2-approval-checklist-v60.json"
V60_MD = ROOT / "docs/recognition-v2.1/V21-203-S5-G1G2-APPROVAL-CHECKLIST.md"
V60_PY = EV / "route-detector-2026-12-22-v60-s5-g1g2-approval-checklist/audit_g1g2_checklist_v60.py"

V57_SHA = "471f52a372d0f99b3d80481cc83319c4167dae2590e80ed21712f27ea91155b8"
V57_MD_SHA = "41cfe0408f46f2f5d39cb28f171e81b936d6c5155c6f34e1c1e9249766c1d3c2"
V58_SHA = "537c38bb64c5a8c1090a2f1502e8960c9cceb4c75b58fcba9e43a2bec6d06b91"
V59_SHA = "8aa3dfe156fdac5a7a3e08b9e8d2fbe4b166ec9a025355bff334ffd85cd5a973"
V60_SHA = "efe63c0dfe8ad2d5bb7f6cc813ce64752b3920a8263d40ba936d4408783ca05a"
V60_MD_SHA = "ee03c1e9cd66e0940c08c20656be2443d9b4dc59b748beeae88b19b11d1ba75d"
V60_PY_SHA = "1d07050acb446b050529d3c25ce1c1e458d99582978fd4b7ad03914dd443083c"


def sha(p: Path) -> str:
    return hashlib.sha256(p.read_bytes()).hexdigest()


assert sha(V57) == V57_SHA and sha(V57_MD) == V57_MD_SHA
assert sha(V58) == V58_SHA and sha(V59) == V59_SHA
assert sha(V60) == V60_SHA and sha(V60_MD) == V60_MD_SHA and sha(V60_PY) == V60_PY_SHA

v57 = json.loads(V57.read_text(encoding="utf-8"))
v57_md = V57_MD.read_text(encoding="utf-8")
v58 = json.loads(V58.read_text(encoding="utf-8"))
v59 = json.loads(V59.read_text(encoding="utf-8"))
v60 = json.loads(V60.read_text(encoding="utf-8"))
v60_md = V60_MD.read_text(encoding="utf-8")

assert v57["status"] == "read_only_proposal_only_not_approved_not_implemented"
assert v57["proposal"]["approved"] is False and v57["proposal"]["implemented"] is False
assert v58["status"] == "read_only_schema_probe_audit_not_s5_implementation_or_acceptance"
assert v59["status"] == "read_only_existing_validator_mapping_not_s5_implementation_or_acceptance"
assert v60["status"] == "read_only_decision_request_checklist_not_approved_not_implemented"
assert v60_md.count("pending_user_approval") >= 1 or v60_md.count("待批") >= 1

planned = {t["id"]: t for t in v57["planned_tests_not_executed"]}
assert len(planned) == 30
assert all(t["executed"] is False and t["passed"] is None for t in planned.values())
assert v57["executed_new_tests"] == 0

items = {d["id"]: d for d in v60["decision_items"]}
assert list(items) == ["G1-A", "G1-B", "G1-C", "G1-D", "G2-A", "G2-B", "G2-C"]
assert all(d["status"] == "pending_user_approval" for d in items.values())
assert all(d["approved_by_this_report"] is False and d["implemented"] is False for d in items.values())
assert sum(d["probe_count"] for d in items.values()) == 25
assert len(v60["probe_rows"]) == 25

# v57 group order / the v60 crosswalk this audit verifies. This is not an approval table.
EXPECTED_TESTS_BY_ITEM = {
    "G1-A": ["S5CTX-05", "S5CTX-06", "S5CTX-07", "S5CTX-08", "S5CTX-16"],
    "G1-B": ["S5CTX-09", "S5CTX-10", "S5CTX-11", "S5CTX-12", "S5CTX-13"],
    "G1-C": ["S5CTX-14", "S5CTX-15"],
    "G1-D": ["S5CTX-04", "S5CTX-16"],
    "G2-A": ["S5CTX-17", "S5CTX-25"],
    "G2-B": ["S5CTX-20", "S5CTX-24"],
    "G2-C": ["S5CTX-18", "S5CTX-19", "S5CTX-21", "S5CTX-22", "S5CTX-23", "S5CTX-26",
             "S5CTX-27", "S5CTX-28"],
}
for did, expected in EXPECTED_TESTS_BY_ITEM.items():
    assert items[did]["v57_tests"] == expected, (did, items[did]["v57_tests"])

assigned: dict[str, list[str]] = {}
for did, d in items.items():
    for t in d["v57_tests"]:
        assert t in planned, (did, t)
        assigned.setdefault(t, []).append(did)
assert set(assigned) == {f"S5CTX-{i:02d}" for i in range(4, 29)}
assert sorted(planned) == [f"S5CTX-{i:02d}" for i in range(1, 31)]
unassigned = sorted(set(planned) - set(assigned))
assert unassigned == ["S5CTX-01", "S5CTX-02", "S5CTX-03", "S5CTX-29", "S5CTX-30"]
multi = {t: ds for t, ds in assigned.items() if len(ds) > 1}
assert multi == {"S5CTX-16": ["G1-A", "G1-D"]}

# v58 categories of the five cross-cutting tests not owned by any single policy item.
v58_cat = {t["id"]: t["category"] for t in v58["test_assessments"]}
UNASSIGNED_REASON = {
    "S5CTX-01": "正例验收，依赖全部政策与将来上下文；单属任何一项都会误表",
    "S5CTX-02": "缺上下文的 fail-closed 前置测试，七个决策项都要满足",
    "S5CTX-03": "字段缺失与显式 null/空数组的区分，是全局上下文形态前置",
    "S5CTX-29": "确定性/不改输入的跨切面不变量，不取决单项政策",
    "S5CTX-30": "将来成功输出的冻结 schema 严格验收，依赖全部实现",
}
unassigned_rows = [{
    "test_id": t,
    "v57_group": planned[t]["group"],
    "v57_expectation": planned[t]["expectation"],
    "v58_category": v58_cat[t],
    "why_not_owned_by_one_policy_item": UNASSIGNED_REASON[t],
} for t in unassigned]

# User directives received 2026-12-22 in QQ during this round. Paraphrased faithfully.
USER_DIRECTIVES = [
    {
        "id": "UC-01", "date": "2026-12-22", "channel": "QQ", "topic": "tuning_default",
        "directive": "定弦按客观谱面事实：没有标非标准定弦就是标准定弦；标了非标准定弦就按谱面标的定弦。",
        "effect": "这不需要用户批准/选择。v60 中 tuning 缺失即拒绝、未知 tuning_id 一律拒绝的建议被此裁定取代；标了非标准但读不全时仍阻塞。",
        "applies_to": ["G1-B", "P09-tuning-unknown-id", "S5CTX-09"],
        "implemented": False,
    },
    {
        "id": "UC-02", "date": "2026-12-22", "channel": "QQ", "topic": "routine_conventions",
        "directive": "常规乐理和技术口径按国际惯例与现有契约自行决定，不要动辄把问题抛回给用户。",
        "effect": "本报告 15 个疑点全部给出常规/default 处理并交给下一轮规格/实现，不问用户要答复。",
        "applies_to": ["all G1/G2 routine decisions"],
        "implemented": False,
    },
]

# 15 findings, all resolved for planning by the user's standing direction / standard
# conventions / the existing contract; none requires a user reply.
ISSUES = [
    {
        "id": "I-01-TUNING-DEFAULT", "kind": "user_directive_override",
        "decision_ids": ["G1-B"], "affects_tests": ["S5CTX-09"],
        "finding": "v60 建议“tuning 显式给出、缺失拒绝、未知 tuning_id 拒绝不回退”，并把完整显式快照与未知 id 拒绝并列；用户明确标准定弦是默认，只有谱面标了非标准才按非标。",
        "resolution": "按用户 UC-01：谱面无非标准定弦标记→标准六弦定弦（来源记为谱面未标/默认）；谱面有非标准标记→按标记建立实际定弦。仅有“未知 tuning_id”不再是拒绝理由；但若标了非标准定弦却读不全/互相矛盾→阻塞，绝不悄悄改回标准。其余 G1-B 子项仍按常规。",
        "needs_user_reply": False, "owner": "next S5 spec",
    },
    {
        "id": "I-02-VERSION-OWNERSHIP", "kind": "crosswalk_clarification",
        "decision_ids": ["G1-A", "G1-D"], "affects_tests": ["S5CTX-04"],
        "finding": "v57 §7 的 G1-A 把 version=MODEL_VERSION 列在身份里，v60 把版本常量与 S5CTX-04 只归 G1-D；两处不是口径矛盾，但谁负责 version 需要唯一。",
        "resolution": "v61 固定以 G1-D 为版本常量的唯一归属；S5CTX-04 只记在 G1-D。G1-A 只管 score_id/revision/meta/source。按现有 v57 建议：version 取 core MODEL_VERSION。",
        "needs_user_reply": False, "owner": "A0 spec",
    },
    {
        "id": "I-03-HISTORY-OVERLAP", "kind": "crosswalk_clarification",
        "decision_ids": ["G1-A", "G1-D"], "affects_tests": ["S5CTX-16"],
        "finding": "S5CTX-16 同时列在 G1-A 与 G1-D；一条测试承担时间戳来源/格式与初始空历史两个门槛，容易重复计数或只满足一半。",
        "resolution": "职责固定：G1-A 管宿主真实历史来源与 RFC3339 UTC 严格校验，G1-D 管初始空历史政策；验收时两套断言都要过，测试数不重复计。",
        "needs_user_reply": False, "owner": "A0 spec",
    },
    {
        "id": "I-04-HISTORY-EMPTY", "kind": "policy_default_adopted",
        "decision_ids": ["G1-D"], "affects_tests": ["S5CTX-16"],
        "finding": "v60 对初次 revision_history 一边“建议允许显式空”，一边“若要求首次一条…按待批政策”，没有按国际惯例收敛成单一执行口径。",
        "resolution": "采用 v57 建议与冻结 schema 允许空数组的口径：显式空历史 + 宿主明示“这是尚无历史的新记录”可通过；缺历史输入/未知仍是阻塞；绝不自动补造一条时间戳；坏时间戳/坏条目拒绝。",
        "needs_user_reply": False, "owner": "next S5 spec",
    },
    {
        "id": "I-05-MEASURE-NUMBER-TEST-GAP", "kind": "test_plan_gap",
        "decision_ids": ["G1-D"], "affects_tests": [],
        "finding": "G1-D 的政策问题包含“显示小节号→Score.number 映射”，但 v60 只列 S5CTX-04/16；逐条检索 v57 30 条，没有任何一条期望检查 measures[].number 的显示名映射来源。",
        "resolution": "这是测试计划缺口，不向用户提问。下一轮补一条新的待实现验收到 v57 的 30 条之上（例如断言 number 的显示名来自已核谱面、measure_index 地址连续、反复/房下显示名可重复但地址不同）；在真正补测试/实现前仍标未执行。",
        "needs_user_reply": False, "owner": "next test plan",
    },
    {
        "id": "I-06-PROVENANCE-SCOPE", "kind": "spec_task",
        "decision_ids": ["G1-A"], "affects_tests": ["S5CTX-08"],
        "finding": "v57 §3 建议本识谱路径只 provenance=omr；v60 建议写成“只接受 omr（及批准的真实导入事实）”，留下本路径是否也接受 import 的歧义。",
        "resolution": "本 S5 OMR 路径只接受 provenance=omr、type 为 image/pdf 的真实导入资产事实；import/MusicXML/MIDI 导入属于别的路径，只有带真实导入上下文时方可另案。不得因为 enum 合法就接受 import。",
        "needs_user_reply": False, "owner": "A0 spec",
    },
    {
        "id": "I-07-ID-NAMESPACE", "kind": "spec_task",
        "decision_ids": ["G2-B"], "affects_tests": ["S5CTX-24"],
        "finding": "G2-B 接受“按宿主/系统命名空间建立可追溯的全局唯一 note_id”，但具体形态写成“待批”；v57 §5 还问是否保留原局部 id。",
        "resolution": "按常规实现为确定性映射：用已核页/系统身份加原局部 note_id 组成全局唯一 ID（分隔符/编码由 A0 在下一轮规格固定，不用随机/时间/插入序号）；原始局部 ID 与全局 ID 的可追溯映射存宿主/证据上下文，不改 Score 字段；tie/slur/chord/beam 引用同步改写。",
        "needs_user_reply": False, "owner": "A0 spec",
    },
    {
        "id": "I-08-EMPTY-PROOF-CARRIER", "kind": "spec_task",
        "decision_ids": ["G2-C"], "affects_tests": ["S5CTX-18", "S5CTX-20", "S5CTX-22"],
        "finding": "v60 要求空集合“附核验/无损账本”，但冻结 Score 19 个字段里没有承载证明/核验账本的字段；不设计载体就无法区分“已证没有”与“从未识别”。",
        "resolution": "不修改冻结 Score/Event/LineResult 契约；把核验/账本作为装配器显式上下文或页证据的伴随输入（机器可读结构由 A0 规格定义），Score 只写结果；缺正确证明时阻塞。",
        "needs_user_reply": False, "owner": "A0 spec",
    },
    {
        "id": "I-09-SIGNATURE-SCOPE", "kind": "spec_task",
        "decision_ids": ["G2-C"], "affects_tests": ["S5CTX-21"],
        "finding": "G2-C 说“按已批作用域规则跨页延续”，但当前仓库未找到已批准的调号/拍号作用域细则，不能拿未定义的“已批”当规范。",
        "resolution": "按国际记谱惯例：调号/拍号自明示位置生效并延续到下一次明示变更，跨系统/跨页保持；每个生效值须来自已核谱面事实；无来源不默认 C/Am 或 4/4；互相矛盾或漏页不能“猜延续”。下一轮把它写成可测规则。",
        "needs_user_reply": False, "owner": "A0 spec",
    },
    {
        "id": "I-10-ORDER-COVERAGE-TEXT", "kind": "summary_text_gap",
        "decision_ids": ["G2-C"], "affects_tests": ["S5CTX-26"],
        "finding": "S5CTX-26 被列在 G2-C 的 v57_tests，内容要求页/系统/小节顺序、覆盖、重复/缺页校验；但 G2-C 的政策问题与建议选项文字没有出现“覆盖/顺序”要求，照 v60 文字批准会漏掉它。",
        "resolution": "以 S5CTX-26 为准：页、系统、小节按来源顺序保留，覆盖检查发现重复/缺页/错序即阻塞，不得重排后谎称成功；下一轮把它纳入 G2-C 规格与验收。",
        "needs_user_reply": False, "owner": "A0 spec",
    },
    {
        "id": "I-11-REPEAT-VOLTA-TEXT", "kind": "summary_text_gap",
        "decision_ids": ["G2-C"], "affects_tests": ["S5CTX-19"],
        "finding": "S5CTX-19 在 G2-C 的测试列表里，但 G2-C 的建议文字没有写出“只映射已验证反复/房/跳转、volta 观察不得自动变结构”；只在探针 P18 的建议里出现“只映射已验证结构”。",
        "resolution": "以 S5CTX-19/P18 为准：只映射已验证的反复、一二房、跳转，用全局小节下标定位；volta 观察只作可见辅助证据，不自动生成或改写结构；遇到越界/未知即阻塞。",
        "needs_user_reply": False, "owner": "A0 spec",
    },
    {
        "id": "I-12-OBSERVATION-AUTOWRITE-TEXT", "kind": "summary_text_gap",
        "decision_ids": ["G2-C"], "affects_tests": ["S5CTX-27"],
        "finding": "S5CTX-27 在 G2-C 测试列表里，但 v60 的 G1/G2 七项建议及 G2-C 的文字均未提“accidental 观察不得自动写成最终 alter/显示号”；这句要求只在 v57 §4 的因果链和 v59 判定里。",
        "resolution": "以 v57 §4 和 S5CTX-27 为准：观察只是辅助可见证据，不改写最终 alter 或 accidental_display，缺显示证明不猜；观察应用与否须有明确批准来源。",
        "needs_user_reply": False, "owner": "A0 spec",
    },
    {
        "id": "I-13-SLUR-EMPTY-MAPPING", "kind": "mapping_gap",
        "decision_ids": ["G2-B", "G2-C"], "affects_tests": ["S5CTX-20"],
        "finding": "S5CTX-20 的期望包含“空仅已证没有”，但 v60 只把 20 列在 G2-B；G2-B 建议没写空集合证明规则，G2-C 建议写了“必需集合为空只能是已证没有”却没把 20 列进测试。",
        "resolution": "只要 G2-B 管跨页 tie/slur 配对，也必须执行 G2-C 的空=已证没有与核验账本规则；S5CTX-20 同时是两个门槛的验收，测试数不重复计。",
        "needs_user_reply": False, "owner": "A0 spec",
    },
    {
        "id": "I-14-HARMONIES-OPTIONAL", "kind": "mapping_gap",
        "decision_ids": ["G2-C"], "affects_tests": ["S5CTX-22", "S5CTX-28"],
        "finding": "v57 §3 说可选 harmonies 的合法省略不等于已证原谱没有和弦；但 18 条 field_sources 与 25 条 NEW 探针都不含 harmonies，只有 P22-tempo-on-missing-measure 在政策问题里提到 harmony，没有专门的冻结 schema 探针/决策行。",
        "resolution": "按 v57：harmonies 可缺省，但缺省不等于无和弦；若上游有和弦文字而尚无已核结构化映射，必须阻塞或进无损 unparsed_nodes，不能静默丢；下一轮补 harmonies 的验收与探针（继续标未执行），不改冻结 schema。",
        "needs_user_reply": False, "owner": "next test plan",
    },
    {
        "id": "I-15-MEASURE-START-ZERO", "kind": "policy_default_adopted",
        "decision_ids": ["G1-C"], "affects_tests": ["S5CTX-15"],
        "finding": "v60 说首小节起点须是“已证起点”，没有明说是否必须为 0；v58 P15 的 999 只证明非 0 形状，而且冻结 schema 把 start_tick 描述为从乐曲开头的绝对 tick。",
        "resolution": "按 schema 与国际惯例：首小节 start_tick=0（弱起也从 0 开始）；后续 start_tick=前小节 start_tick+duration_ticks，必须连续；无来源的偏移/空隙拒绝。下一轮补进 S5CTX-15 断言。",
        "needs_user_reply": False, "owner": "next test plan",
    },
]
issue_by_id = {i["id"]: i for i in ISSUES}
assert len(ISSUES) == 15

# 28 clauses: 18 required Score fields + 6 conversion policies + 4 cross-cutting
# obligations from v57 §4-§5 (the rest of the 18 fields appear as their own clause).
# status: aligned | aligned_with_resolution | superseded_by_user_directive | mapped_test_gap
CLAUSES = [
    # G1-A
    ("C-A1", "G1-A", "field:score_id", "缺失/空串拒绝", "decision", "score_id", True, ["S5CTX-05"], None, "aligned"),
    ("C-A2", "G1-A", "field:score_revision", "纯装配器不自增", "decision", "score_revision", True, ["S5CTX-06"], None, "aligned"),
    ("C-A3", "G1-A", "field:meta", "整个对象缺失拒绝", "decision", "meta", True, ["S5CTX-07"], None, "aligned"),
    ("C-A4", "G1-A", "field:source", "保留真实 provenance/type/ref/raw_assets", "decision", "raw_assets", True, ["S5CTX-08"], "I-06-PROVENANCE-SCOPE", "aligned_with_resolution"),
    ("C-A5", "G1-A", "field:revision_history", "由宿主给出真实历史/时钟", "decision", "RFC3339", True, ["S5CTX-16"], "I-03-HISTORY-OVERLAP", "aligned_with_resolution"),
    # G1-B
    ("C-B1", "G1-B", "field:tuning", "未知 id 不得静默回退 standard", "decision", "tuning", True, ["S5CTX-09"], "I-01-TUNING-DEFAULT", "superseded_by_user_directive"),
    ("C-B2", "G1-B", "field:capo", "显式 0 才表示无变调夹", "decision", "capo", True, ["S5CTX-10"], None, "aligned"),
    ("C-B3", "G1-B", "field:ticks_per_quarter", "不自动选 480/960", "decision", "TPQ", True, ["S5CTX-11"], None, "aligned"),
    ("C-B4", "G1-B", "field:parts", "至少一个显式 Part", "decision", "parts", True, ["S5CTX-12"], None, "aligned"),
    ("C-B5", "G1-B", "conversion:PITCH", "soundingMidi = writtenMidi + explicitWrittenToSoundingSemitones + capo", "decision", "soundingMidi", True, ["S5CTX-13"], None, "aligned"),
    # G1-C
    ("C-C1", "G1-C", "conversion:TICK", "duration_tick/onset_tick = 精确有理数(quarter=1) × ticks_per_quarter", "decision", "TICK", True, ["S5CTX-14"], None, "aligned"),
    ("C-C2", "G1-C", "conversion:MEASURE_CLOCK", "start_tick/duration_ticks 由已证小节时序/弱起给出", "decision", "MEASURE_CLOCK", True, ["S5CTX-15"], "I-15-MEASURE-START-ZERO", "aligned_with_resolution"),
    # G1-D
    ("C-D1", "G1-D", "field:version", "建议由 core MODEL_VERSION 派生", "decision", "MODEL_VERSION", True, ["S5CTX-04"], "I-02-VERSION-OWNERSHIP", "aligned_with_resolution"),
    ("C-D2", "G1-D", "field:revision_history", "初始空历史政策未批前不补造", "decision", "revision_history", True, ["S5CTX-16"], "I-04-HISTORY-EMPTY", "aligned_with_resolution"),
    ("C-D3", "G1-D", "v57_md_section4:measure.number", "才连续地址", "decision", "显示小节号", True, [], "I-05-MEASURE-NUMBER-TEST-GAP", "mapped_test_gap"),
    # G2-A
    ("C-E1", "G2-A", "planned:S5CTX-17", "仅音高占位数据", "decision", "占位", True, ["S5CTX-17"], None, "aligned"),
    ("C-E2", "G2-A", "planned:S5CTX-25", "未决 pending/uncertainty/violation 保留且按建议阻塞", "decision", "pending", True, ["S5CTX-25"], None, "aligned"),
    # G2-B
    ("C-F1", "G2-B", "planned:S5CTX-20", "tie/slur 跨行跨页成对解析", "decision", "跨页 tie/slur", True, ["S5CTX-20"], "I-13-SLUR-EMPTY-MAPPING", "aligned_with_resolution"),
    ("C-F2", "G2-B", "planned:S5CTX-24", "跨系统重复局部ID映射到全局唯一note_id", "decision", "note_id", True, ["S5CTX-24"], "I-07-ID-NAMESPACE", "aligned_with_resolution"),
    # G2-C
    ("C-G1", "G2-C", "field:playback_map", "未知终止线或未证反复/一二房/跳转即阻塞", "decision", "barline_end=unknown", True, ["S5CTX-18"], "I-08-EMPTY-PROOF-CARRIER", "aligned_with_resolution"),
    ("C-G2", "G2-C", "planned:S5CTX-19", "只将已验证反复/房/跳转按全局小节下标映射", "probes", "只映射已验证结构", True, ["S5CTX-19"], "I-11-REPEAT-VOLTA-TEXT", "aligned_with_resolution"),
    ("C-G3", "G2-C", "field:key_signatures", "调号/拍号变更按真实作用域跨页延续", "decision", "调号/拍号", True, ["S5CTX-21"], "I-09-SIGNATURE-SCOPE", "aligned_with_resolution"),
    ("C-G4", "G2-C", "field:tempo_map", "tempo/rehearsal/harmony 只收已核事实", "decision", "tempo/rehearsal/harmony", True, ["S5CTX-22"], "I-08-EMPTY-PROOF-CARRIER", "aligned_with_resolution"),
    ("C-G5", "G2-C", "field:unparsed_nodes", "缺原片段/路径/顺序即阻塞", "decision", "unparsed_nodes", True, ["S5CTX-23"], None, "aligned"),
    ("C-G6", "G2-C", "planned:S5CTX-26", "页/系统/小节顺序、覆盖、重复/缺页校验", "decision", "覆盖", False, ["S5CTX-26"], "I-10-ORDER-COVERAGE-TEXT", "aligned_with_resolution"),
    ("C-G7", "G2-C", "planned:S5CTX-27", "五条accidental观察不被当最终alter/显示号自动写入", "decision", "观察", False, ["S5CTX-27"], "I-12-OBSERVATION-AUTOWRITE-TEXT", "aligned_with_resolution"),
    ("C-G8", "G2-C", "planned:S5CTX-28", "可空的事件属性若上游有内容或有观测，不得静默丢弃", "decision", "可空属性", True, ["S5CTX-28"], None, "aligned"),
    ("C-G9", "G2-C", "v57_md_section3:harmonies", "合法省略不等于已证原谱没有和弦", "decision", "harmony", True, ["S5CTX-22", "S5CTX-28"], "I-14-HARMONIES-OPTIONAL", "aligned_with_resolution"),
]
assert len(CLAUSES) == 28

v57_all = v57_md + "\n" + json.dumps(v57, ensure_ascii=False)
v60_decision_text = {did: d["policy_question"] + "\n" + d["recommended_option"] + "\n" + d["if_not_approved"] for did, d in items.items()}
v60_probe_text = {}
for r in v60["probe_rows"]:
    cur = v60_probe_text.setdefault(r["decision_id"], "")
    v60_probe_text[r["decision_id"]] = cur + "\n" + r["policy_question"] + "\n" + r["recommended_option"] + "\n" + r["if_not_approved"]

clause_rows = []
for cid, did, ref, v57_needle, where, token, expect_present, tests, issue, status in CLAUSES:
    assert v57_needle in v57_all, (cid, v57_needle)
    hay = v60_decision_text[did] if where == "decision" else v60_probe_text.get(did, "")
    assert (token in hay) is expect_present, (cid, token, where, expect_present)
    for t in tests:
        assert t in items[did]["v57_tests"], (cid, t, did)
    assert (issue is None) == (status == "aligned"), (cid, issue, status)
    if issue is not None:
        assert issue in issue_by_id and did in issue_by_id[issue]["decision_ids"], (cid, issue, did)
    clause_rows.append({
        "clause_id": cid,
        "decision_id": did,
        "v57_reference": ref,
        "v57_needle": v57_needle,
        "v60_evidence_scope": where,
        "v60_token": token,
        "v60_token_expected_present": expect_present,
        "planned_tests": tests,
        "issue_id": issue,
        "status": status,
    })

# extra proofs for the text/test gaps this audit reports
measure_number_plans = [t for t in planned.values()
                        if any(k in t["expectation"] for k in ["显示小节号", "measure.number", "measures[].number", "Score.number"])]
assert measure_number_plans == []
assert "覆盖" not in v60_decision_text["G2-C"]
assert "观察" not in v60_decision_text["G2-C"]
assert "harmonies" not in [f["field"] for f in v57["proposal"]["field_sources"]]
harmony_probe_ids = [r["probe_id"] for r in v60["probe_rows"]
                     if "harmony" in (r["policy_question"] + r["recommended_option"]).lower()]
assert harmony_probe_ids == ["P22-tempo-on-missing-measure"]
assert all("harmony" not in r["probe_id"].lower() for r in v60["probe_rows"])

status_counts = {}
for r in clause_rows:
    status_counts[r["status"]] = status_counts.get(r["status"], 0) + 1
assert status_counts == {
    "aligned": 12, "aligned_with_resolution": 14,
    "superseded_by_user_directive": 1, "mapped_test_gap": 1,
}, status_counts

items_after_directives = []
for did in items:
    its = sorted({i["id"] for i in ISSUES if did in i["decision_ids"]})
    items_after_directives.append({
        "id": did,
        "title": items[did]["title"],
        "v60_historical_status": items[did]["status"],
        "whole_item_explicitly_approved_by_user_reply": False,
        "waiting_for_user_reply": False,
        "direction": "user_directed_standard_convention_and_existing_contract",
        "user_directive_applied": ["UC-01"] if did == "G1-B" else [],
        "issues_to_apply": its,
        "planned_tests_followed": items[did]["v57_tests"],
    })

report = {
    "audit_id": "v21.203.s5.checklist-proposal-consistency/61",
    "date": "2026-12-22",
    "status": "read_only_consistency_closure_with_user_convention_directive_not_implemented",
    "disclaimer": "Read-only audit only. No KMP/CLI/contract/rule/producer/model/product change, no S5/KMP/CLI test executed, no Gradle, no Score/AcceptedPage/evidence bundle produced. v60 remains historical evidence. The 15 findings are closed for planning under the user's 2026-12-22 directive (use standard convention; do not ask back) and existing contracts; implementation is still pending.",
    "bindings": {
        "v57_report_sha256": V57_SHA, "v57_proposal_doc_sha256": V57_MD_SHA,
        "v58_report_sha256": V58_SHA, "v59_report_sha256": V59_SHA,
        "v60_report_sha256": V60_SHA, "v60_checklist_doc_sha256": V60_MD_SHA,
        "v60_script_sha256": V60_PY_SHA,
        "v57_status": v57["status"], "v58_status": v58["status"],
        "v59_status": v59["status"], "v60_status": v60["status"],
    },
    "user_directives": USER_DIRECTIVES,
    "decision_items": items_after_directives,
    "summary": {
        "decision_items_total": 7,
        "items_waiting_for_user_reply": 0,
        "user_questions_raised_by_this_report": 0,
        "items_to_follow_user_directed_standard_convention": 7,
        "items_fully_explicitly_approved_by_item_reply": 0,
        "user_decided_subpolicy_tuning": True,
        "tuning_policy_implemented": False,
        "issues_found": len(ISSUES),
        "issues_needing_user_reply": 0,
        "issues_resolved_for_next_spec_or_test_plan": len(ISSUES),
        "issues_by_kind": {k: sum(1 for i in ISSUES if i["kind"] == k)
                           for k in sorted({i["kind"] for i in ISSUES})},
        "policy_clauses_checked": len(CLAUSES),
        "policy_clause_status_counts": status_counts,
        "v57_planned_tests_total": 30,
        "v57_tests_assigned_to_one_or_more_policy_items": len(assigned),
        "v57_tests_not_owned_by_one_policy_item": unassigned,
        "v57_tests_assigned_to_two_policy_items": multi,
        "v57_planned_tests_still_unexecuted": 30,
        "new_test_plans_needed_identified": ["measure.number display-name mapping", "harmonies optional/unknown coverage"],
        "s5_tests_executed_this_round": 0,
        "new_kmp_or_cli_tests_this_round": 0,
        "gradle_ran": False,
        "implementation_done_this_round": 0,
        "code_changed": False,
        "next_step": "按 v61 的 15 项惯例处理写成 S5 可实施规格并开始实现纯 KMP 前置校验/上下文与补测试；不修改冻结 Score/Event/LineResult 契约，不再就常规口径问用户。",
    },
    "test_mapping": {
        "all_planned_tests_total": 30,
        "assigned_tests_total": len(assigned),
        "assigned_tests": sorted(assigned),
        "tests_for_multiple_items": [{"test_id": t, "decision_ids": ds} for t, ds in sorted(multi.items())],
        "cross_cutting_tests_without_single_policy_owner": unassigned_rows,
    },
    "policy_clauses": clause_rows,
    "issues": ISSUES,
}
print(json.dumps(report, ensure_ascii=False, sort_keys=True, separators=(",", ":")))
