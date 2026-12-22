#!/usr/bin/env python3
"""Read-only fit of v30/v31 visible symbol facts into frozen LineResult fields."""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
EV = REPO / "docs/recognition-v2.1/evidence"
V29 = EV / "route-detector-2026-12-22-v29-field-adaptation-matrix/field-adaptation-matrix-v29.json"
V30 = EV / "route-detector-2026-12-22-v30-clef-keysig-audit/clef-keysig-audit-v30.json"
V30_TRUTH = EV / "route-detector-2026-12-22-v30-clef-keysig-audit/sor-clef-keysig-truth-v30.json"
V31 = EV / "route-detector-2026-12-22-v31-remaining-symbols-audit/remaining-symbols-audit-v31.json"
V31_TRUTH = EV / "route-detector-2026-12-22-v31-remaining-symbols-audit/sor-remaining-symbols-truth-v31.json"
BRIEF = REPO / "docs/recognition-v2.1/V21-ROUTE-DECISION-BRIEF.md"
CONTRACT_KT = REPO / "core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/contracts/RecognitionContracts.kt"
SCHEMA = REPO / "contracts/recognition/schema/line-result.schema.json"
OUT_SCHEMA = "guitar-score.recognition.v32.symbol-field-fit/1"


def load(path: Path) -> dict:
    return json.loads(path.read_text())


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def rel(path: Path) -> str:
    return str(path.resolve().relative_to(REPO))


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", type=Path, default=HERE / "symbol-field-fit-v32.json")
    args = ap.parse_args()
    v29 = load(V29)
    v30 = load(V30)
    v30t = load(V30_TRUTH)
    v31 = load(V31)
    v31t = load(V31_TRUTH)
    schema = load(SCHEMA)
    if v29.get("schema") != "guitar-score.recognition.v29.field-adaptation-matrix/1":
        raise SystemExit("wrong v29 schema")
    if v30.get("schema") != "guitar-score.recognition.v30.clef-keysig-audit/1":
        raise SystemExit("wrong v30 audit schema")
    if v31.get("schema") != "guitar-score.recognition.v31.remaining-symbols-audit/1":
        raise SystemExit("wrong v31 audit schema")

    defs = schema["$defs"]
    contract_readback = {
        "line_result_properties": sorted(schema["properties"].keys()),
        "line_attributes_properties": sorted(defs["attributes"]["properties"].keys()),
        "clef_properties": sorted(defs["clef"]["properties"].keys()),
        "key_properties": sorted(defs["key"]["properties"].keys()),
        "event_properties": sorted(defs["event"]["properties"].keys()),
        "tuplet_properties": sorted(defs["tuplet"]["properties"].keys()),
        "measure_properties": sorted(defs["measure"]["properties"].keys()),
        "barline_end_enum": defs["measure"]["properties"]["barline_end"]["enum"],
        "recognition_text_properties": sorted(defs["text"]["properties"].keys()),
        "recognition_text_kind_enum": defs["text"]["properties"]["kind"]["enum"],
        "unknown_symbol_properties": sorted(defs["unknown_symbol"]["properties"].keys()),
        "event_tech_types": defs["event"]["properties"]["tech"]["type"],
        "clef_octave_change_schema": defs["clef"]["properties"]["octave_change"],
        "event_octave_schema": defs["event"]["properties"]["octave"],
        "line_result_field_names_absent": [],
    }
    all_field_names = set()
    for section in ("clef", "key", "tuplet", "event", "text", "unknown_symbol", "measure", "attributes"):
        all_field_names.update(defs[section]["properties"].keys())
    all_field_names.update(schema["properties"].keys())
    for token in ("barre", "volta", "ottava", "octave_line", "octave_shift",
                  "ending", "span_end", "tuplet_group", "barre_position"):
        if token not in all_field_names:
            contract_readback["line_result_field_names_absent"].append(token)
    # Fail if a future read unexpectedly finds a structured carrier; this evidence
    # must not silently describe a changed contract.
    if contract_readback["line_result_field_names_absent"] != [
        "barre", "volta", "ottava", "octave_line", "octave_shift",
        "ending", "span_end", "tuplet_group", "barre_position",
    ]:
        raise SystemExit("contract readback changed; re-review before claiming absent fields")
    if "tech" not in defs["event"]["properties"]:
        raise SystemExit("event.tech missing")
    if "tuplet" not in defs["event"]["properties"]:
        raise SystemExit("event.tuplet missing")
    if "octave_change" not in defs["clef"]["properties"]:
        raise SystemExit("clef.octave_change missing")

    c30 = v30t["counts"]
    s30 = v30["summary"]
    c31 = v31t["counts"]
    s31 = v31["summary"]
    if (c30["clefs"], c30["key_groups"]) != (35, 38):
        raise SystemExit("unexpected v30 counts")
    if (c31["barre_spans_total"], c31["hook_endpoints_total"]) != (24, 23):
        raise SystemExit("unexpected v31 counts")
    if (s31["octave"]["matched_to_visible_barre_stroke"], s31["octave"]["rows_supported_as_octave_8a"]) != (23, 0):
        raise SystemExit("unexpected v31 octave conclusion")
    if s31["ending"]["matched_printed_text_labels"] != 2:
        raise SystemExit("unexpected v31 ending match")

    rows = [
        {
            "id": "clef_glyphs",
            "status": "existing_attribute_field_shape_partial_truth",
            "evidence": ["v30"],
            "visible_facts": {
                "truth_clef_glyphs": c30["clefs"],
                "raw_clef_rows": s30["clef"]["raw_clef_G2_rows"],
                "matched_rows": s30["clef"]["matched_rows"],
                "one_per_system": True,
                "iou_range": s30["clef"]["matched_iou_range"],
                "raw_conf_range": s30["clef"]["raw_conf_range"],
                "zero_extra_and_missing": True,
            },
            "existing_field_candidates": [
                {
                    "field_path": "LineResult.clef / RecognitionMeasure.attributes.clef",
                    "allowed_fields": ["sign (G/F/C)", "line (1..5)", "octave_change (-2..2)"],
                    "can_carry": (
                        "35个系统首可见 '&' 字形可形成 sign=G、line=2 的候选，字段类型/枚举允许；"
                        "已有 raw 35/35一一命中，无多框/漏系统。"
                    ),
                    "does_not_carry": [
                        "每系统字形 bbox、IoU、conf 的独立属性级证据（schema 不允许附加证据键）",
                        "octave_change 的独立可见真值：v30 只证 '&' 字形，未把普通高音谱号的八度移位独立赋值；不能凭raw类名补值",
                        "35个字形候选清单；LineResult只留一个属性对象，不留逐框候选",
                    ],
                    "write_ready_from_raw_alone": False,
                }
            ],
            "blockers": ["属性对象只能承载最终 sign/line/octave_change，不是逐框证据表", "octave_change 未独立验证"],
            "decision_reference": "无需新用户问题；若要求逐字形证据字段，属既有 Q-01/RFC 边界，本轮不写 LineResult",
        },
        {
            "id": "key_signature_groups",
            "status": "existing_attribute_field_with_gaps",
            "evidence": ["v30"],
            "visible_facts": {
                "truth_key_groups": c30["key_groups"],
                "header_groups": c30["keysig_header_after_clef"],
                "trailing_courtesy_groups": c30["keysig_trailing_after_last_barline"],
                "raw_key_rows": s30["key_signature"]["raw_keySig_rows"],
                "matched_rows": s30["key_signature"]["matched_rows"],
                "header_count_matches": "35/35",
                "all_group_raw_class_number_matches": "37/38",
                "raw_mismatch_id": s30["key_signature"]["reported_count_mismatches"][0]["raw_row_id"],
                "trailing_group_issues": "3/3在最后小节线后、0音头后且等于下一系统首组；raw无placement；D-071",
                "raw_box_iou_range": s30["key_signature"]["matched_iou_range"],
            },
            "existing_field_candidates": [
                {
                    "field_path": "LineResult.key / RecognitionMeasure.attributes.key",
                    "allowed_fields": ["fifths (-7..7)", "mode (major/minor/null)"],
                    "can_carry": (
                        "35个系统首组的有效#数1/2/3/4可作为正fifths数值候选，且fifths范围允许；"
                        "mode可空。字段形状可承载每系统一个key属性。"
                    ),
                    "does_not_carry": [
                        "38组调号字形证据清单、组bbox/原点/面积覆盖与conf；属性对象没有这些字段",
                        "3个末尾预告组与系统首调号的distinct放置语义：LineResult/attributes只有一个key对象，无placement/courtesy字段；不能把3条都当新行首调号",
                        "调名/调式：有效#与n字形没有独立mode真值，只能用null，不能写major/minor",
                        "中途调号变更的多个key组：没有列表/作用域字段",
                    ],
                    "write_ready_from_raw_alone": False,
                }
            ],
            "blockers": ["D-070", "D-071", "D-072", "mode/作用域未证", "属性对象不是调号组证据表"],
            "decision_reference": "无需新用户问题；逐调号组/末尾预告证据若要入契约属既有 Q-01/RFC 边界",
        },
        {
            "id": "barre_indications",
            "status": "blocked_new_structured_field_q01",
            "evidence": ["v31", "D-073", "D-074", "D-075"],
            "visible_facts": {
                "barre_spans": c31["barre_spans_total"],
                "with_local_roman_label": c31["barre_label_status"]["printed_roman_numeral_at_start"],
                "without_local_roman_label": c31["barre_label_status"]["no_local_roman_label_on_this_system"],
                "right_hooks": c31["barre_spans_with_right_hook"],
                "raw_octave_rows": s31["octave"]["raw_rows"],
                "raw_octave_rows_matching_barre": s31["octave"]["matched_to_visible_barre_stroke"],
                "raw_octave_rows_supported_as_octave": s31["octave"]["rows_supported_as_octave_8a"],
                "barre_spans_without_raw_octave": s31["octave"]["truth_barre_spans_without_any_raw_octave_row"],
                "raw_octave_conf_range": s31["octave"]["raw_conf_range"],
            },
            "existing_field_candidates": [
                {
                    "field_path": "RecognitionEvent.tech",
                    "allowed_fields": ["tech (string|null)"],
                    "can_carry": "仅单音事件的自由技术字符串，可写某个词的标签（如果要另产识别结果）",
                    "does_not_carry": [
                        "横跨多音/小节的柱标跨度、起止x、附着钩、连续多个位置",
                        "局部罗马数字与柱线/跨系统续行的结构关联",
                        "raw octave_8a 的候选不能改名为 barre 放到 tech：类名与几何语义都错（D-073）",
                        "黑盒自由字符串不是可验证的结构化柱标事实",
                    ],
                    "write_ready_from_raw_alone": False,
                },
                {
                    "field_path": "RecognitionMeasure.texts[]",
                    "allowed_fields": ["id", "kind", "text", "bbox", "confidence"],
                    "can_carry": (
                        "21个局部Times罗马数字可仅作为 instruction/other 的印刷文字候选（如果另有文字检测与坐标转换）"
                    ),
                    "does_not_carry": [
                        "文字与柱标的父子关系、线起止、右钩、柱标动作范围",
                        "raw没有text/barre类；v31只从PDF取真值，没有可入库raw文字行/模型conf",
                        "bbox须line_crop_normalized 0..1，v31为page pt；没有可合法输出的统一行坐标",
                    ],
                    "write_ready_from_raw_alone": False,
                },
                {
                    "field_path": "RecognitionMeasure.unknownSymbols[]",
                    "allowed_fields": ["id", "bbox", "description", "confidence"],
                    "can_carry": "只可保留未解决的通用框（若已有可靠检测行）",
                    "does_not_carry": [
                        "结构化柱标/位置/跨度/父关联；description是无schema约束的自由文本",
                        "23条错类的 octave_8a 不能因可放description就变成已识别barre或有效八度",
                        "p005-s05 无任何raw框，无法凭空生成unknownSymbol",
                    ],
                    "write_ready_from_raw_alone": False,
                },
                {
                    "field_path": "LineResult.clef.octave_change",
                    "allowed_fields": ["octave_change"],
                    "can_carry": "不承载；该字段是谱号自身的八度移位属性，不是横按柱标或八度线",
                    "does_not_carry": ["柱标跨度/位置", "八度线起止/持续范围"],
                    "write_ready_from_raw_alone": False,
                },
            ],
            "blockers": ["无柱标结构化字段", "D-073", "D-074", "D-075", "跨系统品数继承仅3条无局部标签，未证"],
            "decision_reference": "若要把柱标写入 LineResult，需在既有 Q-01 下由 A0 提 RFC（新结构化字段/语义）；本轮不私改契约",
        },
        {
            "id": "tuplet_bracket_structure",
            "status": "blocked_new_group_structure_q01_plus_semantics",
            "evidence": ["v31", "v23", "v29"],
            "visible_facts": {
                "tuplet_brackets": c31["tuplet_brackets_total"],
                "bracket_hook_endpoints": c31["hook_endpoints_by_parent"]["tuplet_bracket"],
                "brackets_with_printed_numeral_3": c31["tuplet_brackets_total"],
                "raw_span_end_rows_hitting_brackets": s31["span_end"]["matched_by_parent_type"]["tuplet_bracket"],
                "raw_parent_link_fields": 0,
                "v23_printed_numeral_3_total": 20,
                "v29_ratio_group_onset_tick_established": False,
            },
            "existing_field_candidates": [
                {
                    "field_path": "RecognitionEvent.tuplet",
                    "allowed_fields": ["actual (int>=1)", "normal (int>=1)"],
                    "can_carry": "字段语义是单个事件所属连音的actual/normal整数对",
                    "does_not_carry": [
                        "括号组id/范围/bbox、包含哪些事件、左右端/编号父关联",
                        "normal/比例：只有印刷数字3与3个短括号，未独立证明normal=2或整组实际比例",
                        "组内onset/duration/voice/tick；不能用形状猜时值偷时",
                        "6条spanEnd端点行混三类且无父id，不能直接分配给具体事件",
                    ],
                    "write_ready_from_raw_alone": False,
                },
                {
                    "field_path": "RecognitionMeasure.unknownSymbols[]",
                    "allowed_fields": ["id", "bbox", "description", "confidence"],
                    "can_carry": "可保留未解决的单框；不足以表达括号-数字-事件组",
                    "does_not_carry": ["组关系/比例/包含事件/onset"],
                    "write_ready_from_raw_alone": False,
                },
            ],
            "blockers": ["event.tuplet只有逐事件actual/normal，无组结构", "D-058", "D-075", "无比例/范围/onset/tick独立真值"],
            "decision_reference": "若需括号组事实入契约，属既有 Q-01/RFC；时值/组范围未证部分继续留账，不写tuplet",
        },
        {
            "id": "volta_ending_brackets_and_numbers",
            "status": "blocked_new_structured_field_q01",
            "evidence": ["v31"],
            "visible_facts": {
                "volta_brackets": c31["volta_ending_brackets_total"],
                "bracket_hook_endpoints": c31["hook_endpoints_by_parent"]["volta_ending_bracket"],
                "printed_ending_labels": c31["ending_labels_total"],
                "raw_ending_rows_matching_labels": s31["ending"]["matched_printed_text_labels"],
                "raw_span_end_rows_hitting_volta": s31["span_end"]["matched_by_parent_type"]["volta_ending_bracket"],
                "raw_ending_conf": s31["ending"]["raw_conf_by_class"],
                "raw_ending_iou_with_font_span_range": s31["ending"]["iou_with_span_bbox_range"],
                "raw_parent_link_fields": s31["ending"]["raw_rows_with_parent_link_field"],
            },
            "existing_field_candidates": [
                {
                    "field_path": "RecognitionMeasure.barline_end",
                    "allowed_fields": ["single", "double", "final", "repeat_forward", "repeat_backward", "none", "unknown"],
                    "can_carry": "只表达小节末尾小节线的有限类别",
                    "does_not_carry": ["第1/第2结尾的编号、括号起止、括号范围覆盖哪些小节", "反复次数/播放路径/D.C./Fine"],
                    "write_ready_from_raw_alone": False,
                },
                {
                    "field_path": "RecognitionMeasure.texts[]",
                    "allowed_fields": ["id", "kind", "text", "bbox", "confidence"],
                    "can_carry": "可将印刷 '1.'/'2.' 仅作为 instruction/other 的字面文本候选",
                    "does_not_carry": [
                        "文字属于哪个volta括号/覆盖范围/反复路径",
                        "raw没有text类；v31真值无模型conf、坐标为page pt而非规范化行crop",
                    ],
                    "write_ready_from_raw_alone": False,
                },
                {
                    "field_path": "RecognitionMeasure.unknownSymbols[]",
                    "allowed_fields": ["id", "bbox", "description", "confidence"],
                    "can_carry": "只能留通用未解决框/自由描述",
                    "does_not_carry": ["括号数字/父子/反复结构；不能把自填description当契约化volta字段"],
                    "write_ready_from_raw_alone": False,
                },
            ],
            "blockers": ["无volta/结尾结构字段", "D-075：4个括号端与2个数字无raw父子关联", "反复次数/路线未证"],
            "decision_reference": "若要写入LineResult需在既有Q-01下走RFC；本轮只读证据",
        },
        {
            "id": "octave_displacement_8va",
            "status": "no_valid_candidate_and_no_octave_span_field",
            "evidence": ["v31"],
            "visible_facts": {
                "raw_octave_rows": s31["octave"]["raw_rows"],
                "raw_rows_matching_barre_stroke": s31["octave"]["matched_to_visible_barre_stroke"],
                "valid_octave_rows": s31["octave"]["rows_supported_as_octave_8a"],
                "octave_abbreviation_text_spans": s31["octave"]["independent_octave_abbreviation_text_spans"],
            },
            "existing_field_candidates": [
                {
                    "field_path": "RecognitionEvent.octave",
                    "allowed_fields": ["octave (integer 0..9|null)"],
                    "can_carry": "最终音高事件的音高级整数，由已确认的记谱音高产生",
                    "does_not_carry": [
                        "八度移位线的起止/跨度/方向",
                        "不能因为 raw octave_8a 的误报就改 event.octave（D-073）",
                    ],
                    "write_ready_from_raw_alone": False,
                },
                {
                    "field_path": "LineResult.clef.octave_change",
                    "allowed_fields": ["octave_change (-2..2, required int)"],
                    "can_carry": "谱号自身可带八度属性（如低八度高音谱号）",
                    "does_not_carry": [
                        "局部的8va/8vb线及其中途起止/恢复loco",
                        "不是横按柱标的载体；当前六页已有柱标证据不得写到这里",
                    ],
                    "write_ready_from_raw_alone": False,
                },
            ],
            "blockers": ["0条有效octave_8a候选（23/23是柱标）", "契约无八度线跨度/方向字段", "无独立8va正例，不能造移八度"],
            "decision_reference": "当前不写；若以后遇到真实8va且需结构化，沿用Q-01/RFC，不把柱标或黑盒tech冒充八度线",
        },
        {
            "id": "printed_symbol_text_literals",
            "status": "literal_text_shape_only_no_detector_or_normalized_bbox",
            "evidence": ["v31", "v20"],
            "visible_facts": {
                "barre_roman_literals": c31["barre_label_status"]["printed_roman_numeral_at_start"],
                "ending_literals": c31["ending_labels_total"],
                "raw_text_or_fingering_classes": 0,
                "raw_rows_parent_link_fields": 0,
                "truth_coordinates": "PDF page points, not line_crop_normalized [0,1]",
            },
            "existing_field_candidates": [
                {
                    "field_path": "RecognitionMeasure.texts[]",
                    "allowed_fields": ["id", "kind", "text", "bbox", "confidence"],
                    "can_carry": "字面字符串/框/置信的通用容器，kind可用instruction或other",
                    "does_not_carry": [
                        "无 raw text类；不能从38条错类/23条spanEnd直接得到这23个印刷文字",
                        "没有原页→行裁图normalized bbox和可报告置信度（PDF真值不是模型置信）",
                        "没有柱标/volta/三连音括号的语义、父关联、范围；其他kind(tempo/title等)不能随便用",
                    ],
                    "write_ready_from_raw_alone": False,
                }
            ],
            "blockers": ["raw无文字检测类", "无normalized bbox/可信置信", "语义父关联缺失"],
            "decision_reference": "不写LineResult；若只做文字候选接入，另一条能力/坐标转换问题，不改冻结契约",
        },
    ]

    row_ids = [r["id"] for r in rows]
    if len(row_ids) != len(set(row_ids)):
        raise SystemExit("duplicate row ids")
    summary = {
        "rows": len(rows),
        "rows_with_existing_attribute_field_shape_but_gaps": 2,
        "rows_blocked_on_new_structured_contract_field": 4,
        "rows_requiring_literal_text_only_assessment": 2,
        "rows_with_valid_structured_raw_to_LineResult_path_now": 0,
        "new_contract_structures_needed_for_these_facts": [
            "barre span with local fret-position text/continuation and attached hooks",
            "tuplet bracket group extent/parent relation (separate from per-event actual/normal)",
            "volta repeated-ending bracket/number/range and repeat route",
            "octave-displacement line span/direction if a real 8va is later encountered",
        ],
        "existing_fields_do_not_supply_these_structures": True,
        "line_result_written": False,
        "score_or_evidence_written": False,
        "v29_overlay": {
            "clef_key_attributes": {
                "old_status": "unverified",
                "new_assessment": "v30 adds visible glyph/group truth; clef35/35, key38/38 but D-070–D-072 prevent direct raw ingestion into attributes",
                "still_not":"mode, scope, all-group evidence list, placement field",
            },
            "tuplets": {
                "old_status": "unresolved_semantics",
                "new_assessment": "v31 adds 3 bracket geometries/6 hooks and bracket-contained numeral3; per-event ratio/group/onset unchanged",
                "still_not":"tuplet group contract / actual-normal / onset / tick",
            },
            "texts": {
                "old_status": "blocked_missing_detector",
                "new_assessment": "v31 independently sees 21 Roman +2 ending printed literals in PDF, but raw still has no text class and no normalized bbox/confidence",
                "still_not":"detector text candidate / semantic parent",
            },
            "v29_remaining_minimal_nonblocked_work_addressed": [
                "key/clef raw candidates now have v30 independent glyph/group truth",
                "other v29-listed raw classes octave_8a/spanEnd_tr/spanEnd_tl/ending_1/ending_2 now have v31 independent geometry/text truth",
            ],
            "still_blocked_after_v32": [
                "Q-01: any new structured LineResult field or change to existing semantics",
                "Q-02: S5 ScoreAssembler/RecognitionEvidence persistence and AcceptedPage",
                "Q-03/Q-04/Q-05 unchanged",
                "Not all possible raw classes outside the v29 list were audited here; v32 only overlays v30/v31 facts",
            ],
        },
        "answer_to_v21_203_fit_question": (
            "现有冻结LineResult的clef/key属性对象只对最终属性值有形状，可承载部分真实候选数值但raw仍需清理且无逐框证据；"
            "barre、tuplet括号组、volta结尾在现有结构化字段中没有位置，RecognitionText仅可放字面字符串、"
            "event.tech是单事件自由文本、unknownSymbols只是通用未解决框，均不能代替结构化父/范围/语义；"
            "octave_8a的23条是柱标误报，没有有效8va可写，且clef.octave_change/事件octave都不是八度线载体。"
            "因此本轮从raw到LineResult可写行=0；需要新结构时走既有Q-01/RFC，S5仍不造Score/证据。"
        ),
    }
    result = {
        "schema": OUT_SCHEMA,
        "scope": (
            "Read-only v32 V21-203 closeout: fit v30 clef/key and v31 barre/spanEnd/ending "
            "visible facts into the current frozen LineResult contract and v29 matrix. "
            "No contract, bridge, detector, model or product change; no LineResult/Score/evidence written."
        ),
        "inputs": {
            "v29_matrix": rel(V29), "v29_matrix_sha256": sha(V29),
            "v30_audit": rel(V30), "v30_audit_sha256": sha(V30),
            "v30_truth": rel(V30_TRUTH), "v30_truth_sha256": sha(V30_TRUTH),
            "v31_audit": rel(V31), "v31_audit_sha256": sha(V31),
            "v31_truth": rel(V31_TRUTH), "v31_truth_sha256": sha(V31_TRUTH),
            "decision_brief": rel(BRIEF), "decision_brief_sha256": sha(BRIEF),
            "contract_kotlin": rel(CONTRACT_KT), "contract_kotlin_sha256": sha(CONTRACT_KT),
            "line_result_schema": rel(SCHEMA), "line_result_schema_sha256": sha(SCHEMA),
        },
        "contract_readback": contract_readback,
        "rows": rows,
        "summary": summary,
        "limits": [
            "Read-only field-fit analysis of already-seen six-page Sor evidence; no accuracy/blind/full-book claim.",
            "The schema readback proves field names/enums only; it is not a new RFC or a proposed schema patch.",
            "v31 coordinates are PDF page points and v31 confidence is not a detector confidence; no normalized crop bbox or score was fabricated.",
            "D-073–D-075 and D-070–D-072 stay registered/unfixed. No detector, threshold, bridge, contract, product, Score, MusicXML, AcceptedPage or evidence bundle was produced.",
        ],
    }
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(
        json.dumps(result, ensure_ascii=False, indent=1, sort_keys=True) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({
        "out": str(args.out),
        "rows": summary["rows"],
        "structured_write_ready": summary["rows_with_valid_structured_raw_to_LineResult_path_now"],
        "existing_attribute_rows": summary["rows_with_existing_attribute_field_shape_but_gaps"],
        "contract_blocked_rows": summary["rows_blocked_on_new_structured_contract_field"],
    }, ensure_ascii=False))


if __name__ == "__main__":
    main()
