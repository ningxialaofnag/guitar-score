#!/usr/bin/env python3
"""Read-only closure map: all 40 v20 raw classes to independent audit evidence."""
from __future__ import annotations

import argparse
import collections
import hashlib
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
REPO = HERE.parents[3]
EV = REPO / "docs/recognition-v2.1/evidence"
V20 = EV / "route-detector-2026-12-22-v20-raw-field-inventory/raw-field-audit.json"
V29 = EV / "route-detector-2026-12-22-v29-field-adaptation-matrix/field-adaptation-matrix-v29.json"
V33 = EV / "route-detector-2026-12-22-v33-articulation-fermata-audit/articulation-vector-audit-v33.json"
V34 = EV / "route-detector-2026-12-22-v34-accidental-glyph-audit/accidental-glyph-audit-v34.json"
V35 = EV / "route-detector-2026-12-22-v35-measure-frame-audit/measure-frame-audit-v35.json"
SCHEMA = "guitar-score.recognition.v36.raw-class-coverage/1"


def load(path: Path) -> dict:
    return json.loads(path.read_text())


def sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", type=Path, default=HERE / "raw-class-coverage-v36.json")
    args = ap.parse_args()
    v20 = load(V20)
    v29 = load(V29)
    v33 = load(V33)
    v34 = load(V34)
    v35 = load(V35)
    counts = v20["raw_class_counts"]
    if len(counts) != 40 or sum(counts.values()) != 2281:
        raise SystemExit("v20 raw class count checksum changed")
    if v33["schema"] != "guitar-score.recognition.v33.articulation-vector-audit/1":
        raise SystemExit("wrong v33 schema")
    if v34["schema"] != "guitar-score.recognition.v34.accidental-glyph-audit/1":
        raise SystemExit("wrong v34 schema")
    if v35["schema"] != "guitar-score.recognition.v35.measure-frame-audit/1":
        raise SystemExit("wrong v35 schema")

    R = "recognition-v2.1/evidence/"
    families = [
        {
            "id": "barline", "classes": ["barLine_final", "barLine_repeat_end", "barLine_repeat_start", "barLine_single"],
            "audit_versions": ["v21"],
            "evidence": [R + "route-detector-2026-12-22-v21-measure-boundary-audit/README.md"],
            "independent_truth": "35 systems/159 vector-barline groups (161 strokes, groups<=8pt); raw centers same-system/geometry with no conf gate.",
            "assessment": (
                "中心位置审计：全4类共171 raw boxes合并为162组；159/159真边界有配对、3个低置信假边界(D-054: p001-s05 x212.312/313.188 conf.388/.477、p003-s05 x238.76 conf.490)。已有0.5诊断门可159组匹配但非产品阈值；subtype(final/repeat_forward/repeat_backward/single)语义未在v21独立按类核验。"
            ),
            "coverage_depth": "candidate_position_geometry_audited; subtype_semantics_not_fully_independently_verified",
            "not_established": ["repeat方向/final语义按类真值", "真实小节号/时值/声部/onset/tick"],
            "defects": ["D-054"],
        },
        {
            "id": "notes", "classes": ["note_quarter", "note_eighth", "note_16th", "note_32nd"],
            "audit_versions": ["v22", "v25", "v26", "v27"],
            "evidence": [R + "route-detector-2026-12-22-v26-raw-v25-reconciliation/README.md",
                         R + "route-detector-2026-12-22-v22-rhythm-candidate-audit/README.md"],
            "independent_truth": "v25 151 physical measures/629 x columns/1107 notehead positions; v22 PDF beams/stems geometry; v27 beam/flag geometry.",
            "assessment": (
                "四类note合计1105 raw行。一一坐标配对后1095/1107位置有raw，12普通单值位置无raw、10条raw无位置；1088普通单值位置中1076有raw、1071类同5错类(D-055)；2叠印位置被压单类/voice_slot(D-064)；17 grace另计；无独立tick/voice。"
            ),
            "coverage_depth": "aggregate_duration_position_audited_with_gaps; no_per_class_accuracy_or_tick",
            "not_established": ["真实onset/tick", "声部真值", "休止/附点/延音总时值", "完整时值类别准确率"],
            "defects": ["D-055", "D-062", "D-063", "D-064"],
        },
        {
            "id": "rests", "classes": ["rest_eighth", "rest_16th", "rest_quarter", "mRest_measure"],
            "audit_versions": ["v23", "v24", "v25", "v26"],
            "evidence": [R + "route-detector-2026-12-22-v23-notation-marks-audit/README.md",
                         R + "route-detector-2026-12-22-v26-raw-v25-reconciliation/README.md"],
            "independent_truth": "PDF Type3 rest glyph inventory: 76 one-hook eighth,5 two-hook sixteenth,4 block-semantics-unclaimed; 85 total.",
            "assessment": (
                "raw rest 96行对85个可见休止字形：85/85都有raw配对；11行无字形支持(D-057: rest_eighth4/rest_quarter4/mRest3)；81个一钩/两钩类正确；4条高置信mRest_measure只配到块状未判字形(D-065)不能当全休止；无tick/voice/onset。"
            ),
            "coverage_depth": "glyph_geometry_audited_with_extra_and_unclaimed_block_semantics",
            "not_established": ["块状休止时值/全小节语义", "休止tick/voice/onset", "跨谱表归属"],
            "defects": ["D-057", "D-065"],
        },
        {
            "id": "accidentals", "classes": ["accid_sharp", "accid_natural", "accid_flat", "accid_dsharp"],
            "audit_versions": ["v34"],
            "evidence": [R + "route-detector-2026-12-22-v34-accidental-glyph-audit/README.md"],
            "independent_truth": "v34 PDF Type3 accidental-like glyphs: 174 total; exclude v30 keySig groups103 -> inline71 (sharp41/natural8/flat15/x-dsharp7).",
            "assessment": (
                "raw65:50真/15假/漏21。sharp48→41真7假(真inline41全召回)；natural9→8真1假(真8全召回)；flat5→0真5假且15全漏；dsharp3→1真2假且漏6。15假中13印刷数字区域(11两数字叠置+2单数字)、1短斜线、1曲线弧；4假conf>=.5。"
            ),
            "coverage_depth": "glyph_match_audited; pitch_effect_scope_not_solved",
            "not_established": ["临时记号对音高/同小节作用域", "键名/和声拼写", "音高准确率"],
            "defects": ["D-079", "D-080", "D-081", "D-082"],
        },
        {
            "id": "artic_acc", "classes": ["artic_acc"], "audit_versions": ["v33"],
            "evidence": [R + "route-detector-2026-12-22-v33-articulation-fermata-audit/README.md"],
            "independent_truth": "PDF Type3 music-font '>' glyphs: exactly12, all in p004-s01/02.",
            "assessment": "12/12 raw artic_acc各唯一命中不同Type3 '>'，origin在框内；conf.966–.997，PDF恰有12个'>'，无多漏。真实重音字形。",
            "coverage_depth": "glyph_match_audited", "not_established": ["时值/重音对演奏影响", "六页外召回"], "defects": [],
        },
        {
            "id": "artic_stacciss", "classes": ["artic_stacciss"], "audit_versions": ["v33"],
            "evidence": [R + "route-detector-2026-12-22-v33-articulation-fermata-audit/README.md"],
            "independent_truth": "PDF Type3 digit-one glyph inventory118; no independent wedge shape matched.",
            "assessment": "raw4/4各唯一命中印刷Type3数字'1'(T4/T5)，origin在框内；非staccatissimo楔形；conf.066–.447。",
            "coverage_depth": "all_rows_false_on_other_glyph", "not_established": ["真正staccatissimo独立全集", "数字语义/指法字段"], "defects": ["D-076"],
        },
        {
            "id": "artic_ten", "classes": ["artic_ten"], "audit_versions": ["v33"],
            "evidence": [R + "route-detector-2026-12-22-v33-articulation-fermata-audit/README.md"],
            "independent_truth": "PDF short nonhorizontal 0.5-pt vector segments16 (3..15pt, |slope| .02-.6).",
            "assessment": "唯一raw artic_ten conf.111只包含0.5pt短斜线(281.88,489.0)–(289.44,488.0)，长7.6258pt、|斜率|.1323、-7.5351°；非水平tenuto线。",
            "coverage_depth": "single_row_false_on_other_vector", "not_established": ["真正tenuto字形全集"], "defects": ["D-077"],
        },
        {
            "id": "fermata", "classes": ["fermata"], "audit_versions": ["v33"],
            "evidence": [R + "route-detector-2026-12-22-v33-articulation-fermata-audit/README.md"],
            "independent_truth": "PDF 23 closed two-cubic circle+center digit annotations (2x2,3x13,4x6,5x2).",
            "assessment": "唯一raw fermata conf.339圆心距.0443pt、圈bbox IoU.7267，中心数字4；是圈4而非fermata弧。",
            "coverage_depth": "single_row_false_on_other_annotation", "not_established": ["真正fermata字形全集"], "defects": ["D-078"],
        },
        {
            "id": "beam", "classes": ["beam"], "audit_versions": ["v24", "v27"],
            "evidence": [R + "route-detector-2026-12-22-v27-beam-flag-audit/README.md"],
            "independent_truth": "v24 independent206 beam components from323 PDF single-layer segments.",
            "assessment": "206/206组件都有raw命中；raw beam219行多13条为已覆盖组件上的局部层/重复候选，conf.114–.804；raw beam无attrs/层数；只能作中间几何证据，层数由PDF几何。",
            "coverage_depth": "components_audited_with_13_extra_layers", "not_established": ["梁→duration语义全映射", "layer到每事件"], "defects": ["D-067"],
        },
        {
            "id": "flag", "classes": ["flag"], "audit_versions": ["v24", "v27"],
            "evidence": [R + "route-detector-2026-12-22-v27-beam-flag-audit/README.md"],
            "independent_truth": "v24 17 independent Type3 flags j16+J1 on20 noteheads.",
            "assessment": "17/17真字形有raw命中；raw flag35行多18行无独立字形支持，conf.294–.996，其中12≥.9；无attrs、不能给方向/声部。",
            "coverage_depth": "glyphs_audited_with_18_extra", "not_established": ["flag→duration语义全映射", "每个flag归事件"], "defects": ["D-066"],
        },
        {
            "id": "clef", "classes": ["clef_G2"], "audit_versions": ["v30"],
            "evidence": [R + "route-detector-2026-12-22-v30-clef-keysig-audit/README.md"],
            "independent_truth": "PDF Type3 '&' one per system:35.",
            "assessment": "35/35唯一命中，IoU.7735–.9268、conf.982–.998，无多漏；只证字形位置，不赋octave_change/其他谱号语义/pitch正确率。",
            "coverage_depth": "glyph_match_audited", "not_established": ["octave_change独立真值", "其他谱号"], "defects": [],
        },
        {
            "id": "keysig", "classes": ["keySig_1s", "keySig_2s", "keySig_3s", "keySig_4s"], "audit_versions": ["v30"],
            "evidence": [R + "route-detector-2026-12-22-v30-clef-keysig-audit/README.md"],
            "independent_truth": "PDF38 groups=35 header+3 trailing, 102#+1n; active# hist7/10/9/12.",
            "assessment": "raw38对38组全有配对；35系统首raw类数字全对；3末尾组是courtesy不能当开头调号；p002-s04 ##n被报keySig_3s；全局匹配数37/38；raw框IoU.3073–.5167只局部，p006-s07首#原点出框.235pt。",
            "coverage_depth": "glyph_group_audited_with_three_defects", "not_established": ["mode/调名", "调号作用域", "逐组证据字段"], "defects": ["D-070", "D-071", "D-072"],
        },
        {
            "id": "meter", "classes": ["meterSig_3_8", "meterSig_3_4", "meterSig_4_4"], "audit_versions": ["v28"],
            "evidence": [R + "route-detector-2026-12-22-v28-meter-signature-audit/README.md"],
            "independent_truth": "PDF independent printed numeral pairs: only2 true3/8.",
            "assessment": "raw4行仅2条meterSig_3_8命中真3/8；多2条3/4、4/4无独立数字对支持；真框只覆盖局部(IoU.3932/.4262)；33系统/149小节无自身印刷字对，不能补拍号/继承/tick。",
            "coverage_depth": "glyph_pair_audited_with_missing_inheritance", "not_established": ["继承拍号", "拍组/单位拍/速度", "tick"], "defects": ["D-068", "D-069"],
        },
        {
            "id": "measure", "classes": ["measure"], "audit_versions": ["v21", "v35"],
            "evidence": [R + "route-detector-2026-12-22-v35-measure-frame-audit/README.md"],
            "independent_truth": "PDF staff extents + v21/v23 151 physical-measure intervals from159 vector boundary groups; 629 note cols/85 rests.",
            "assessment": "raw151=130主+12重复碎片+9越界空框；真151中21完全无raw交集；21/35系统数量不等；主覆盖仅73/130≥99%、3个8.6–9.8%且垂直只盖~31–32%；71跨多真区间，28第二交≥1pt最大27.75pt。总数相等是巧合。",
            "coverage_depth": "frame_geometry_audited; systematic_mismatch", "not_established": ["真实小节号/时值/声部/onset/tick", "产品AcceptedPage"], "defects": ["D-083", "D-084", "D-054"],
        },
        {
            "id": "dots_1", "classes": ["dots_1"], "audit_versions": ["v22", "v26"],
            "evidence": [R + "route-detector-2026-12-22-v26-raw-v25-reconciliation/README.md"],
            "independent_truth": "PDF music-dot glyphs:171 total,170 attached to167 heads,1 unattached not semantically assigned.",
            "assessment": "raw dots_1 171行，170/170 real note dots一一匹配；另1条(p002-s01框conf.193)无任何音乐点匹配；note自带attrs.dots只覆盖114/167漏53(D-056)，dots_1非tick。",
            "coverage_depth": "glyph_audited; tick_unresolved", "not_established": ["tick", "dots语义/时值增量"], "defects": ["D-056"],
        },
        {
            "id": "curve", "classes": ["curve"], "audit_versions": ["v23", "v24"],
            "evidence": [R + "route-detector-2026-12-22-v23-notation-marks-audit/README.md",
                         R + "route-detector-2026-12-22-v24-notation-association-audit/README.md"],
            "independent_truth": "PDF75 black filled crescent arcs (three cubic segments), v24 true tips150 corrected endpoint metadata.",
            "assessment": "raw curve92 vs truth75：69真命中、23无弧支持、6/75真弧无raw、匹配率69/92=75%、召回69/75=92%；raw curve只有一类，无tie/slur语义/音高关联；v23 start/end为同闭点元数据错误(D-060)，v24只补证不改旧。",
            "coverage_depth": "arc_geometry_audited; semantic_unresolved", "not_established": ["tie/slur分类", "弧连接哪些音/声部", "跨小节延音"], "defects": ["D-059", "D-060"],
        },
        {
            "id": "octave_8a", "classes": ["octave_8a"], "audit_versions": ["v31"],
            "evidence": [R + "route-detector-2026-12-22-v31-remaining-symbols-audit/README.md"],
            "independent_truth": "PDF24 dashed horizontal barre spans (21 local Roman label+3 none),13 hooks; 0 octave abbreviation text tokens.",
            "assessment": "23/23 raw octave_8a实际唯一命中柱标虚线(覆盖89.84–100%，conf.053–.743，8≥.5)；0条有octave记号支持；p005-s05真II柱标无任何raw框；不能写octave位移/pitch。",
            "coverage_depth": "all_rows_misclassified; bookkeeping_defect", "not_established": ["有效8va事实", "八度移位线跨度/方向", "barre语义字段"], "defects": ["D-073", "D-074"],
        },
        {
            "id": "spanend", "classes": ["spanEnd_tl", "spanEnd_tr"], "audit_versions": ["v31"],
            "evidence": [R + "route-detector-2026-12-22-v31-remaining-symbols-audit/README.md"],
            "independent_truth": "PDF23 attached vertical hook endpoints: 13 barre right hooks+6 tuplet-bracket ends+4 volta-bracket ends.",
            "assessment": "raw spanEnd_tr18/spanEnd_tl5：23/23几何唯一匹配真钩、方向全对、gap0–.175pt；但混13柱标+6三连音+4 volta三类父；无attrs/父id；仅5/23覆盖完整钩、14/23含中点，不能直接重建组范围/语义。",
            "coverage_depth": "endpoint_geometry_audited; parent_semantics_unlinked", "not_established": ["父类型/完整括号跨度", "三连音组/volta路线/柱标跨度字段"], "defects": ["D-075"],
        },
        {
            "id": "tupletNum", "classes": ["tupletNum"], "audit_versions": ["v23", "v31"],
            "evidence": [R + "route-detector-2026-12-22-v23-notation-marks-audit/README.md",
                         R + "route-detector-2026-12-22-v31-remaining-symbols-audit/README.md"],
            "independent_truth": "PDF20 Type3 £ (sterling) numerals '3'; v31 3 short brackets each surrounding one numeral.",
            "assessment": "raw tupletNum25行：18命中真数字(conf.931–.999)、7无匹配(.079–.431)、漏2/20；v31三短括号各含一个3；数字与括号几何不是比例/组范围/onset/duration。",
            "coverage_depth": "glyph_match_audited; group_semantics_unresolved", "not_established": ["3:2比例", "整组范围/归属/onset/duration/tick"], "defects": ["D-058", "D-075"],
        },
        {
            "id": "tuplet_3", "classes": ["tuplet_3"], "audit_versions": ["v23", "v31"],
            "evidence": [R + "route-detector-2026-12-22-v23-notation-marks-audit/README.md",
                         R + "route-detector-2026-12-22-v31-remaining-symbols-audit/README.md"],
            "independent_truth": "PDF20 numeral3 glyphs,3 short brackets; v23 measured8 raw tuplet_3 boxes not range-equivalent.",
            "assessment": "raw tuplet_3 8框：6小框各覆盖1音头、一个覆盖4、一个覆盖7，不是20数字的另一表示也不构成组起止；独立组比例/范围未证，不能用于Tuplet(actual,normal)或事件归属。",
            "coverage_depth": "range_hypothesis_audited_and_rejected", "not_established": ["组范围/比例/事件归属/onset/tick"], "defects": ["D-058", "D-075"],
        },
        {
            "id": "ending", "classes": ["ending_1", "ending_2"], "audit_versions": ["v31"],
            "evidence": [R + "route-detector-2026-12-22-v31-remaining-symbols-audit/README.md"],
            "independent_truth": "PDF2 volta brackets/4 endpoints, printed Times '1.'/'2.' on p004-s02.",
            "assessment": "raw ending1/2各1行2/2命中印刷1./2.（conf.995/.936，IoU .4998/.7042与字体advance bbox）；4个spanEnd端虽命中但无父id；无反复次数/路线字段；不报裁字缺陷。",
            "coverage_depth": "literal_label_match_audited; structural_route_unresolved", "not_established": ["反复次数/播放路线", "volta括号结构/父关联", "D.S./D.C.语义"], "defects": ["D-075"],
        },
    ]
    class_rows = []
    seen = set()
    for fam in families:
        for cls in fam["classes"]:
            if cls not in counts or cls in seen:
                raise SystemExit(f"bad/duplicate class mapping: {cls}")
            seen.add(cls)
            class_rows.append({
                "raw_class": cls,
                "raw_count": int(counts[cls]),
                "family": fam["id"],
                "audit_versions": fam["audit_versions"],
                "evidence": fam["evidence"],
                "independent_truth": fam["independent_truth"],
                "assessment": fam["assessment"],
                "coverage_depth": fam["coverage_depth"],
                "not_established": fam["not_established"],
                "defects": fam["defects"],
            })
    if seen != set(counts):
        raise SystemExit(f"missing classes: {sorted(set(counts) - seen)}; extra: {sorted(seen - set(counts))}")
    family_counts = {f["id"]: sum(counts[c] for c in f["classes"]) for f in families}
    if sum(r["raw_count"] for r in class_rows) != 2281:
        raise SystemExit("row sum mismatch")

    # Evidence-derived final checks (do not retype counts in prose only).
    a33 = v33["summary"]
    a34 = v34["summary"]
    a35 = v35["summary"]
    summary = {
        "raw_classes_total": 40,
        "raw_detection_rows_total": 2281,
        "families_total": len(families),
        "raw_rows_by_family": dict(sorted(family_counts.items())),
        "unmapped_raw_classes": [],
        "unmapped_raw_rows": 0,
        "all_40_classes_have_named_audit_evidence": True,
        "distinct_audit_versions_referenced": sorted({v for f in families for v in f["audit_versions"]}),
        "raw_class_count_checksum_matches_v20": True,
        "v33_checks": {
            "raw_rows_checked": a33["raw_rows_checked_total"],
            "accent_true_matches": a33["accent"]["raw_rows_matched_to_pdf_accent_glyph"],
            "false_non_accent_rows": a33["raw_rows_checked_total"] - a33["accent"]["raw_rows_matched_to_pdf_accent_glyph"],
        },
        "v34_checks": {
            "raw_rows": a34["raw_rows_total"], "matched_true_inline": a34["raw_rows_matched_to_real_inline_accidental"],
            "false_rows": a34["false_raw_rows_total"], "missed_inline_truth": a34["missed_inline_truth_glyphs_total"],
        },
        "v35_checks": {
            "truth_measures": a35["truth_measures"], "raw_rows": a35["raw_measure_rows"],
            "truth_with_any_overlap": a35["truth_measures_with_any_raw_overlap"],
            "missing_truth_measures": a35["truth_measures_missing_any_raw_overlap"],
            "extra_duplicate_or_outside": a35["total_extra_duplicate_or_outside_raw_rows"],
            "empty_outside_boxes": a35["raw_rows_with_zero_truth_note_columns_and_zero_rest_glyphs"],
        },
        "count_equality_warnings": [
            "measure raw151==truth151 is aggregate coincidence: only130/151 true measures have any raw overlap;21 true missing and21 extra/outside.",
            "keySig raw38==truth38 all match but one active-sharp count wrong (##n reported3),3 trailing courtesy placement not distinguished, partial boxes.",
            "meterSig raw4 vs only2 true printed3/8 pairs; other2 no glyph support;33 systems lack own pair.",
            "octave_8a raw23 all match23 of24 true barre strokes,0 true octave indications;p005-s05 barre has no raw cap box.",
            "artic_acc raw12==truth12 is true glyph match; contrast artic/accid rows where count equality hides false classes.",
        ],
        "all_raw_classes_named_but_depth_not_uniform": True,
        "not_product_accuracy": True,
        "no_line_result_score_or_evidence_pack": True,
        "contract_boundary_from_v29_v32": [
            "v29 19-row field matrix and v32 7-row symbol-field fit still hold.",
            "v32:0 facts directly writable from raw to frozen LineResult; clef/key shape only; barre/tuplet-group/volta/8va-span need Q-01/RFC; Q-02 S5 evidence still blocked.",
        ],
    }
    result = {
        "schema": SCHEMA,
        "scope": (
            "Read-only V21-203 coverage closeout mapping all 40 v20 raw detector classes "
            "to committed independent audit evidence v21-v35, with explicit limits, defects and "
            "contract boundaries. Not a new detection/accuracy/field implementation."
        ),
        "inputs": {
            "v20_raw_audit": str(V20.resolve().relative_to(REPO)), "v20_raw_audit_sha256": sha(V20),
            "v29_matrix": str(V29.resolve().relative_to(REPO)), "v29_matrix_sha256": sha(V29),
            "v33_audit": str(V33.resolve().relative_to(REPO)), "v33_audit_sha256": sha(V33),
            "v34_audit": str(V34.resolve().relative_to(REPO)), "v34_audit_sha256": sha(V34),
            "v35_audit": str(V35.resolve().relative_to(REPO)), "v35_audit_sha256": sha(V35),
        },
        "method": {
            "coverage": (
                "Exact set equality asserted between v20 raw_class_counts keys (40) and the mapping "
                "families below; every raw class appears once; family counts sum to 2281. Each row "
                "lists the independent audit version(s), depth, unresolved semantics and defect IDs."
            ),
            "meaning_of_covered": (
                "Covered means a named independent check exists for that raw class; it does NOT mean "
                "correct, nor that every possible notation semantic was verified. Depth differs "
                "(boundary-only, glyph geometry, frame geometry, etc.) as each row states."
            ),
        },
        "summary": summary,
        "families": families,
        "class_rows": sorted(class_rows, key=lambda x: (-x["raw_count"], x["raw_class"])),
        "limits": [
            "Read-only synthesis of six already-seen Sor pages; no new raw inference/detector run or accuracy claim.",
            "All 40 classes have at least one named independent audit reference, but coverage depth is not uniform and some semantics remain unverified as explicitly listed.",
            "No new defect or contract change is made; all D-046-D-084 remain ledger items, unfixed.",
            "No LineResult, Score, MusicXML, AcceptedPage, evidence pack, threshold, bridge, contract, model or product code is written.",
        ],
    }
    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(
        json.dumps(result, ensure_ascii=False, indent=1, sort_keys=True) + "\n",
        encoding="utf-8",
    )
    print(json.dumps({
        "out": str(args.out),
        "raw_classes": len(class_rows),
        "raw_rows": sum(r["raw_count"] for r in class_rows),
        "families": len(families),
        "raw_rows_by_family": summary["raw_rows_by_family"],
        "all_mapped": True,
    }, ensure_ascii=False))


if __name__ == "__main__":
    main()
