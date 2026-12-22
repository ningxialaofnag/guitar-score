#!/usr/bin/env python3
"""v49 read-only audit: Q-06 options, existing S4 guards, and decision-conditioned tests.

Reads current KMP source files, the observation contract notes, and the frozen v48
audit JSON. Does not import/execute KMP, run a model, call the network, or write any
source/result/Score/evidence data other than this deterministic audit report.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import re
from collections import Counter
from pathlib import Path
from typing import Any

ROOT = Path(__file__).resolve().parents[4]
EVIDENCE_DIR = Path(__file__).resolve().parent
DEFAULT_OUTPUT = EVIDENCE_DIR / "q06-s4-guard-matrix-v49.json"

S4_ENGINE = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngine.kt"
S4_TYPES = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/S4VerificationTypes.kt"
RED_POINTS = "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/verify/RedPoints.kt"
S4_TEST = "core/recognition/src/commonTest/kotlin/com/guitarscore/core/recognition/verify/S4VerificationEngineTest.kt"
CONTRACT_README = "contracts/recognition/README.md"
V48_JSON = "docs/recognition-v2.1/evidence/route-detector-2026-12-22-v48-accidental-s4-routing-audit/s4-accidental-routing-audit.json"

INPUT_PATHS = [S4_ENGINE, S4_TYPES, RED_POINTS, S4_TEST, CONTRACT_README, V48_JSON]


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def load_text(rel: str) -> str:
    return (ROOT / rel).read_text(encoding="utf-8")


def line_of(text: str, needle: str) -> int:
    hits = [i for i, line in enumerate(text.splitlines(), 1) if needle in line]
    if len(hits) != 1:
        raise AssertionError(f"expected exactly one line containing {needle!r}, got {hits}")
    return hits[0]


def lines_of(text: str, needle: str) -> list[int]:
    hits = [i for i, line in enumerate(text.splitlines(), 1) if needle in line]
    if not hits:
        raise AssertionError(f"missing expected source anchor {needle!r}")
    return hits


def compact(s: str) -> str:
    return " ".join(s.strip().split())


def block_after(text: str, start_needle: str, end_needle: str) -> str:
    start = text.index(start_needle)
    end = text.index(end_needle, start)
    return text[start:end]


def anchored(rel: str, text: str, needle: str, *, line: int | None = None) -> dict[str, Any]:
    actual = line if line is not None else line_of(text, needle)
    return {"file": rel, "line": actual, "snippet": compact(needle)}


def audit_static() -> dict[str, Any]:
    engine = load_text(S4_ENGINE)
    types = load_text(S4_TYPES)
    red_points = load_text(RED_POINTS)
    tests = load_text(S4_TEST)
    contract = load_text(CONTRACT_README)

    patch_block = block_after(types, "sealed interface S4Patch {", "/** 单次模型调用实际发生的账目")
    variants = re.findall(r"data class (\w+)\s*\(", patch_block)
    assert variants == ["ReplaceEvent", "InsertEvent", "RemoveEvent", "RemoveUnknownSymbol"], variants
    observation_patch_variants = [v for v in variants if "Observation" in v]
    assert observation_patch_variants == []

    trigger_block = block_after(red_points, "data class RedPointTrigger(", "data class RedPoint(")
    trigger_fields = re.findall(r"^\s*val (\w+):", trigger_block, flags=re.MULTILINE)
    assert trigger_fields == [
        "source", "referenceId", "severity", "message", "eventId", "measure", "ruleCode",
    ], trigger_fields
    assert "details" not in trigger_block

    replace_guard = 'it.noteSubjectsOnly && replacement.kind != "note"'
    replace_guard_line = line_of(engine, replace_guard)
    replace_block = block_after(engine, "val observationBlocker = line.observations.firstOrNull {", "val beforeAll = eventFields(original)")
    assert replace_guard in replace_block
    assert "observationBlocker" in replace_block

    remove_guard_line = line_of(engine, "val observationRefs = line.observations.filter { patch.eventId in it.eventIds }")
    remove_block = block_after(engine, "val observationRefs = line.observations.filter { patch.eventId in it.eventIds }", "val removed = matches.single().value")
    assert "if (observationRefs.isNotEmpty())" in remove_block
    assert "不能删除；需显式 observation 补丁" in remove_block

    rfp_branch_line = line_of(engine, "VerificationAction.RULE_FALSE_POSITIVE -> {")
    rfp_block_start = engine.index("VerificationAction.RULE_FALSE_POSITIVE -> {")
    rfp_block_end = engine.index("VerificationAction.CORRECTED -> {", rfp_block_start)
    rfp_block = engine[rfp_block_start:rfp_block_end]
    required_rfp = [
        'if (redPoint.triggers.isEmpty() || redPoint.triggers.any { it.source != RedPointSource.S3_VIOLATION })',
        'if (redPoint.triggers.any { it.referenceId.isNullOrBlank() })',
        'val matched = currentViolations.filter { v ->',
        'val ids = matched.map { it.id }.distinct()',
        'val fingerprints = matched.map { fingerprint(it) }.distinct()',
        'suppressedViolationIds = ids,',
        'suppressedFingerprints = fingerprints,',
    ]
    for needle in required_rfp:
        assert needle in rfp_block, needle
    assert "workingLine" not in rfp_block and "newLine" not in rfp_block

    trigger_match_line = line_of(engine, "private fun triggerMatchesViolation(t: RedPointTrigger, v: Violation): Boolean =")
    trigger_match_block = block_after(engine, "private fun triggerMatchesViolation(t: RedPointTrigger, v: Violation): Boolean =", "private fun eventFields(")
    assert "t.ruleCode == v.code" in trigger_match_block
    assert "t.measure == v.measure" in trigger_match_block
    assert 't.message == "${v.code} ${v.message}"' in trigger_match_block
    assert "details" not in trigger_match_block

    coarse_code_measure = 'if (violations.any { it.code == code && (t.measure == null || it.measure == t.measure) }) return false'
    coarse_lines = lines_of(engine, coarse_code_measure)
    assert len(coarse_lines) == 2, coarse_lines
    resolved_line, triggers_resolved_line = coarse_lines

    # Confirm the collector passes only selected Violation fields to trigger/Candidate.
    collector_s3 = block_after(red_points, "for (v in input.violations) {", "for (line in input.lines) {")
    assert "referenceId = v.id" in collector_s3
    assert "message = \"${v.code} ${v.message}\"" in collector_s3
    assert "ruleCode = v.code" in collector_s3
    assert "v.details" not in collector_s3

    contract_obs_lines = {}
    for label, needle in [
        ("semantics", "**语义**：`measures[].events[]` 仍是最终语义权威"),
        ("O-05", "**O-05 生命周期**：S4 尚未允许修改/删除 observation"),
        ("O-06", "**O-06 引用主体**"),
        ("consistency", "**一致性**：JSON Schema 只做结构/范围"),
    ]:
        contract_obs_lines[label] = anchored(CONTRACT_README, contract, needle)

    test_names = {
        "removeReferencedEvent": "fun removeEventReferencedByObservationIsRejectedAndLeavesLineUnchanged()",
        "replaceWithRest": "fun replaceReferencedNoteWithRestIsRejectedByObservationSubjectGuard()",
        "unrelatedEventPreserved": "fun unrelatedBarreObservationSurvivesAcceptedRemoveEvent()",
    }
    test_anchors = {key: anchored(S4_TEST, tests, name) for key, name in test_names.items()}

    return {
        "s4_patch_whitelist": {
            **anchored(S4_TYPES, types, "sealed interface S4Patch {", line=line_of(types, "sealed interface S4Patch {")),
            "variants": variants,
            "observation_patch_variants": observation_patch_variants,
            "supports_observation_mutation_or_delete": False,
        },
        "redpoint_trigger_fields": {
            "fields": trigger_fields,
            "has_details_field": False,
            "anchor": anchored(RED_POINTS, red_points, "data class RedPointTrigger("),
        },
        "collector_drops_violation_details": {
            "details_forwarded": False,
            "anchor": anchored(RED_POINTS, red_points, "for (v in input.violations) {"),
            "reference_id_forwarded": "v.id",
            "message_forwarded": "${v.code} ${v.message}",
        },
        "replace_event_observation_guard": {
            "anchor": anchored(S4_ENGINE, engine, replace_guard, line=replace_guard_line),
            "condition": replace_guard,
            "blocks": "only replacement.kind != note for a referenced note-only observation",
            "does_not_guard": (
                "alter/step/octave/duration/dots/voice/staff/other note fields while replacement.kind stays note; "
                "it also does not reject changing a note to satisfy an observation"
            ),
        },
        "remove_event_observation_guard": {
            "anchor": anchored(S4_ENGINE, engine, "val observationRefs = line.observations.filter { patch.eventId in it.eventIds }", line=remove_guard_line),
            "blocks": "removing any event referenced by any observation",
            "test": test_anchors["removeReferencedEvent"],
        },
        "replace_note_with_rest_guard": {
            "matches_replace_guard": True,
            "test": test_anchors["replaceWithRest"],
        },
        "unrelated_remove_event": {
            "expected": "allowed if normal revalidation passes; observation is preserved",
            "test": test_anchors["unrelatedEventPreserved"],
        },
        "rule_false_positive_branch": {
            "anchor": anchored(S4_ENGINE, engine, "VerificationAction.RULE_FALSE_POSITIVE -> {", line=rfp_branch_line),
            "required_conditions": required_rfp,
            "accepts_without_line_change": True,
            "records": ["attempt.outcome=rule_false_positive", "resolved=true", "suppressedViolationIds", "suppressedFingerprints"],
            "no_subrule_guard": True,
        },
        "trigger_identity": {
            "suppression_match": {
                "anchor": anchored(S4_ENGINE, engine, "private fun triggerMatchesViolation(t: RedPointTrigger, v: Violation): Boolean =", line=trigger_match_line),
                "uses": ["ruleCode", "measure", "severity", "message"],
                "details_used": False,
            },
            "group_resolution_match": {
                "anchors": [
                    anchored(S4_ENGINE, engine, coarse_code_measure, line=resolved_line),
                    anchored(S4_ENGINE, engine, coarse_code_measure, line=triggers_resolved_line),
                ],
                "uses": ["ruleCode", "measure"],
                "subrule_or_observation_id_used": False,
            },
            "structured_consistency_marker_available_to_s4": False,
        },
        "contract_observation_clauses": contract_obs_lines,
        "existing_guard_tests": test_anchors,
    }


def audit_v48(data: dict[str, Any]) -> dict[str, Any]:
    originals = data["baseline_originals"]
    assert len(originals) == 4
    baseline = []
    for o in originals:
        v = o["validation"]
        e = o["engine"]
        baseline.append({
            "system_id": o["system_id"],
            "events": o["events"],
            "uncertainties": o["uncertainties"],
            "observations": o["observations"],
            "legacy_r04": v["legacy_r04_count"],
            "new_rule_r04": v["new_rule_count"],
            "red_points": e["initial_red_points"],
            "calls": e["calls"],
            "pending": e["pending_count"],
            "fully_resolved": e["fully_resolved"],
            "working_line_changed": e["working_line_changed"],
            "observations_unchanged": e["observations_unchanged"],
        })
    assert [b["legacy_r04"] for b in baseline] == [3, 7, 4, 0]
    assert [b["new_rule_r04"] for b in baseline] == [0, 0, 0, 0]

    counterfactual = data["counterfactual_alter_probes_always_uncertain"] + data["counterfactual_glyph_probes_always_uncertain"]
    assert len(counterfactual) == 10
    legacy_counts = [c["new_rule_group_legacy_r04_trigger_count"] for c in counterfactual]
    trigger_counts = [c["new_rule_group_trigger_count"] for c in counterfactual]
    group_ids = {c["new_rule_group_id"] for c in counterfactual}
    widths = sorted({c["new_rule_group"]["crop"]["width"] for c in counterfactual})
    counterfactual_summary = {
        "cases": len(counterfactual),
        "all_route_into_existing_r04_group": all(c["new_rule_group_id_equals_baseline_legacy_group"] for c in counterfactual),
        "all_share_baseline_bbox_crop": all(c["new_rule_group_equals_baseline_crop"] and c["crop_equality"] for c in counterfactual),
        "all_measure_zero": all(c["new_rule_group"]["measure"] == 0 for c in counterfactual),
        "all_group_event_id_null": all(c["new_rule_group"]["event_id"] is None for c in counterfactual),
        "all_new_trigger_event_id_null": all(c["new_trigger"]["event_id"] is None for c in counterfactual),
        "all_new_observation_ids_only_in_message": all(c["new_trigger_message_contains_observation_id"] for c in counterfactual),
        "legacy_r04_trigger_counts": legacy_counts,
        "group_trigger_counts": trigger_counts,
        "distinct_group_ids": sorted(group_ids),
        "crop_widths_px": widths,
    }

    fp_records = data["scripted_action_probes"]["alter_false_positive_new_rule"] + data["scripted_action_probes"]["glyph_false_positive_new_rule"]
    fix_records = data["scripted_action_probes"]["alter_fix_target_to_glyph"] + data["scripted_action_probes"]["glyph_fix_target_to_glyph"]
    assert len(fp_records) == len(fix_records) == 10

    fp_summary = {
        "cases": len(fp_records),
        "target_groups_resolved_after": sum(1 for r in fp_records if r["target_group_engine"]["resolved_after"]),
        "new_rule_still_active_after": sum(1 for r in fp_records if r["target_group_engine"]["new_rule_violations_active_after"]),
        "old_plus_new_trigger_ids_suppressed": [],
        "working_line_changed": sum(1 for r in fp_records if r["engine"]["working_line_changed"]),
        "observations_changed": sum(1 for r in fp_records if not r["engine"]["observations_unchanged"]),
        "whole_system_fully_resolved": sum(1 for r in fp_records if r["engine"]["fully_resolved"]),
        "suppression_ids_equal_entire_trigger_group": 0,
    }
    for r in fp_records:
        triggers = r["target_group"]["triggers"]
        suppressed = set(r["engine"]["false_positive_ids"])
        fp_summary["old_plus_new_trigger_ids_suppressed"].append(len(suppressed))
        if suppressed == {t["reference_id"] for t in triggers}:
            fp_summary["suppression_ids_equal_entire_trigger_group"] += 1
        assert r["target_group_engine"]["resolved_after"] is True
        assert r["target_group_engine"]["new_rule_violations_active_after"] == []
        assert r["engine"]["working_line_changed"] is False
        assert r["engine"]["observations_unchanged"] is True

    fix_summary = {
        "cases": len(fix_records),
        "target_groups_reverted_unresolved": sum(1 for r in fix_records if not r["target_group_engine"]["resolved_after"]),
        "all_attempts_outcome_reverted_revalidation_failed": all(
            [a["outcome"] for a in r["target_group_engine"]["attempt_records"]] == ["reverted_revalidation_failed"] * 3
            for r in fix_records
        ),
        "correction_records_total": sum(len(r["target_group_engine"]["correction_records"]) for r in fix_records),
        "correction_records_all_revalidation_failed": all(
            c["revalidation_passed"] is False
            for r in fix_records for c in r["target_group_engine"]["correction_records"]
        ),
        "new_rule_still_active_after": sum(1 for r in fix_records if r["target_group_engine"]["new_rule_violations_active_after"]),
        "working_line_changed": sum(1 for r in fix_records if r["engine"]["working_line_changed"]),
        "observations_changed": sum(1 for r in fix_records if not r["engine"]["observations_unchanged"]),
        "whole_system_fully_resolved": sum(1 for r in fix_records if r["engine"]["fully_resolved"]),
    }
    assert fp_summary["target_groups_resolved_after"] == 10
    assert fp_summary["new_rule_still_active_after"] == 0
    assert fp_summary["suppression_ids_equal_entire_trigger_group"] == 10
    assert fix_summary["target_groups_reverted_unresolved"] == 10
    assert fix_summary["correction_records_total"] == 30
    assert fix_summary["all_attempts_outcome_reverted_revalidation_failed"] is True
    assert fix_summary["correction_records_all_revalidation_failed"] is True
    assert fp_summary["working_line_changed"] == fix_summary["working_line_changed"] == 0
    assert fp_summary["observations_changed"] == fix_summary["observations_changed"] == 0

    return {
        "baseline_originals": baseline,
        "baseline_totals": {
            "events": sum(b["events"] for b in baseline),
            "uncertainties": sum(b["uncertainties"] for b in baseline),
            "observations": sum(b["observations"] for b in baseline),
            "legacy_r04": sum(b["legacy_r04"] for b in baseline),
            "new_rule_r04": sum(b["new_rule_r04"] for b in baseline),
            "red_points": sum(b["red_points"] for b in baseline),
            "calls": sum(b["calls"] for b in baseline),
            "pending": sum(b["pending"] for b in baseline),
        },
        "counterfactual_always_uncertain": counterfactual_summary,
        "scripted_false_positive": fp_summary,
        "scripted_event_only_replace": fix_summary,
    }


def build_options() -> list[dict[str, Any]]:
    return [
        {
            "id": "A",
            "name": "维持现状",
            "allowed": [
                "纯 S3 组可由 RULE_FALSE_POSITIVE 消音，不改工作稿/observations",
                "仍可按普通白名单只改 event 后重验；满足当前守卫且重验通过可结案",
            ],
            "risk": "v48 实测 10/10 可让 observation↔alter 矛盾从 active violations 消失但数据未变；仅改 event 在真实干净行上可能把正确 event 改成迎合错误 observation。",
            "recommendation": "不推荐作为真实模型接入后的常态。",
        },
        {
            "id": "B",
            "name": "仅禁止误报消音，保留普通 event 修正",
            "allowed": [
                "含结构化 accidental observation 一致性子例的红点组拒绝 RULE_FALSE_POSITIVE",
                "仍允许 ReplaceEvent 等现有白名单修改，重验通过可结案",
                "没有 observation 修改通道；错在 observation 时保留 pending",
            ],
            "risk": "若改对的是 observation 而非 event，自动纠错只能污染 event 或留 pending；无法显式纠正错字形/错关联。",
            "recommendation": "可作过渡；需先补结构化子例身份，不能解析本地化 message。",
        },
        {
            "id": "C",
            "name": "禁止消音 + 显式 observation 白名单补丁",
            "allowed": [
                "含一致性子例的组拒绝 RULE_FALSE_POSITIVE",
                "另案评审后增加最小 observation Replace/Remove 补丁，绑定 observation id、证据图哈希、旧值/新值/原因/轮次",
                "可改 event 或正确修改/移除 observation，每次修改都必须重新通过解析与 S3；未解项仍 pending",
            ],
            "risk": "新增程序写权与审计范围，可能扩大模型可改对象；需单独评审/实现测试，不可把观察项删除当无代价误报消音。",
            "recommendation": "若要求自动纠错，优先目标方案；本轮仅记录，不实施。",
        },
        {
            "id": "D",
            "name": "该子例暂不自动结案",
            "allowed": [
                "只要红点组含 observation 与最终 alter 一致性子例，禁止 RULE_FALSE_POSITIVE、禁止仅靠改 event/observation 自动结案",
                "保持 pending 给人工；其他不相关规则照常",
            ],
            "risk": "这类问题全部留给人工，自动修复量上升；但在定位/裁图、真实模型和 observation 审计补丁未解决前最不容易悄悄放过矛盾。",
            "recommendation": "助手建议的立即策略：本子例不接真实模型 S4，维持 pending；后续需要自动化再升级到 C。",
        },
    ]


def build_test_matrix() -> list[dict[str, Any]]:
    # A/B/C/D are the options above. "待实现" means planned expected behavior, not current evidence.
    return [
        {
            "id": "Q06-T01", "area": "规则误报",
            "scenario": "红点组只有一条 accidental observation 一致性子例 R-04；校核员返回 RULE_FALSE_POSITIVE。",
            "precondition": "合法 1.1 单引用 accidental；当前组无旧 R-04；证据图哈希正确。",
            "current": "接受：组 resolved，新 R-04 从 active 消失，工作稿/observations 不变（v48 10/10）。",
            "A": "接受消音，同现状",
            "B": "拒绝（rejected_patch），不加入 suppressor，组 pending，数据不变",
            "C": "同 B；只有后续白名单修正可结案",
            "D": "拒绝，组恒 pending",
        },
        {
            "id": "Q06-T02", "area": "规则误报",
            "scenario": "同一红点组混有旧作用域 R-04 与新一致性子例 R-04；校核员返回 RULE_FALSE_POSITIVE。",
            "precondition": "沿用 v48 合成单小节桶的真实形状（旧 triggers 3–7 条 + 新 1 条）。",
            "current": "接受并把整组 4–8 条旧+新 id 都记误报（v48 10/10）。",
            "A": "接受，整组旧+新被消音",
            "B": "整组拒绝，旧与新 violation 都保留，零 suppressor id",
            "C": "同 B",
            "D": "拒绝，整组 pending",
        },
        {
            "id": "Q06-T03", "area": "回归",
            "scenario": "不含一致性子例的普通纯 S3 红点，证据支持规则误报。",
            "precondition": "例如无 observation 的既有 R-03/R-04 规则误报测试。",
            "current": "接受并按既有范围消音（既有测试）。",
            "A": "保持允许",
            "B": "保持允许，不能波及普通规则",
            "C": "保持允许",
            "D": "保持允许",
        },
        {
            "id": "Q06-T04", "area": "只改 event",
            "scenario": "孤立干净行上仅有该一致性子例；校核员用 ReplaceEvent 把目标 note 的 alter 改成 glyph 对应值，其他字段合法。",
            "precondition": "1.1 单引用；replacement 仍是 note、id/bbox 不变；该行无其他未解触发。",
            "current": "静态看 subject 守卫放行；v48 合并组实测因旧 R-04 回滚，不能代表本干净行（本测试待实现）。",
            "A": "允许，重验通过则结案",
            "B": "允许，重验通过则结案",
            "C": "允许，重验通过则结案",
            "D": "拒绝，不许自动改 event 结案",
        },
        {
            "id": "Q06-T05", "area": "只改 event",
            "scenario": "ReplaceEvent 后的 alter 仍与 glyph 不一致。",
            "precondition": "合法 note→note，id/bbox 保持；S3 重验仍报同子例。",
            "current": "revalidation 失败，回滚，CorrectionRecord passed=false，组 pending（逻辑预期）。",
            "A": "拒绝/回滚，pending",
            "B": "拒绝/回滚，pending",
            "C": "拒绝/回滚，pending",
            "D": "直接拒绝，pending",
        },
        {
            "id": "Q06-T06", "area": "只改 event",
            "scenario": "合并组里目标 alter 按 glyph 调整后，新子例消失但旧 R-04 triggers 仍在。",
            "precondition": "v48 alter-01..05 结构，group 仍有旧 R-04。",
            "current": "因重验新 error/原红点仍有触发未解决而回滚，三次尝试后 pending（v48 10/10 共 30 条 failed CorrectionRecord）。",
            "A": "回滚，pending；不能把 event 修改留下",
            "B": "回滚，pending",
            "C": "回滚，pending；需另解旧 R-04 才可能结案",
            "D": "直接拒绝，pending",
        },
        {
            "id": "Q06-T07", "area": "改 observation",
            "scenario": "错的是观察项字形（sharp 应为 natural）或关联；校核员想 ReplaceObservation 修正。",
            "precondition": "合法 1.1 accidental；新观察项同 id/完整 bbox/event_ids 约束；带证据图哈希。",
            "current": "不存在 observation 补丁类型/白名单，无法提交；组 pending。",
            "A": "不可用，pending",
            "B": "不可用，pending",
            "C": "允许最小 Replace 补丁，审计旧/新值并 S3 重验；通过才结案，不通过回滚",
            "D": "不可用，pending",
        },
        {
            "id": "Q06-T08", "area": "改 observation",
            "scenario": "整条 accidental observation 是误检，校核员想 RemoveObservation。",
            "precondition": "1.1，待删 observation 存在；无其他 observation 引用它；组内无其他未解触发。",
            "current": "不存在 observation 删除补丁；不可删。",
            "A": "不可用，pending（只剩 RULE_FALSE_POSITIVE 消音或改 event）",
            "B": "不可用，pending",
            "C": "可按最小审计白名单删除 observation，记录旧对象/原因/图哈希/轮次并重验；通过才结案",
            "D": "不可用，pending",
        },
        {
            "id": "Q06-T09", "area": "改 observation",
            "scenario": "ReplaceObservation 后 glyph/alter 仍不一致，或产生重复 id、悬空 event_ids、非法主体。",
            "precondition": "决策 C 落地后的负例。",
            "current": "无该 patch；不适用。",
            "A": "不适用",
            "B": "不适用",
            "C": "拒绝或重验/严格解析失败回滚；线稿与 observations 原样，pending，无新悬空引用",
            "D": "不适用",
        },
        {
            "id": "Q06-T10", "area": "O-05 回归",
            "scenario": "校核员为了消除矛盾直接 RemoveEvent 被 observation 引用的目标。",
            "precondition": "该 event id 在任一 observation.eventIds 中。",
            "current": "拒绝（rejected_patch），线稿不变，pending；既有单测。",
            "A": "拒绝",
            "B": "拒绝",
            "C": "拒绝；必须先显式处理 observation 引用，无静默级联",
            "D": "拒绝",
        },
        {
            "id": "Q06-T11", "area": "O-05 回归",
            "scenario": "ReplaceEvent 把被 note-only observation 引用的 note 改成 rest。",
            "precondition": "observation 为 accidental 等 noteSubjectsOnly 类型；event_id 被引用。",
            "current": "拒绝（rejected_patch），线稿不变，pending；既有单测。",
            "A": "拒绝",
            "B": "拒绝",
            "C": "拒绝",
            "D": "拒绝",
        },
        {
            "id": "Q06-T12", "area": "回归",
            "scenario": "RemoveEvent 删除一个未被任何 observation 引用的 unrelated event。",
            "precondition": "普通漏认/多认重验通过；存在不引用该事件的 barre 空引用观察项。",
            "current": "允许，观察项保留；既有单测 unrelatedBarreObservationSurvivesAcceptedRemoveEvent。",
            "A": "保持允许",
            "B": "保持允许",
            "C": "保持允许",
            "D": "保持允许（非本子例）",
        },
        {
            "id": "Q06-T13", "area": "识别子例",
            "scenario": "本地化/改写 R-04 message 文本但语义仍是该一致性子例；触发分类仍须可靠识别。",
            "precondition": "若采用 B/C/D，程序必须使用结构化子例标识（而非 message 文字或自然语言匹配）。",
            "current": "S4 的 RedPointTrigger 无 details/detail 字段，仅保留 message；分类只能看字符串，极脆。",
            "A": "无需 guard；仍建议结构化",
            "B": "须先补结构化 subrule 标识/guard，再改 message 不影响",
            "C": "同 B；观察项补丁按 observation id 绑定",
            "D": "须先补结构化 subrule 标识；否则无法可靠挡本子例",
        },
        {
            "id": "Q06-T14", "area": "混合组",
            "scenario": "同组两条新一致性子例（不同 observation/target）；只修正其中一条且重验通过，另一条仍 mismatch。",
            "precondition": "合成夹具，不属于真实 v45 样本。",
            "current": "triggersResolved 只看 R-04 + measure，无法区分两条新子例；可能错误结案或回滚。",
            "A": "可能被误报消音整组；不建议",
            "B": "需按结构化子例逐条确认；仍有未解子例则组 pending",
            "C": "同 B；逐 observation 记录修正",
            "D": "不自动修正，pending",
        },
        {
            "id": "Q06-T15", "area": "审计/缓存",
            "scenario": "决策 C 接受 observation 修正后，证据账本与缓存/指纹必须反映新 observation。",
            "precondition": "检查 v44 已落的 canonicalLine/cache/line fingerprint 包含 observations 的路径与新增 CorrectionRecord 字段。",
            "current": "v44 仅证输入指纹含 observations；S4 尚无 observation 修改审计记录类型/补丁。",
            "A": "不适用",
            "B": "不适用",
            "C": "需新增缺省拒绝的补丁/审计字段，记录 observation id/旧新值/证据哈希/轮次；不改变已有事件的指纹输入",
            "D": "不适用",
        },
        {
            "id": "Q06-T16", "area": "低置信/1.0",
            "scenario": "observation confidence=0.0 或低分，以及 1.0 无 observations。",
            "precondition": "Q-06 策略不应按 confidence 放行；v47 规则不看 confidence；1.0 不走子例。",
            "current": "v47 已测：低 confidence 仍检查；1.0 无新子例。",
            "A": "低分仍走同策略；1.0 不变",
            "B": "低分仍不得误报消音；1.0 不变",
            "C": "低分仍不得误报消音；1.0 不变",
            "D": "低分仍 pending；1.0 不变",
        },
    ]


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--output", default=str(DEFAULT_OUTPUT))
    args = ap.parse_args()

    input_meta = {}
    for rel in INPUT_PATHS:
        raw = (ROOT / rel).read_bytes()
        input_meta[rel] = {"bytes": len(raw), "sha256": sha256_bytes(raw)}
    v48_bytes = (ROOT / V48_JSON).read_bytes()
    v48 = json.loads(v48_bytes.decode("utf-8"))

    static = audit_static()
    v48_summary = audit_v48(v48)
    options = build_options()
    tests = build_test_matrix()

    report = {
        "schema": "guitar-score.recognition.v49.q06-s4-guard-matrix/1",
        "date": "2026-12-22",
        "scope": (
            "Read-only source/contract/v48 evidence audit for Q-06 options, existing S4 guards, "
            "and planned decision-conditioned tests. No KMP execution or source mutation."
        ),
        "limits": [
            "v48 used already-seen p001 four systems and temporary synthetic mismatches; not a new blind test or model accuracy.",
            "Static expected outcomes marked 待实现 are not new test results; this round adds no KMP tests/code.",
            "Option C needs separate approval/contract/implementation review; this report does not implement observation patches or alter S4 rules.",
            "Q-06 is a policy decision for the user; assistant recommendation is not an authorization or completed enforcement.",
            "No Score, MusicXML, AcceptedPage or production RecognitionEvidence is produced.",
        ],
        "inputs": input_meta,
        "existing_guard_boundary": static,
        "v48_evidence_recomputed": v48_summary,
        "q06_options": options,
        "test_matrix": tests,
        "recommendation": {
            "immediate": "D until user decides: do not connect this R-04 subrule to real-model S4 or any automatic closure path; keep pending.",
            "if_automation_required": "C with B's false-positive block, a structured consistency marker, explicit observation whitelist patches, strict revalidation and audit; requires separate approval/review.",
            "do_not_rely_on": "A (status quo) because v48 shows active R-04 silence without data resolution; or treat merged-group rollback as proof event-only correction is safe on clean lines.",
        },
        "conclusions": {
            "observation_patch_count": 0,
            "false_positive_has_no_subrule_guard": True,
            "s4_trigger_drops_violation_details": True,
            "mismatch_cannot_be_resolved_by_automatic_false_positive_or_event_fix_under_D": True,
            "user_decision_needed": "Q-06: choose A/B/C/D and, for B/C, decide whether event-only correction may close an observation-consistency violation.",
            "no_new_D": True,
        },
    }

    # Determinism: the report contains relative paths only, sorted keys and stable indentation.
    encoded = json.dumps(report, ensure_ascii=False, indent=2, sort_keys=True) + "\n"
    out = Path(args.output)
    out.write_text(encoded, encoding="utf-8")

    print(f"wrote {out} sha256={sha256_bytes(encoded.encode('utf-8'))}")
    print(json.dumps({
        "observation_patch_variants": static["s4_patch_whitelist"]["observation_patch_variants"],
        "v48_baseline_totals": v48_summary["baseline_totals"],
        "false_positive_resolved": v48_summary["scripted_false_positive"]["target_groups_resolved_after"],
        "event_only_reverted": v48_summary["scripted_event_only_replace"]["target_groups_reverted_unresolved"],
        "options": [o["id"] for o in options],
        "test_cases": len(tests),
        "test_areas": dict(Counter(t["area"] for t in tests)),
    }, ensure_ascii=False, sort_keys=True))


if __name__ == "__main__":
    main()
