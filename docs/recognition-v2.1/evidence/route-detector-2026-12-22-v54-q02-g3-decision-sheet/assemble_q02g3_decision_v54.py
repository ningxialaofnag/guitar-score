#!/usr/bin/env python3
"""v54 read-only assembly of the Q-02-G3 decision sheet.

Reads prior evidence and current source/schema anchors, asserts the still-open
boundary, and writes one deterministic JSON decision brief. It never approves
anything, changes product/KMP/contracts, or implements page finalization.
"""
from __future__ import annotations

import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
EVIDENCE = REPO / "docs/recognition-v2.1/evidence"
OUT = HERE / "q02-g3-decision-sheet-v54.json"


def file_sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def rel(path: Path) -> str:
    return str(path.relative_to(REPO))


def read_json(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def main() -> int:
    proposal = REPO / "docs/recognition-v2.1/proposals/Q-02-S5-BOUNDARY-PROPOSAL.md"
    readiness_doc = REPO / "docs/recognition-v2.1/V21-203-S5-Q02-READINESS.md"
    matrix_doc = REPO / "docs/recognition-v2.1/V21-203-S5-Q02-PAGE-EVIDENCE-MATRIX.md"
    fixture_doc = REPO / "docs/recognition-v2.1/V21-203-S5-Q02-AGGREGATION-FIXTURE.md"
    options_doc = REPO / "docs/recognition-v2.1/V21-203-S5-Q02-ENCODING-BUNDLE-OPTIONS.md"
    v37 = EVIDENCE / "route-detector-2026-12-22-v37-contract-decision-prep/contract-proposal-validation-v37.json"
    v49 = EVIDENCE / "route-detector-2026-12-22-v49-q06-s4-guard-matrix/q06-s4-guard-matrix-v49.json"
    v50 = EVIDENCE / "route-detector-2026-12-22-v50-s5-q02-readiness/s5-q02-readiness-v50.json"
    v51 = EVIDENCE / "route-detector-2026-12-22-v51-s5-q02-page-evidence-matrix/page-evidence-matrix-v51.json"
    v52 = EVIDENCE / "route-detector-2026-12-22-v52-multisystem-aggregation-fixture/aggregation-fixture-audit-v52.json"
    v53 = EVIDENCE / "route-detector-2026-12-22-v53-page-encoding-bundle-options/page-encoding-options-v53.json"
    defects = REPO / "docs/DEFECTS.md"
    services = REPO / "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/RecognitionServices.kt"
    evidence_kt = REPO / "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/evidence/RecognitionEvidenceJson.kt"
    runner_kt = REPO / "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/evidence/RecognitionBookRunner.kt"
    evidence_schema = REPO / "contracts/recognition/schema/recognition-evidence.schema.json"

    inputs = {rel(p): file_sha(p) for p in [
        proposal, readiness_doc, matrix_doc, fixture_doc, options_doc,
        v37, v49, v50, v51, v52, v53, defects, services, evidence_kt, runner_kt, evidence_schema,
    ]}
    # Prior published report bytes are stable; a change here is a new decision input.
    assert inputs[rel(v50)] == "17086e7184dfc500e097eaca42582d45fa347052236c0635b8b86dcc6b13c30a"
    assert inputs[rel(v51)] == "5130823a81c1308b1f286b24d3d14df120b88924ab6a26de1eff797a33782f95"
    assert inputs[rel(v52)] == "adb8eeb9d3a5a1607c1fd3e60dd1735ffe1aa69fb53604817a4412850fee3ed0"
    assert inputs[rel(v53)] == "b3fc5b1ce395891ab0001c7af346715d7eabe7e117517b6714993429b4eb20e8"

    j37, j49, j50, j51, j52, j53 = [read_json(p) for p in [v37, v49, v50, v51, v52, v53]]
    assert j37["decision_state"]["rfc_2026_008_status"] == "draft only; user/A0 approval not yet given"
    assert j37["decision_state"]["s5_implemented"] is False
    gap_ids = [g["id"] for g in j50["q02_decision_gaps_exposed_by_v50"]]
    assert gap_ids == ["Q02-G1", "Q02-G2", "Q02-G3", "Q02-G4"]
    score_summary = j50["score_schema_and_context"]["score_field_summary"]
    assert score_summary["required_fields"] == 18
    assert score_summary["required_covered_by_proposed_context"] == 7
    assert score_summary["required_not_covered_by_proposed_context"] == [
        "version", "parts", "measures", "playback_map", "slurs",
        "tempo_map", "key_signatures", "time_signatures",
        "rehearsal_marks", "revision_history", "unparsed_nodes",
    ]
    accepted = j50["accepted_page_readiness"]
    assert accepted["score_assembler_implementations"] == 0
    assert accepted["page_finalizer_implementations"] == 0
    assert accepted["recognition_evidence_documents"] == 0
    assert accepted["accepted_pages_constructible_without_fabrication"] == 0
    assert j51["pendingAcceptanceMatrix"]["plannedCount"] == 24
    assert j51["pendingAcceptanceMatrix"]["executedCount"] == 0
    ac_ids = [c["id"] for c in j51["pendingAcceptanceMatrix"]["cases"]]
    assert ac_ids == [f"AC-{i:02d}" for i in range(1, 25)]
    assert j52["schema_checks"]["complete_evidence_wrapper_validated"] is False
    assert len(j52["identityAndOpenBoundary"]["openPolicyQuestions"]) == 6
    assert j53["dynamic_probe_existing_single_line_kmp"]["cases"]["MAP_INSERTION_ORDER"]["dtoEquals"] == "true"
    assert j53["dynamic_probe_existing_single_line_kmp"]["cases"]["MAP_INSERTION_ORDER"]["encodedEqual"] == "false"
    assert j53["dynamic_probe_existing_single_line_kmp"]["cases"]["OPAQUE_RESULT_ACCEPTED"]["line1Accepted"] == "true"
    assert j53["dynamic_probe_existing_single_line_kmp"]["cases"]["OPAQUE_RESULT_ACCEPTED"]["line2Accepted"] == "true"
    assert j53["dynamic_probe_existing_single_line_kmp"]["cases"]["HASH_MISMATCH_REJECTED"]["rejected"] == "true"
    assert j53["scope"]["page_result_encoder_implemented"] is False
    assert len(j53["planned_acceptance_not_executed"]["ENC"]) == 8
    assert len(j53["planned_acceptance_not_executed"]["BND"]) == 10
    assert len(j49["test_matrix"]) == 16

    # Current product/contract surface must still match the read-only premise.
    schema_files = sorted(p.name for p in (REPO / "contracts/recognition/schema").glob("*.json"))
    assert schema_files == [
        "line-result-1.1.schema.json", "line-result.schema.json",
        "page-manifest.schema.json", "recognition-evidence.schema.json", "violation.schema.json",
    ]
    main_text = "\n".join(
        p.read_text(encoding="utf-8")
        for p in sorted((REPO / "core/recognition/src/commonMain").rglob("*.kt"))
    )
    for symbol in [
        "RecognitionPageFinalizer", "RecognitionPageEvidenceAssembler",
        "RecognitionPageResultJson", "RecognitionPageBundleBuilder",
    ]:
        assert main_text.count(symbol) == 0
    text_services = services.read_text(encoding="utf-8")
    assert "fun assembleScore(pages: List<AcceptedPage>): AssembledDraft" in text_services
    text_evidence = evidence_kt.read_text(encoding="utf-8")
    assert "line: LineResult," in text_evidence
    assert "for ((k, v) in value)" in text_evidence
    text_defects = defects.read_text(encoding="utf-8")
    assert "| D-088 |" in text_defects and "| D-089 |" in text_defects

    # This assembly is advisory. No runtime/user decision source is consulted;
    # it must not turn silence into approval.
    decision_state = {
        "Q02-G3": "pending_user_decision",
        "Q02-G1": "pending_user_decision",
        "Q02-G2": "pending_user_decision",
        "Q02-G4": "pending_user_decision",
        "Q-06": "pending_user_decision",
        "approved_by_this_report": False,
    }

    report = {
        "schema": "v21-203-q02-g3-decision-sheet/1",
        "date": "2026-12-22",
        "plan_source": "V21-203 v53 next item: read-only consolidation of v37/v50-v53 into Q-02-G3 decision sheet",
        "status": "advisory read-only; no option selected or approved",
        "decision_state": decision_state,
        "scope_limits": {
            "implemented_any_option": False,
            "changed_product_or_kmp_or_contracts": False,
            "ran_kmp_model_or_product_calls": False,
            "real_result_or_score_or_page_evidence_created": False,
            "only_documentation_and_read_only_checks": True,
        },
        "inputs": inputs,
        "verified_current_surface": {
            "contract_schema_files": schema_files,
            "page_result_schema_present": False,
            "page_candidate_symbols_in_core_main": 0,
            "score_assembler_signature_has_no_context": True,
            "single_line_bundle_builder_signature_uses_line_LineResult": True,
            "evidence_encoder_still_iterates_map_in_insertion_order": True,
            "d088_and_d089_registered": True,
            "score_required_fields": score_summary["required_fields"],
            "score_required_fields_covered_by_proposed_context": score_summary["required_covered_by_proposed_context"],
            "score_required_fields_not_covered": score_summary["required_not_covered_by_proposed_context"],
            "score_assembler_implementations": accepted["score_assembler_implementations"],
            "page_finalizer_implementations": accepted["page_finalizer_implementations"],
            "recognition_evidence_documents": accepted["recognition_evidence_documents"],
            "accepted_pages_constructible_without_fabrication": accepted["accepted_pages_constructible_without_fabrication"],
            "ac_matrix_planned": 24,
            "ac_matrix_executed": 0,
            "v53_enc_planned": 8,
            "v53_bnd_planned": 10,
            "v53_dynamic_existing_kmp_probes_executed": 3,
            "v49_q06_test_matrix_cases_planned": len(j49["test_matrix"]),
            "v49_q06_tests_not_rerun_by_v54": True,
        },
        "plain_language_question": "是否允许把多行识别结果正式做成一份可复核的整页结果和整页证据包（只新增这一步的格式、代码和测试；不改已有格式和功能，不接产品）？",
        "recommended_answer": "G3-APPROVE-BOUNDED",
        "suggested_user_reply_zh": "批准 Q-02-G3：按页级 finalizer + 页级证据包方向，由 A0 定义并新增所需的新契约，先做纯函数、测试和文档；不改已有单行结果/证据/冻结 Score，先不接产品，其它待决项仍分别待定。",
        "options": [
            {
                "id": "G3-APPROVE-BOUNDED",
                "label": "批准新增页级汇总与证据包（建议，且只批这一步）",
                "recommended": True,
                "effect": "A0 may define new versioned page-result/page-bundle contracts; pure-KMP page codec/finalizer/bundle/verifier and tests may be implemented in the existing V21-203/V21-501 chain.",
                "does_not_decide": ["G1", "G2", "G4", "Q-06", "POL-02..06 detail values", "D-088 fix", "D-089 fix", "product integration"],
                "why_bounded": "This unblocks the missing page aggregation layer without pretending real Score assembly is ready: 18 required Score fields are still only 7 covered by proposal, and real v45 rows remain placeholders for rhythm/structure.",
            },
            {
                "id": "G3-DEFER",
                "label": "暂不批准，保持只读和研究状态（不批准的现状）",
                "recommended": False,
                "effect": "No new page-status/result contract or page codec/finalizer/bundle implementation; S5 remains unimplemented; only read-only preparation continues.",
                "tradeoff": "No risk of changing the boundary, but page evidence cannot progress beyond fixtures/proposals.",
            },
            {
                "id": "G3-PARTIAL-CODEC-ONLY",
                "label": "只批准规范编码/验包，不批准页级聚合（不建议）",
                "recommended": False,
                "effect": "Could define bytes/hash and verification only, but without an honest multi-row producer no real page evidence can be accepted; S5 stays blocked and duplicated planning remains.",
                "why_not_recommended": "v50-v53 established the missing producer is the page finalizer/aggregation; codec alone does not address it.",
            },
        ],
        "if_approved_limited_scope": {
            "governance": [
                "User approval is required before this scope; this report itself approves nothing.",
                "A0 owns new contract/schema text; do not modify existing frozen recognition-evidence/line-result/page-manifest/violation semantics or frozen Score.",
                "A6/implementation works only on the approved plan item; bugs discovered are logged, not fixed inline.",
            ],
            "artifacts_to_define_or_implement_after_approval_only": [
                {"item": "A0 contract: page result", "start_from_v53": "C1 typed page envelope recognition.page_result/1.0; fields/version names provisional", "must_set": "exact fixed nested field order for LineResult 1.0/1.1, scalar/string/number spelling, strict decode/re-encode equality, ordered manifest membership, result_json_sha256 over actual canonical bytes"},
                {"item": "A0 contract: page evidence bundle", "start_from_v53": "B1 distinct recognition.page_evidence_bundle/1 with exactly manifest.json/result.json/evidence.json/checksums.json", "must_set": "checksum fields/domain/root algorithm, trusted-root guidance, no signature/authenticity claim, no mutation of single-line bundle"},
                {"item": "pure KMP: canonical codec + strict decode", "deliverable": "LineResult 1.0/1.1 and page typed bytes, no platform IO/model; JVM/iOS arm64/sim/Android compile and golden bytes", "owner_layer": "core/recognition; exact class names not approved here"},
                {"item": "pure KMP: page finalizer/aggregator", "deliverable": "manifest order/identity/crop validation; aggregate calls/violations/corrections/pending/totals into exactly one page RecognitionEvidence; preserve 1.1 observations/uncertainties; reject missing/extra/failed rows; no model call", "unresolved_parameters": "only explicit stage timings/wall clock; POL-02..06 values stay policy inputs, no invented defaults"},
                {"item": "pure KMP: page bundle builder + verifier", "deliverable": "build and independently verify bytes; recompute hashes; strict result/evidence/manifest bindings; opaque result {} with self-consistent hash must fail page verification; D-088 runner flags are not acceptance proof", "security_limit": "integrity against accidental replacement relative to trusted external root, not signature/authenticity"},
                {"item": "tests and evidence record", "deliverable": "map v51 AC-01..24 and v53 8 ENC + 10 BND to real tests; record which policy cases pass vs remain conditional; new fixture bytes stay synthetic until real upstream data exists", "no_claim": "synthetic tests/fixtures not K1-K6 or a playable Score"},
            ],
            "candidate_policy_recommendations_for_A0_not_final": [
                {"id": "AC-17", "issue": "empty-page/no_staff policy", "recommendation": "do not silently emit a successful performable page or fake evidence; return an explicit skipped/rejected outcome without AcceptedPage/bundle; if a disposition record is needed, define a typed non-accepted status rather than stuffing lines=[].", "final_owner": "A0 + user under approved G3"},
                {"id": "POL-03/wall_ms", "issue": "page wall clock", "recommendation": "require explicit caller-measured nonnegative page wall clock; never substitute sum of call latency or a stub; missing measurement fails rather than fabricated zero.", "final_owner": "A0"},
                {"id": "POL-02/stage_timings", "issue": "source/ordering", "recommendation": "copy only explicit validated measured stage timings; [] means absent, not proof of zero/all-stage coverage; do not derive from calls.", "final_owner": "A0"},
                {"id": "POL-04/zero-call cost", "issue": "no-call page total", "recommendation": "do not settle in this decision sheet; A0 must state zero-call versus explicit known-zero-cost semantics before implementation tests assert it.", "final_owner": "A0"},
                {"id": "POL-05/duplicate ids", "issue": "cross-system duplicate ids", "recommendation": "never silently dedupe or rename; A0 must choose preserve+surface conflict versus reject; tests should pin the chosen behavior.", "final_owner": "A0"},
                {"id": "POL-06/Q-06", "issue": "pending/false-positive interpretation", "recommendation": "finalizer preserves supplied active violations/pending and never reinterprets them as resolved; Q-06 stays separate.", "final_owner": "user Q-06"},
            ],
        },
        "not_authorized_by_g3_alone": [
            "No change to frozen Score or existing contracts; any new contract is additive/versioned.",
            "No product switch, no real model calls, no new recognition accuracy/latency claims, no completion claim for S2/S4/S5.",
            "No fixing D-088 or D-089 inside this work; no changing existing single-line builder to page semantics; D-089 may affect evidence encoding, so A0 must define how approved inputs use existing encoder and stop/report if the bug blocks the approved scope.",
            "No defaults for missing parts/pitch conversion/version/revision history/playback/tempo/rehearsal/unparsed nodes; G1/G2 remain open.",
            "No claim that a page evidence bundle is a playable Score or AcceptedPage product input. Any AcceptedPage intake must revalidate and must not trust runner completed/checkpoint.",
            "No change to S4 automatic review or false-positive semantics (Q-06 pending).",
        ],
        "dependencies_outside_g3": [
            {"id": "Q-02-G1", "blocking": "honest Score construction", "fact": "18 required Score fields; proposal covers 7; uncovered: version, parts, measures, playback_map, slurs, tempo_map, key_signatures, time_signatures, rehearsal_marks, revision_history, unparsed_nodes.", "pending": True},
            {"id": "Q-02-G2", "blocking": "complete Score semantics/upstream ownership", "fact": "playback/tempo/rehearsal/unparsed nodes and real measure/Slur/key/time structure have no honest source or approved empty policy.", "pending": True},
            {"id": "Q-02-G4", "blocking": "integration acceptance", "fact": "D-088 still unfixed; finalizer must revalidate independently; runner completed/checkpoint is not proof.", "pending": True},
            {"id": "Q-06", "blocking": "automatic S4 resolution", "fact": "S4 false-positive/observation semantics remain unresolved; G3 does not touch S4.", "pending": True},
        ],
        "acceptance_trace": {
            "note": "planned, not executed tests; mapping shows work to implement only after approval.",
            "v51_AC_total": 24,
            "v51_AC_directly_in_g3_scope": [f"AC-{i:02d}" for i in range(1, 25)],
            "v51_conditional_cases": {
                "AC-17": "A0 defines empty/no_staff policy (recommend explicit non-accepted outcome).",
                "AC-19": "wall clock/unknown cost/count invariants; POL-03/04 policy text needed.",
                "AC-23": "finalizer-independent revalidation after resume; D-088 stays unfixed.",
            },
            "v53_ENC_planned": [f"ENC-{i:02d}" for i in range(1, 9)],
            "v53_BND_planned": [f"BND-{i:02d}" for i in range(1, 11)],
            "not_yet_executed": ["all 24 v51 AC", "all 8 v53 ENC", "all 10 v53 BND"],
            "already_executed_prior_readonly_probes": [
                "v51: 17 existing runner probes (baseline + negatives) only; not page finalizer tests.",
                "v53: 3 existing single-line encoder/builder probes only; not page implementation tests.",
            ],
        },
        "why_now": [
            "v53 read-only option draft narrows POL-01 to C1/B1 and registered D-089 without implementing anything.",
            "v50-v52 show the remaining honest data is not enough for a real Score; approving G3 alone can only unlock page evidence aggregation/codec layer and tests.",
            "Continuing beyond this point without a user decision would implement new contracts/APIs beyond read-only authority.",
        ],
        "limits": [
            "No approval exists; decision_state remains pending.",
            "Not all unresolved POL details are decided here; recommendations still need A0 wording after approval.",
            "No real page evidence, Score, AcceptedPage, recognition accuracy, latency, S5 completion or K1-K6 claim is made.",
            "Report is a deterministic snapshot of inputs/current surface; input SHA-256 values are in inputs.",
        ],
    }
    OUT.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({
        "output": rel(OUT),
        "sha256": file_sha(OUT),
        "status": report["status"],
        "decision_state": decision_state,
        "option_count": len(report["options"]),
    }, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
