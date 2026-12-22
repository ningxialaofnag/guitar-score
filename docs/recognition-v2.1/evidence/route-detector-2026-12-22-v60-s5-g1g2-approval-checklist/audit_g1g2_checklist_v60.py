#!/usr/bin/env python3
"""v60 read-only G1/G2 approval checklist for the 25 v59-NEW schema blind spots.

Reads two already-committed read-only evidence reports (v59 blind-spot mapping, v57 explicit
context proposal), binds their SHA-256, and joins each v59-NEW probe to:
  * one of the seven v57 decision items G1-A..D / G2-A..C,
  * a policy question, a recommended option, the fail-closed behaviour if NOT approved,
  * the v57 planned test (still unexecuted) it belongs to.

This is a decision-request document only. It approves nothing, implements nothing, runs no
S5 test, creates no Score, calls no model. Deterministic single-line JSON on stdout; stdlib only.
"""
from __future__ import annotations

import hashlib
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[4]
V59 = ROOT / "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v59-s5-blindspot-validator-map/blindspot-validator-map-v59.json"
V57 = ROOT / "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v57-s5-explicit-context-proposal/explicit-context-proposal-v57.json"
V59_SHA = "8aa3dfe156fdac5a7a3e08b9e8d2fbe4b166ec9a025355bff334ffd85cd5a973"
V57_SHA = "471f52a372d0f99b3d80481cc83319c4167dae2590e80ed21712f27ea91155b8"


def sha(p: Path) -> str:
    return hashlib.sha256(p.read_bytes()).hexdigest()


assert sha(V59) == V59_SHA and sha(V57) == V57_SHA
v59 = json.loads(V59.read_text(encoding="utf-8"))
v57 = json.loads(V57.read_text(encoding="utf-8"))
assert v59["status"] == "read_only_existing_validator_mapping_not_s5_implementation_or_acceptance"
assert v57["status"] == "read_only_proposal_only_not_approved_not_implemented"
assert v57["proposal"]["approved"] is False and v57["proposal"]["implemented"] is False
planned = {t["id"]: t for t in v57["planned_tests_not_executed"]}
assert len(planned) == 30 and all(t["executed"] is False and t["passed"] is None for t in planned.values())
assert v57["executed_new_tests"] == 0

new_probes = [r for r in v59["probe_rows"]
              if r["v58_role"] == "schema_blind_spot" and r["mapping_pool"] == "NEW"]
assert len(new_probes) == 25 and v59["summary"]["existing_validator_not_flagged"] == 25
new_ids = {r["probe_id"] for r in new_probes}
probe_by_id = {r["probe_id"]: r for r in new_probes}

# ── seven v57 decision items, recommended options only (all pending, not approved) ─────────
DECISIONS = [
    {
        "id": "G1-A", "scope": "G1", "title": "身份、说明与来源",
        "policy_question": "score_id、score_revision、meta、source 各自由谁显式提供？本 OMR 路径的来源、真实资产哈希与历史时间戳如何才算已证？",
        "recommended_option": "全部由宿主/调用方显式提供：score_id 缺失/空拒绝且不由页号/标题/时间/随机补；score_revision 显式整数≥1、纯装配不自增；meta 整对象缺失拒绝、已提供字段可为 null、OCR 标题不写入；本 OMR 路径 source.provenance 只接受 omr（及批准的真实导入事实），raw_assets 的 file_ref/sha256/尺寸由宿主对真实源文件核对字节哈希；revision_history 时间戳由宿主给并严格按 RFC3339 UTC 解析。",
        "if_not_approved": "维持现状 fail-closed：ScoreAssembler 仍只能 score=null，不产正式 Score；对无显式来源/未核实的字段逐项拒绝并保留待决，不用模型输出、页号、标题、假哈希或缺失当已证。",
        "v57_tests": ["S5CTX-05", "S5CTX-06", "S5CTX-07", "S5CTX-08", "S5CTX-16"],
        "probe_ids": ["P05-id-looks-like-page", "P06-revision-high-empty-history", "P07-title-arbitrary-string",
                      "P08-provenance-import", "P08-asset-valid-shape"],
    },
    {
        "id": "G1-B", "scope": "G1", "title": "乐器设置、编配与音高换算",
        "policy_question": "定弦/变调夹/TPQ/parts 如何显式给出？书写音高怎样换算成发声音高、是否默认低八度？",
        "recommended_option": "tuning 用批准的预设或显式完整六弦快照，未知 tuning_id 拒绝不回退 standard，弦号 1..6 唯一且快照自洽；capo 显式（0 才表示无）；TPQ 显式 24..3840 不自动选 480/960；parts 是真实编配，part_id 唯一、voice.part_id 必须存在，不按页数或默认古典吉他合成；书写→发声采用 v57 建议 soundingMidi = writtenMidi + explicitWrittenToSoundingSemitones + capo（offset 按声部显式且不含 capo、不默认 -12、MIDI 0..127），step/alter/octave/pitch_name 保持书写侧，pitch_name 由书写拼写规范生成/核对，不从模型音名字符串或发声 MIDI 反推。",
        "if_not_approved": "不实现任何换算或默认设置，不产 Score；未知定弦、重复/悬空 part、缺换算政策或 MIDI 与书写不一致均拒绝并保留待决，不回退标准定弦、不加两次八度/capo、不合成默认声部。",
        "v57_tests": ["S5CTX-09", "S5CTX-10", "S5CTX-11", "S5CTX-12", "S5CTX-13"],
        "probe_ids": ["P09-tuning-unknown-id", "P09-tuning-duplicate-string-id", "P12-parts-duplicate-id",
                      "P12-voice-dangling-part", "P13-wrong-octave-in-range", "P13-name-disagrees-step"],
    },
    {
        "id": "G1-C", "scope": "G1", "title": "时钟：有理数时值与已证小节时序",
        "policy_question": "quarter=1 的精确有理时值/时刻如何变成 tick？小节 start_tick/duration_ticks 从哪里来？",
        "recommended_option": "TICK：显式 TPQ 下 分母×tick = 分子×TPQ，必须整除、不可整除拒绝不四舍五入，装饰音 duration_tick=0；MEASURE_CLOCK：小节起点/时长来自已证真实小节时序与弱起，累计连续，不由拍号、最大事件结束时刻或空白时长猜。",
        "if_not_approved": "不实现 tick 换算、不采信无来源小节时序，不产 Score；政策未批、不可整除、首小节起点非已证起点或时序中断均拒绝并保留待决，不取整、不按拍号补弱起。",
        "v57_tests": ["S5CTX-14", "S5CTX-15"],
        "probe_ids": ["P14-rounded-looking-integer", "P15-first-measure-starts-999"],
    },
    {
        "id": "G1-D", "scope": "G1", "title": "版本常量、初始历史与显示小节号",
        "policy_question": "Score.version 是否由 core MODEL_VERSION 常量派生？初次 revision_history 是否允许显式空或必须一条真实记录？显示小节号→number 如何映射？",
        "recommended_option": "接受 version=MODEL_VERSION 由 A0 派生、不从识别输出抄；revision_history 只收宿主真实历史或真实首次创建记录，建议允许显式空历史但必须能区分「缺输入」，坏时间戳拒绝；显示小节号到 Score.number 的映射须有已证来源（不凭排版文本推断）。",
        "if_not_approved": "不固化版本派生、不补造历史记录或时间戳、不定义猜的显示号映射，不产 Score；version 非已批常量、坏时间戳、历史政策未批时拒绝并保留待决。",
        "v57_tests": ["S5CTX-04", "S5CTX-16"],
        "probe_ids": ["P04-other-semver", "P16-history-bad-timestamp", "P16-history-empty"],
    },
    {
        "id": "G2-A", "scope": "G2", "title": "未决/占位阻塞策略",
        "policy_question": "上游占位（时值/onset/voice 缺失）与 pending/uncertainty/violation 未决时，能否产正式 Score 或带警告草稿？",
        "recommended_option": "任何未决/占位/未识别/未映射事实都阻止正式 Score：缺失的 duration/onset/voice 不得填 0 或默认声部；pending/uncertainty/violation 原样保留、不消音。如将来要「带警告草稿」，必须另批与正式 Score 的边界且不得冒充 acceptance。",
        "if_not_approved": "维持唯一现状 fail-closed（score=null），待决项全部保留并阻止；不把占位 0 当真实时值，不把 review_status=pending 当已确认，不自动结案。",
        "v57_tests": ["S5CTX-17", "S5CTX-25"],
        "probe_ids": ["P17-placeholder-shaped-zeros", "P25-pending-review-status-accepted"],
    },
    {
        "id": "G2-B", "scope": "G2", "title": "全局唯一标识与跨页关系",
        "policy_question": "跨系统重复的局部 note_id 如何映射成全局唯一并保持引用？跨页 tie/slur 如何配对和拒绝冲突？",
        "recommended_option": "接受按宿主/系统命名空间（如页+系统+局部 id，具体形态待批）建立可追溯的全局唯一 note_id 映射，同输入同输出；同步改写 tie/slur/chord/beam 引用；重复冲突、悬空/未闭合/多义引用拒绝，不编造引用目标；跨页 tie/slur 按语义起止成对解析，两套结构仍分离（F-03）。",
        "if_not_approved": "不实现 ID 映射、不改写引用，不产 Score；局部 ID 重复或映射规则未批即拒绝并保留待决，不拼接、不随机生成、不静默覆盖（既有 ScoreValidator 不查重复 note_id）。",
        "v57_tests": ["S5CTX-20", "S5CTX-24"],
        "probe_ids": ["P24-duplicate-note-id"],
    },
    {
        "id": "G2-C", "scope": "G2", "title": "结构、标记作用域、空集合与无损账本",
        "policy_question": "空 playback_map/调号/拍号/标记集合是「已证没有」还是「未识别」？unknown 终止线、占位 4/4 或 C/Am、tempo 越界引用、空原片段、上游有内容的可选属性被丢弃如何处理？",
        "recommended_option": "必需集合为空只能是已证没有并附核验/无损账本；barline_end=unknown 或未解析阻塞；调号/拍号变更来自已核谱面并按已批作用域跨页延续，占位 4/4、C、Am 不得无来源写入；tempo/rehearsal/harmony 只收已核事实并验小节引用存在、tick 在范围内；unparsed_nodes 必须有非空原始片段、父路径、顺序、来源格式与原因，缺即阻塞；上游确有内容的可空属性必须映射，不得静默丢失，无映射进无损账本或阻塞。",
        "if_not_approved": "不把缺失/未识别默认成空或默认拍号，不丢上游内容，不产 Score；unknown 终止线、无来源占位、无核验空集合、越界标记引用、空原片段或丢失的可选属性均拒绝并保留待决。",
        "v57_tests": ["S5CTX-18", "S5CTX-19", "S5CTX-21", "S5CTX-22", "S5CTX-23", "S5CTX-26",
                      "S5CTX-27", "S5CTX-28"],
        "probe_ids": ["P18-playback-explicit-empty", "P21-default-looking-44", "P22-tempo-on-missing-measure",
                      "P22-all-mark-collections-empty", "P23-unparsed-empty-raw",
                      "P28-optional-articulation-present"],
    },
]

# ── one row per v59-NEW probe ───────────────────────────────────────────────────────────
# (decision, policy_question, recommended_option, if_not_approved, proposed_reason_label)
PROBES = {
    "P05-id-looks-like-page": ("G1-A", "score_id 必须由宿主显式给出并禁止由页号/标题补？",
        "仅接受宿主/乐谱库显式稳定标识；页号样式 p000 即使形状合法也拒绝，不由页码、标题、时间、随机数生成。",
        "不产 Score；score_id 缺失/空/无显式来源时拒绝并保留待决。", "missing_or_unproven_context:score_id"),
    "P06-revision-high-empty-history": ("G1-A", "score_revision 完全由调用方给定、装配不自增？",
        "显式整数 ≥1；装配器纯函数不自增/减；与宿主历史一致性由宿主账本核对。",
        "不产 Score；缺失/非法/无显式来源则拒绝，不自动补 1 或递增。", "missing_or_unproven_context:score_revision"),
    "P07-title-arbitrary-string": ("G1-A", "meta 的来源边界：模型 OCR 标题/作者能否写入？",
        "只收调用方显式 ScoreMeta；整对象缺失拒绝；已提供字段可为 null；OCR 标题不自动写入。",
        "不产 Score；meta 缺失或字段来自模型猜值时拒绝/待决，不从 OCR 抄。", "unproven_meta_field"),
    "P08-provenance-import": ("G1-A", "本 OMR 路径 provenance/type 是否限于真实导入事实？",
        "按本路径只接受 provenance=omr 与已批类型并记录来源；import 等需真实导入关系才可能合法。",
        "不产 Score；枚举合法但非本路径来源仍拒绝，不因过 schema 放行。", "unsupported_provenance_for_omr_path"),
    "P08-asset-valid-shape": ("G1-A", "raw_assets 的哈希/路径核到什么程度才算真实？",
        "file_ref/sha256/宽高绑定真实源文件，由宿主核对字节哈希；64 位十六进制形状不够。",
        "不产 Score；无真实源文件可核或哈希不符拒绝，不写占位 ref/假哈希。", "unverified_source_asset"),
    "P09-tuning-unknown-id": ("G1-B", "未知 tuning_id 回退标准定弦还是拒绝？",
        "只接受批准的预设或显式完整六弦快照；未知 id 拒绝不回退；快照须自洽。",
        "不产 Score；未知/缺来源拒绝，不调用旧规则静默回退 standard。", "tuning_unknown_or_unproven"),
    "P09-tuning-duplicate-string-id": ("G1-B", "定弦六弦 string_id 必须 1..6 唯一？",
        "六弦恰为 1..6 且唯一，音高/音名/标签与显式快照一致。",
        "不产 Score；重复/缺口弦号拒绝；既有 validate 不读 tuning，不能依赖它。", "tuning_snapshot_inconsistent"),
    "P12-parts-duplicate-id": ("G1-B", "parts 必须唯一且来自真实编配？",
        "至少一个 Part，part_id 唯一；来自明确编配，不按页数或默认古典吉他合成。",
        "不产 Score；重复 part_id/空 parts/无来源拒绝，不合成默认声部。", "parts_duplicate_or_unproven"),
    "P12-voice-dangling-part": ("G1-B", "voice.part_id 必须指向存在的 part？",
        "每个 voice.part_id 必须存在于 parts；staff/voice 下标由显式编配绑定。",
        "不产 Score；悬空引用拒绝；既有 validate 不查该引用。", "voice_part_reference_missing"),
    "P13-wrong-octave-in-range": ("G1-B", "pitch_midi 与书写拼写如何一致？是否默认低八度？",
        "按已批公式 soundingMidi = writtenMidi + 显式 writtenToSoundingSemitones + capo 计算核对；offset 按声部显式且不含 capo，不默认 -12；MIDI 0..127。",
        "不产 Score；政策未批或 MIDI 与书写/换算不符拒绝，不加两次八度/capo。", "policy_not_approved:written_to_sounding / sounding_pitch_mismatch"),
    "P13-name-disagrees-step": ("G1-B", "pitch_name 由谁生成？能否直接收模型音名？",
        "pitch_name 保持书写名，由 step/alter/octave 规范生成或核对；不由 sounding MIDI 反推、不直接收模型/OCR 音名字符串。",
        "不产 Score；不一致或无来源拒绝，不把模型字符串当事实。", "written_pitch_name_mismatch"),
    "P14-rounded-looking-integer": ("G1-C", "有理数时值/时刻如何转 tick？不可整除可否四舍五入？",
        "分母×tick=分子×TPQ，TPQ 显式 24..3840 不自动选；必须整除，不可整除拒绝不取整；装饰音 duration 0。",
        "不产 Score；政策未批或不可整除拒绝，不四舍五入、不自动选 480/960。", "policy_not_approved:tick_conversion / tick_not_integral"),
    "P15-first-measure-starts-999": ("G1-C", "小节 start_tick/duration_ticks 从哪来？能否按拍号或最大事件时刻推定？",
        "来自已证小节真实时序与时长（含弱起），累计连续；不由拍号、最大事件结束时刻或空白时长猜值。",
        "不产 Score；首小节起点非已证起点或时序无来源拒绝；既有弱起豁免不是来源证明。", "unproven_measure_clock / measure_clock_not_contiguous"),
    "P04-other-semver": ("G1-D", "Score.version 是否只能取 core 的 MODEL_VERSION？",
        "批准 version=MODEL_VERSION 由 A0 常量派生、不从识别输出抄；其他 semver 拒绝。",
        "不固化版本派生、不产 Score；version≠已批常量或政策未批拒绝，不因形状合法接受。", "policy_not_approved:model_version_constant"),
    "P16-history-bad-timestamp": ("G1-D", "revision_history 时间戳由谁给、格式如何验？",
        "只收宿主真实修订历史；timestamp_utc 严格按 RFC3339 UTC 解析，不依赖本机缺失的 schema format 检查器。",
        "不产 Score；坏时间戳/无宿主来源拒绝，不造时间、不因 schema 注解放行。", "invalid_history_timestamp / unproven_history"),
    "P16-history-empty": ("G1-D", "初次创建 revision_history 是否允许显式空？",
        "建议允许显式空历史但必须与「缺输入」分开；若要求首次一条则只收真实创建记录——按待批政策。",
        "不产 Score；历史缺失或政策未批拒绝，不自动补造一条。", "policy_not_approved:initial_revision_history"),
    "P17-placeholder-shaped-zeros": ("G2-A", "上游 duration/onset/voice 缺失时填 0/默认声部还是阻塞？",
        "阻塞：不得把缺失/占位填成 0/默认 voice 0/staff 0；保留显式缺失凭据与未决。",
        "不产 Score；占位/缺失拒绝，不把 0 当已核时值。", "placeholder_numeric_default / missing_rhythm_context"),
    "P25-pending-review-status-accepted": ("G2-A", "pending/uncertainty/violation 未决时能否产正式 Score？",
        "必须阻止正式 Score；未决原样保留不消音；带警告草稿须另批边界且不得冒充 acceptance。",
        "维持 fail-closed（score=null）；pending/未决项保留并阻止，不把 review_status=pending 当已确认。", "unresolved_items_present"),
    "P24-duplicate-note-id": ("G2-B", "重复局部 note_id 如何映射为全局唯一并改写引用？",
        "按宿主/系统命名空间建立可追溯全局唯一 note_id（形态待批），同输入同输出；同步改写 tie/slur/chord/beam 引用；冲突/悬空拒绝不编造目标。",
        "不产 Score；重复 ID 或映射冲突拒绝，不拼接、不随机、不静默覆盖；既有 validate 不报重。", "duplicate_note_id / unapproved_id_namespace"),
    "P18-playback-explicit-empty": ("G2-C", "playback_map 为空表示无反复还是未识别？",
        "任一 barline_end=unknown 或未解析即阻塞；repeats/voltas/jumps 空只表示已证没有；只映射已验证结构。",
        "不产 Score；unknown 终止线或空集合无核验账本拒绝，不从缺失推断无反复。", "playback_unverified_or_unknown_barline"),
    "P21-default-looking-44": ("G2-C", "无来源拍号时能否写占位 4/4（或 C/Am）？",
        "拍号/调号变更来自已核谱面并按已批作用域跨页延续；占位 4/4、C、Am 不得无来源写入。",
        "不产 Score；无来源默认拍号拒绝；既有 validate 对 0 号短小节弱起豁免不报。", "unproven_time_signature_source"),
    "P22-tempo-on-missing-measure": ("G2-C", "tempo/rehearsal/harmony 能否带不存在小节引用？",
        "只收已核速度/排练/和弦事实，并校验 measure_index 引用存在、tick 在范围内、来源可追溯。",
        "不产 Score；越界小节引用或来源缺失拒绝；既有 validate 不读 tempo_map。", "unverified_tempo_or_mark_reference"),
    "P22-all-mark-collections-empty": ("G2-C", "空 tempo/rehearsal/调号标记集合如何证明是真没有？",
        "空集合只能配已完成的核验/无损账本表示已证没有；缺 producer/未识别不算空。",
        "不产 Score；无法证明已证空时拒绝，不把缺失当空。", "empty_collection_unproven"),
    "P23-unparsed-empty-raw": ("G2-C", "unparsed_nodes 要带什么才算无损保留？",
        "必须有非空原始片段、父路径、顺序、来源格式、原因；无法映射的文字/符号/属性进无损账本，缺原片段即阻塞。",
        "不产 Score；空/缺原片段或漏节点拒绝；既有 validate 不读 unparsed_nodes。", "unparsed_loss_incomplete"),
    "P28-optional-articulation-present": ("G2-C", "上游有内容的可选属性是否允许静默丢弃？",
        "上游确有内容或观测时必须映射到对应字段，不得静默省略；无映射须进无损账本或阻塞。",
        "不产 Score；可选属性丢失/无法映射拒绝，不把 schema 允许缺省当可丢。", "optional_content_dropped"),
}
assert set(PROBES) == new_ids, (new_ids ^ set(PROBES))

dec_by_id = {d["id"]: d for d in DECISIONS}
assert len(dec_by_id) == 7
decision_probe_ids = [p for d in DECISIONS for p in d["probe_ids"]]
assert len(decision_probe_ids) == 25 and set(decision_probe_ids) == new_ids
for d in DECISIONS:
    assert d["scope"] == d["id"][:2]
    for t in d["v57_tests"]:
        assert t in planned, (d["id"], t)
    for p in d["probe_ids"]:
        assert PROBES[p][0] == d["id"], (d["id"], p)

rows = []
for pid in sorted(new_ids, key=lambda p: (probe_by_id[p]["test_id"], p)):
    decision, q, rec, ifnot, labels = PROBES[pid]
    p = probe_by_id[pid]
    assert p["test_id"] in dec_by_id[decision]["v57_tests"], (pid, p["test_id"], decision)
    assert p["existing_validate_flagged"] is False
    rows.append({
        "probe_id": pid,
        "test_id": p["test_id"],
        "decision_id": decision,
        "decision_title": dec_by_id[decision]["title"],
        "policy_question": q,
        "recommended_option": rec,
        "if_not_approved": ifnot,
        "proposed_reason_labels_not_implemented": labels,
        "v57_test_expectation": planned[p["test_id"]]["expectation"],
        "v57_test_executed": planned[p["test_id"]]["executed"],
        "v59_existing_validator_flagged": p["existing_validate_flagged"],
        "v59_gap_requirement": p["s5_or_host_requirement"],
    })
assert len(rows) == 25

items = []
for d in DECISIONS:
    items.append({
        "id": d["id"], "scope": d["scope"], "title": d["title"],
        "status": "pending_user_approval", "approved_by_this_report": False, "implemented": False,
        "policy_question": d["policy_question"], "recommended_option": d["recommended_option"],
        "if_not_approved": d["if_not_approved"],
        "probe_ids": d["probe_ids"], "probe_count": len(d["probe_ids"]),
        "v57_tests": d["v57_tests"],
    })

scopes = {}
for d in DECISIONS:
    scopes.setdefault(d["scope"], {"decision_items": 0, "probes": 0})
    scopes[d["scope"]]["decision_items"] += 1
    scopes[d["scope"]]["probes"] += len(d["probe_ids"])
assert scopes == {"G1": {"decision_items": 4, "probes": 16}, "G2": {"decision_items": 3, "probes": 9}}

report = {
    "audit_id": "v21.203.s5.g1g2-approval-checklist/60",
    "date": "2026-12-22",
    "status": "read_only_decision_request_checklist_not_approved_not_implemented",
    "disclaimer": "Checklist only. None of G1-A..D / G2-A..C is approved here; approval can only come from the user's "
                  "explicit reply. All 25 rows are v59 NEW synthetic schema-blind-spot probes (existing validator "
                  "reports nothing). Proposed reason labels are design suggestions, NOT implemented codes. "
                  "No S5 test is executed, no Score produced, no code/contract changed.",
    "bindings": {
        "v59_report_sha256": V59_SHA,
        "v57_report_sha256": V57_SHA,
        "v59_status": v59["status"],
        "v57_status": v57["status"],
    },
    "summary": {
        "new_blind_spot_probes_checklisted": 25,
        "decision_items_pending": 7,
        "decision_items_approved": 0,
        "decision_items_implemented": 0,
        "scope_probe_counts": {"G1": 16, "G2": 9},
        "scope_decision_item_counts": {"G1": 4, "G2": 3},
        "v57_planned_tests_total": 30,
        "v57_planned_tests_still_unexecuted": 30,
        "s5_tests_executed_this_round": 0,
        "new_kmp_or_cli_tests_this_round": 0,
        "gradle_ran": False,
        "approval_state": "all_pending_user_reply",
        "plain_question": "是否批准 G1-A..G1-D、G2-A..G2-C 的建议口径（可逐项批准/驳回/改口径）？未批项保持 fail-closed、不实现。",
    },
    "decision_items": items,
    "probe_rows": rows,
}
print(json.dumps(report, ensure_ascii=False, sort_keys=True, separators=(",", ":")))
