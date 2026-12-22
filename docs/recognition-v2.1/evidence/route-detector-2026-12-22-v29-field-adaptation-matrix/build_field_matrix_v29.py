#!/usr/bin/env python3
"""Build a read-only V21-203 field-adaptation matrix from v19-v28 evidence.

This is an evidence handoff, not an implementation or contract change.  It
checks key committed facts used by the matrix and writes one JSON object.
"""
from __future__ import annotations

import argparse
import collections
import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
EV = REPO / "docs/recognition-v2.1/evidence"
RAW_SNAP = EV / "route-detector-2026-12-22-v20-raw-field-inventory/raw-field-snapshot.json"
RAW_AUDIT = EV / "route-detector-2026-12-22-v20-raw-field-inventory/raw-field-audit.json"
V19 = EV / "route-detector-2026-12-22-v19-s5-access-review/s5-access-audit.json"
V21 = EV / "route-detector-2026-12-22-v21-measure-boundary-audit/measure-feasibility-audit.json"
V22 = EV / "route-detector-2026-12-22-v22-rhythm-candidate-audit/sor-rhythm-truth-v22.json"
V23 = EV / "route-detector-2026-12-22-v23-notation-marks-audit/sor-notation-marks-truth-v23.json"
V24 = EV / "route-detector-2026-12-22-v24-notation-association-audit/sor-notation-structure-truth-v24.json"
V25 = EV / "route-detector-2026-12-22-v25-rhythm-reconciliation/rhythm-reconciliation-audit-v25.json"
V26 = EV / "route-detector-2026-12-22-v26-raw-v25-reconciliation/raw-v25-reconciliation.json"
V27 = EV / "route-detector-2026-12-22-v27-beam-flag-audit/beam-flag-audit-v27.json"
V28 = EV / "route-detector-2026-12-22-v28-meter-signature-audit/meter-signature-audit-v28.json"
CONTRACT = REPO / "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/contracts/RecognitionContracts.kt"
DECISION_BRIEF = REPO / "docs/recognition-v2.1/V21-ROUTE-DECISION-BRIEF.md"
SCHEMA = "guitar-score.recognition.v29.field-adaptation-matrix/1"


def load(path: Path) -> dict:
    return json.loads(path.read_text())


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def rel(path: Path) -> str:
    return str(path.resolve().relative_to(REPO))


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", type=Path, default=HERE / "field-adaptation-matrix-v29.json")
    args = ap.parse_args()

    raw = load(RAW_SNAP)
    raw_audit = load(RAW_AUDIT)
    v21 = load(V21)
    v22 = load(V22)
    v23 = load(V23)
    v24 = load(V24)
    v25 = load(V25)
    v26 = load(V26)
    v27 = load(V27)
    v28 = load(V28)
    # v19 is consumed only for the already-recorded S5 input carrier gap.
    v19 = load(V19)

    raw_counts = collections.Counter(
        row["cls"] for system in raw["systems"] for row in system["detections"]
    )
    raw_note_counts = sum(n for cls, n in raw_counts.items() if cls.startswith("note_"))
    s25 = v25
    s26 = v26["summary"]
    s27 = v27["summary"]
    s28 = v28["summary"]
    v21s = v21["summary"]
    v23_counts = v23["counts"]
    v24_counts = v24["counts"]
    raw_notes = raw_counts["note_quarter"] + raw_counts["note_eighth"] + raw_counts["note_16th"] + raw_counts["note_32nd"]
    assert len(raw["systems"]) == 35 and raw["detection_count"] == 2281
    assert raw_notes == 1105 and s26["note_rows"]["raw_rows_total"] == 1105
    assert s25["notehead_resolution_summary"]["ordinary_positions_total"] == 1090
    assert s25["notehead_resolution_summary"]["ordinary_positions_with_one_single_duration"] == 1088
    assert s25["notehead_resolution_summary"]["ordinary_positions_with_two_different_durations"] == 2
    assert s25["notehead_resolution_summary"]["small_grace_ornament_head_positions"] == 17
    assert s26["ordinary_single_duration"]["exact_class"] == 1071
    assert s26["ordinary_single_duration"]["mismatch_class"] == 5
    assert s26["ordinary_single_duration"]["no_raw_row"] == 12
    assert s26["dots"]["note_attr_dots_present"] == 114
    assert s26["dots"]["note_attr_dots_false_negative_positions"] == 53
    assert s26["rests"]["v25_rest_glyphs_total"] == 85
    assert s26["rests"]["raw_rows_unmatched"] == 11
    assert s27["beam"]["v24_beam_components_total"] == 206
    assert s27["beam"]["unmatched_raw_rows"] == 13
    assert s27["flag"]["unmatched_raw_rows"] == 18
    assert s28["v25_explicit_printed_pair_count"] == 2
    assert s28["raw_rows_without_printed_pair"] == 2
    assert v21s["baseline_all_barline_conf_no_filter"]["truth_boundaries"] == 159
    assert v21s["baseline_all_barline_conf_no_filter"]["boundary_fp"] == 3
    assert sum(n for k, n in v23_counts["marks_by_kind"].items() if k.startswith("rest_")) == 85
    assert v23_counts["marks_by_kind"]["tuplet_numeral_3"] == 20
    assert v24_counts["tuplet_groups"] == 20
    assert v25["tuplet_summary"]["candidate_groups_in_measures"] == 14
    assert v23_counts["crescent_arcs"] == 75
    assert len(v26["summary"]["coincident_unison_two_contexts"]["positions"]) == 2

    rows = [
        {
            "id": "note_identity_pitch_order",
            "facts_from_evidence": (
                f"v20 raw有{raw_note_counts}条note类行；v26按几何一一对应{ s26['note_rows']['raw_rows_mapped_one_to_one'] }个v25位置，"
                f"另有{ s26['note_rows']['raw_rows_unmapped'] }条raw无位置、{ s26['note_rows']['v25_positions_without_raw_row'] }个位置无raw；"
                "v12曾把35系统严格读为LineResult，但只是音高子集，且D-051–D-053未被本轮修复。"
            ),
            "existing_line_result_carrier": "RecognitionEvent.id/step/alter/octave/bbox/confidence; LineResult.systemId/cropSha256",
            "status": "existing_field_candidate_with_gaps",
            "blockers": ["D-063 raw漏/多行", "音高子集不能当完整事件/Score", "ID仍须系统命名空间化"],
            "evidence": ["v20", "v21", "v25", "v26", "v27", "v19/D-053"],
        },
        {
            "id": "physical_measure_boundary",
            "facts_from_evidence": (
                f"v21独立PDF边界159组；v20 raw全量合并162组、多{v21s['baseline_all_barline_conf_no_filter']['boundary_fp']}条低置信假边界，"
                f"按已有conf>=0.5诊断有159组但仍8空桶；v25逐小节账为151个局部物理小节，未填印刷小节号。"
            ),
            "existing_line_result_carrier": "RecognitionMeasure.number/barlineEnd/attributes",
            "status": "existing_field_candidate_with_gaps",
            "blockers": ["D-054", "边界不等于已装配真实小节", "印刷小节号/反复/弱起未完成"],
            "evidence": ["v21", "v23", "v25", "v26"],
        },
        {
            "id": "duration_type",
            "facts_from_evidence": (
                f"v25把1090个普通位置分成1088个单一定值+2个叠印双值，另有17 grace；"
                f"v26在1088个单值位置中得到1076个raw配对，其中1071个同类别、5个错类（D-055）、12个无raw行。"
                "v25全部151小节numeric tick为null。"
            ),
            "existing_line_result_carrier": "RecognitionEvent.duration/type（均可空字符串）",
            "status": "existing_field_candidate_with_gaps",
            "blockers": ["D-055类别差异", "D-063漏/多行", "D-064叠印双值压一", "tick/onset/时值总和未证", "17 grace不能当普通时值"],
            "evidence": ["v22", "v23", "v24", "v25", "v26"],
        },
        {
            "id": "augmentation_dots",
            "facts_from_evidence": (
                "v25有171个音乐点：170连接167个音头（164单附点+3双附点），1未接音头；"
                "raw dots_1 171行中170行一一命中已接点，1行无匹配（conf.193）；raw note自带attrs.dots只覆盖114/167（漏53，D-056）。"
            ),
            "existing_line_result_carrier": "RecognitionEvent.dots（Int）",
            "status": "existing_field_candidate_with_gaps",
            "blockers": ["D-056 note属性漏53/167", "dots_1需另做几何绑定", "附点只给符号增量，不给tick"],
            "evidence": ["v22", "v25", "v26"],
        },
        {
            "id": "rests",
            "facts_from_evidence": (
                "v25有85个可见休止字形=76一钩八分+5两钩十六分+4块状未判；raw rest 96行全部85真字形有匹配，"
                "但11行无字形支持（D-057），4条mRest_measure只配到块状未判字形（D-065）。"
            ),
            "existing_line_result_carrier": "RecognitionEvent.kind='rest'/rest/duration",
            "status": "existing_field_candidate_with_gaps",
            "blockers": ["D-057", "D-065", "4个块状休止无时值结论", "休止不写tick/声部/onset"],
            "evidence": ["v23", "v25", "v26"],
        },
        {
            "id": "grace",
            "facts_from_evidence": (
                "v25有17个grace位置：16组（15单头+1双头共用梁）、17根短符干；raw这17行全有grace属性（15 unacc+2 acc），"
                "但raw普通类写成15个八分+2个十六分；表演时值/偷时/tick未证。"
            ),
            "existing_line_result_carrier": "RecognitionEvent.grace（Boolean）",
            "status": "existing_field_candidate_with_gaps",
            "blockers": ["raw类不能当普通拍值", "表演时值/偷时/onset/tick未证", "双头grace组语义有限"],
            "evidence": ["v25", "v26"],
        },
        {
            "id": "voice_identity",
            "facts_from_evidence": (
                "v25的629个音高列全部voice_identity=null；raw note 1105/1105有voice_slot（1/2/3/4=596/473/35/1），"
                "但无独立声部真值；两处叠印raw voice_slot=1不能分出两个声部。"
            ),
            "existing_line_result_carrier": "RecognitionEvent.voice（必填String）",
            "status": "blocked_no_independent_truth",
            "blockers": ["Q-02/LineResult voice必填，但无独立声部真值", "D-064叠印声部映射未证", "不可用raw voice_slot冒充真值"],
            "evidence": ["v25", "v26", "D-044/Q-02"],
        },
        {
            "id": "onset_tick",
            "facts_from_evidence": (
                "v25全部151小节single_numeric_measure_duration_tick=null、ticks_proven=false；"
                "没有声部/拍组/速度/连音比例/连音线语义，不能从符号类或附点增量生成事件onset/tick。"
            ),
            "existing_line_result_carrier": "RecognitionEvent.onset（可空字符串）",
            "status": "blocked_no_independent_truth",
            "blockers": ["无tick真值", "缺声部与拍组", "未决语义齐全前必须保持null"],
            "evidence": ["v25", "v26", "v19/D-053"],
        },
        {
            "id": "tie_slur",
            "facts_from_evidence": (
                "v23有75个新月弧几何，v24有150个真实尖端；v24只证横向投影/端点，不证tie/slur语义、"
                "不证某弧连到哪些具体音高/声部，因此不能给RecognitionEvent.tie/slur填真值。"
            ),
            "existing_line_result_carrier": "RecognitionEvent.tie/slur（可空对象）",
            "status": "unresolved_semantics",
            "blockers": ["无tie/slur独立语义标签", "弧端点与音头只部分几何关联", "跨小节/声部未证"],
            "evidence": ["v23", "v24"],
        },
        {
            "id": "tuplets",
            "facts_from_evidence": (
                "v25有20个印刷数字3、20个候选组（17仅符梁+3括号内嵌符梁）在14小节；raw tupletNum 25行命中18/20数字，"
                "raw tuplet_3 8行与候选组范围无交叠；比例3:2、范围/起始、声部、tick均未证。"
            ),
            "existing_line_result_carrier": "RecognitionEvent.tuplet（可空 Tuplet(actual,normal)）",
            "status": "unresolved_semantics",
            "blockers": ["无独立比例/范围/onset真值", "D-058 tupletNum漏/假行且tuplet_3非范围", "组候选不能直接写actual/normal"],
            "evidence": ["v23", "v24", "v25", "v26"],
        },
        {
            "id": "stem_direction",
            "facts_from_evidence": (
                "v25给出1088个普通单值位置的几何方向（up 583/down 505，含共享符干目标）；"
                "raw stem_dir有值637/637对、451个单值位置缺值；冻结RecognitionEvent无stem_dir字段。"
            ),
            "existing_line_result_carrier": "无（LineResult/RecognitionEvent无独立符干方向字段）",
            "status": "blocked_contract_q01",
            "blockers": ["D-044/Q-01字段缺口", "不得私改冻结契约", "当前只可作独立证据/规则研究"],
            "evidence": ["v22", "v25", "v26", "D-044"],
        },
        {
            "id": "accidental_glyph_evidence",
            "facts_from_evidence": (
                "冻结字段alter可存最终半音变化，但没有显式印刷临时/还原号字形证据的独立字段/注册表；"
                "v20没有独立accidental evidence适配结论，D-044已登记缺显式临时/还原号独立证据。"
            ),
            "existing_line_result_carrier": "RecognitionEvent.alter（只能载最终值，不能替代印刷字形证据）",
            "status": "blocked_contract_q01",
            "blockers": ["D-044/Q-01", "印出来的字形与最终音高值语义不同", "不改冻结契约"],
            "evidence": ["v20", "D-044"],
        },
        {
            "id": "fingering",
            "facts_from_evidence": (
                "v20 40个raw类无独立fingering类；RecognitionEvent有fingerLeft/fingerRight字符串但没有独立指法标记框/ID；"
                "D-044登记缺独立指法标记ID/框，误标为accid_flat的指法数字不能当已识别指法。"
            ),
            "existing_line_result_carrier": "RecognitionEvent.fingerLeft/fingerRight（仅字符串，无独立ID/框）",
            "status": "blocked_contract_q01_and_missing_detector",
            "blockers": ["Q-01独立指法标记ID/框缺口", "无独立指法检测能力", "不能用误标类充当指法"],
            "evidence": ["v20", "D-044", "V21-ROUTE-DECISION-BRIEF"],
        },
        {
            "id": "texts",
            "facts_from_evidence": (
                "v20明确40个raw类里没有text/lyric/dynamic/tempo类（有奏法类但Sor批次没有dynam行）；"
                "v25/26/27/28没有给文字建立独立真值或检测路径。"
            ),
            "existing_line_result_carrier": "RecognitionMeasure.texts: List<RecognitionText>",
            "status": "blocked_missing_detector",
            "blockers": ["无文字检测类/独立真值", "不能从类表缺席断言原谱无文字"],
            "evidence": ["v20"],
        },
        {
            "id": "meter_time",
            "facts_from_evidence": (
                "v25仅p002-s01、p005-s01两对印刷3/8（2/151小节自身正前有；9小节所在系统有；149无自身正前字对；142在33个无字对系统）；"
                "raw meterSig 4行只有2行命中，2行无印刷字对支持，真框只覆盖局部（D-068/D-069）。"
            ),
            "existing_line_result_carrier": "LineResult.time / LineAttributes.time（TimeSignature beats,beatType必填）",
            "status": "partial_truth_semantics_unresolved",
            "blockers": ["D-068/D-069", "33系统/149小节无自身印刷字对，继承/拍组/单位拍未证", "不得据raw类名补拍号或tick"],
            "evidence": ["v25", "v28"],
        },
        {
            "id": "clef_key_attributes",
            "facts_from_evidence": (
                f"v20 raw有{raw_counts['clef_G2']}条clef_G2和{sum(n for c,n in raw_counts.items() if c.startswith('keySig_'))}条keySig类候选；"
                "v21–v28没有为调号/谱号建立独立字形真值或逐系统一一对应；不能把类名计数直接写入LineAttributes。"
            ),
            "existing_line_result_carrier": "LineResult.clef/key, RecognitionMeasure.attributes",
            "status": "unverified",
            "blockers": ["本轮未做独立调号/谱号字形真值", "多框/重复/多调号类未清理", "不可由v20计数直接填入"],
            "evidence": ["v20", "v21", "v25"],
        },
        {
            "id": "beam_flag_intermediate",
            "facts_from_evidence": (
                "v27：v24独立符梁组件206/206都有raw行，但raw beam 219行多13行已覆盖组件的局部层残片；"
                "17/17真符尾都有raw行但raw flag 35行多18行（12行conf≥0.9）；raw beam/flag无attrs/层数/方向。"
            ),
            "existing_line_result_carrier": "RecognitionEvent无beam/flag直接字段；只能作duration/type推理的中间证据",
            "status": "intermediate_only",
            "blockers": ["D-066/D-067", "不能直接当LineResult字段", "层数/方向须回独立几何，不能凭raw"],
            "evidence": ["v24", "v27"],
        },
        {
            "id": "event_id_namespaces",
            "facts_from_evidence": (
                "v19清点103份唯一严格LineResult/4448事件：原始note_id每系统重启，按页+原始ID仍不唯一，需要S5命名空间化并重写引用；"
                "V21-501的ScoreAssembler生产实现=0。"
            ),
            "existing_line_result_carrier": "RecognitionEvent.id / Uncertainty.eventId",
            "status": "needs_s5_namespacing",
            "blockers": ["v19事件ID碰撞", "V21-501未开", "引用重写未实现"],
            "evidence": ["v19/D-053"],
        },
        {
            "id": "accepted_page_evidence",
            "facts_from_evidence": (
                "v19：AcceptedPage必填RecognitionEvidence，但现有manifest页没有契约shape证据包（0份可构造AcceptedPage）；"
                "RecognitionEvidence由哪层/哪个持久化接口生产未定，S5不得以空calls/假哈希补证据。"
            ),
            "existing_line_result_carrier": "LineResult不包含AcceptedPage/RecognitionEvidence；须另行生产证据树",
            "status": "blocked_contract_q02",
            "blockers": ["D-053/Q-02", "无持久化接口定案", "不得伪造证据/S5实现"],
            "evidence": ["v19/D-053", "V21-ROUTE-DECISION-BRIEF"],
        },
    ]

    status_counts = collections.Counter(r["status"] for r in rows)
    result = {
        "schema": SCHEMA,
        "scope": (
            "Read-only V21-203 field-adaptation handoff matrix synthesized from "
            "v19-v28 evidence and the current frozen RecognitionContracts.kt. "
            "It is not a contract change, implementation, Score, acceptance or "
            "product accuracy claim."
        ),
        "inputs": {
            rel(p): sha(p)
            for p in [RAW_SNAP, RAW_AUDIT, V19, V21, V22, V23, V24, V25, V26, V27, V28, CONTRACT, DECISION_BRIEF]
        },
        "contract_observations": [
            "LineResult.time is non-null; RecognitionEvent.voice is a required String; event duration/type/onset are nullable strings.",
            "RecognitionEvent has no stem direction field and no direct beam/flag field; D-044 records the missing independent accidental-evidence, stem-direction and fingering-marker id/box fields.",
            "RecognitionEvent.dots is Int, grace is Boolean, rest is Boolean, tie/slur/tuplet are nullable objects; Acceptance/Score assembly remains V21-501/D-053.",
            "No RecognitionEvidence contract-shaped artifact is produced by this evidence-only matrix.",
        ],
        "summary": {
            "rows": len(rows),
            "status_counts": dict(sorted(status_counts.items())),
            "existing_line_result_field_candidate_rows": sum(
                1 for r in rows if r["status"].startswith("existing_field_candidate")
            ),
            "contract_or_truth_blocked_rows": sum(
                1 for r in rows if any(k in r["status"] for k in ("blocked", "unresolved_semantics"))
            ),
            "unverified_rows": sum(1 for r in rows if r["status"] == "unverified"),
            "no_new_feature_or_contract_change": True,
            "s5_score_assembler_implemented": False,
            "line_result_score_evidence_pack_written": False,
            "numeric_tick_claim": False,
        },
        "rows": rows,
        "remaining_minimal_nonblocked_work": [
            "Key/clef raw 38 keySig + 35 clef_G2 candidates still need independent glyph/geometry truth before any LineAttributes bridge use.",
            "Other raw classes not independently checked here (octave_8a 23, spanEnd_tr 18, spanEnd_tl 5, ending_1/2) remain candidates only.",
            "Any new field/contract semantics for accidental glyph evidence, stem direction or fingering marker id/box requires Q-01/RFC, not this matrix.",
            "S5/Score/Evidence assembly remains V21-501, blocked by Q-02 and V21-203 truth gaps; do not implement or fabricate here.",
        ],
        "limits": [
            "Six already-seen Sor pages or v19 broader bridge inventory only; no blind holdout or product accuracy claim.",
            "This matrix synthesizes existing files; it does not rerun PDF extraction, detector, tests, model or bridge.",
            "Status labels describe evidence readiness, not permission to modify contracts or ship a feature.",
            "D-055–D-069 remain registered/unfixed; D-046–D-054 and D-051–D-053 remain as recorded.",
        ],
    }
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(
        json.dumps(result, ensure_ascii=False, indent=1, sort_keys=True) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({"out": str(args.out), "rows": len(rows), "status_counts": dict(status_counts)}, ensure_ascii=False))


if __name__ == "__main__":
    main()
