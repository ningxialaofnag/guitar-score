"""Build the frozen R213 observation-first ten-page closure manifest.

This script only inventories existing evidence. It never rewrites predictions,
truth layers, responses, thresholds, or production code.
"""

from __future__ import annotations

import hashlib
import json
from pathlib import Path


HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[4]
EVIDENCE = "docs/quality/evidence/R213/"


def source(path: str) -> str:
    return EVIDENCE + path


def physical(stage: str, label: str, path: str, truth: int, predicted: int, correct: int,
             pointer: str = "physical_unique_truth_summary") -> dict:
    return {
        "stage": stage,
        "label": label,
        "source": source(path),
        "pointer": pointer,
        "truth": truth,
        "predicted": predicted,
        "correct": correct,
    }


GROUPS = [
    {
        "id": "p01",
        "pages": ["p01"],
        "measure_range": "m1-m25",
        "first_physical_stage": "r2",
        "final_stage": "r12",
        "stages": [
            physical("r2", "第二轮：局部放大与两通道测量（首个219唯一符头口径）",
                     "observation-first-p01-off-r2/summary.json", 219, 176, 156),
            physical("r3", "第三轮：普通小节分段与像素根因修正",
                     "observation-first-p01-off-r3/summary.json", 219, 203, 181),
            physical("r3_v2", "v2形状优先离线A/B",
                     "observation-first-p01-off-r3-v2/summary.json", 219, 210, 206),
            physical("r4", "未归属形状候选的受控局部补看",
                     "observation-first-p01-off-r4/summary.json", 219, 212, 208),
            physical("r5", "密集m23-m25缓存v2重放",
                     "observation-first-p01-off-r5/summary.json", 219, 215, 213),
            physical("r7", "密集低位空心恢复",
                     "observation-first-p01-off-r7/summary.json", 219, 216, 214),
            physical("r8", "独立宽空心候选准入",
                     "observation-first-p01-off-r8/summary.json", 219, 218, 216),
            physical("r9", "强核心解除模型不确定",
                     "observation-first-p01-off-r9/summary.json", 219, 219, 217),
            physical("r12", "三次独立复读的保守一致票收尾",
                     "observation-first-p01-off-r12/summary.json", 219, 219, 219),
        ],
        "first_xml_only_observation": {
            "stage": "r1",
            "label": "第一轮小节裁图首跑（XML事件口径）",
            "source": source("observation-first-p01-off/summary.json"),
            "stats": {"truth": 243, "automatic": 143, "automatic_exact": 120},
        },
        "first_evidence": {
            "kind": "summary_single_page",
            "source": source("observation-first-p01-off-r2/summary.json"),
        },
        "final_evidence": {
            "kind": "prediction_records",
            "source": source("observation-first-p01-off-r12/prediction.json"),
        },
        "final_xml_dual": {
            "source": source("observation-first-p01-off-r12/summary.json"),
            "truth": 243,
            "predicted": 219,
            "correct": 219,
            "unmatched_truth": 24,
        },
        "truth_layer": "负责人 P-01 A：正式主口径为冻结 truth-r213-p01.musicxml 的219枚唯一印刷有音高符头；冻结XML事件243继续并列，不混入主分母。",
        "truth_files": [
            source("truth/truth-r213-p01.musicxml"),
        ],
        "disputes": [],
        "related_defects": [],
    },
    {
        "id": "p02p03",
        "pages": ["p02", "p03"],
        "measure_range": "m26-m49",
        "first_physical_stage": "r1",
        "final_stage": "r5",
        "stages": [
            physical("r1", "相邻整页首轮盲测",
                     "observation-first-adjacent-r1/prediction.json", 576, 535, 502,
                     "summary.physical_unique_truth_summary"),
            physical("r2", "冻结响应零调用测量重放",
                     "observation-first-adjacent-r2/summary.json", 576, 556, 536),
            physical("r4", "两次盲变音复读后的受控准入",
                     "observation-first-adjacent-r4-guarded/summary.json", 576, 556, 540),
            physical("r5", "残余审计、像素回收与紧贴变音复核收尾",
                     "observation-first-adjacent-r5-audit-recovery/summary.json", 576, 576, 576),
        ],
        "first_evidence": {
            "kind": "prediction_records",
            "source": source("observation-first-adjacent-r1/prediction.json"),
        },
        "final_evidence": {
            "kind": "prediction_records",
            "source": source("observation-first-adjacent-r5-audit-recovery/prediction.json"),
        },
        "truth_layer": "truth-r213-p02p03.musicxml的物理唯一印刷符头576；独立印刷仲裁报告/TSV复核24小节；r5为同批审计后定向恢复。",
        "truth_files": [
            source("truth/truth-r213-p02p03.musicxml"),
            source("truth-dispute-p02p03/report.md"),
            source("truth-dispute-p02p03/measure-events.tsv"),
            source("truth-dispute-p02p03/sustained.tsv"),
        ],
        "disputes": [],
        "related_defects": [],
    },
    {
        "id": "p04p05",
        "pages": ["p04", "p05"],
        "measure_range": "m50-m86",
        "first_physical_stage": "r5",
        "final_stage": "p02a",
        "stages": [
            physical("r5", "首次按印刷对照层评分（通用回收/守卫后）",
                     "observation-first-adjacent-p04p05-r5-paired-hollow-guard/scorecard.json",
                     495, 482, 475),
            physical("r6", "相贴合弦副峰、小号头与宽空心回收",
                     "observation-first-adjacent-p04p05-r6-stack-tiny-recovery/scorecard.json",
                     495, 494, 487),
            physical("r8", "整和弦上下文的受控中间轮",
                     "observation-first-adjacent-p04p05-r8-contextual-chord-accidentals/scorecard.json",
                     495, 494, 490),
            physical("r10", "字形清点后以实际墨迹框锚定",
                     "observation-first-adjacent-p04p05-r10-pixel-anchored-glyph-association/scorecard.json",
                     495, 495, 493),
            physical("r12", "T0/H1局部定向裁决后对冻结对照层收尾",
                     "observation-first-adjacent-p04p05-r12-residual-adjudication/scorecard.json",
                     495, 495, 493),
            physical("p02a", "负责人 P-02a A：D-036 版本化订正后定点重评（零新调）",
                     "truth-dispute-p04p05/d036-owner-approved-rescore/scorecard.json",
                     495, 495, 494),
        ],
        "first_evidence": {
            "kind": "scorecard_per_measure",
            "source": source("observation-first-adjacent-p04p05-r5-paired-hollow-guard/scorecard.json"),
        },
        "final_evidence": {
            "kind": "scorecard_per_measure",
            "source": source("truth-dispute-p04p05/d036-owner-approved-rescore/scorecard.json"),
        },
        "truth_layer": "P-02a A 后采用版本化印刷对照层 print-literal-p04p05-v2.json（495物理唯一符头）：仅 D-036 的 p04 m60 第4和弦顶音 Ab5→A5，v1 与争议记录保留；P-02b A 的 D-037 仍未决（p05 m76 C#5）。规范 truth/page-map 未改。",
        "truth_files": [
            source("truth-dispute-p04p05/print-literal-p04p05.json"),
            source("truth-dispute-p04p05/print-literal-p04p05-v2.json"),
            source("truth-dispute-p04p05/arbiter-p04.json"),
            source("truth-dispute-p04p05/arbiter-p05.json"),
        ],
        "disputes": ["D-037"],
        "related_defects": ["D-035", "D-036", "D-037"],
    },
    {
        "id": "p06p07",
        "pages": ["p06", "p07"],
        "measure_range": "m87-m110",
        "first_physical_stage": "r10",
        "final_stage": "r11",
        "stages": [
            physical("r10", "独立印刷仲裁与D-038物理小节重映射后的盲测基线",
                     "truth-dispute-p06p07/scorecard.json", 547, 543, 537),
            physical("r11", "按残余逐项三票的定向局部恢复收尾",
                     "observation-first-adjacent-p06p07-r11-residual-recovery/scorecard.json",
                     547, 547, 547),
        ],
        "first_evidence": {
            "kind": "scorecard_per_measure",
            "source": source("truth-dispute-p06p07/scorecard.json"),
        },
        "final_evidence": {
            "kind": "scorecard_per_measure",
            "source": source("observation-first-adjacent-p06p07-r11-residual-recovery/scorecard.json"),
        },
        "truth_layer": "印刷对照层print-literal-p06p07.json（547物理唯一符头）；规范truth/page-map未改。D-038 已按 P-04 A 修复（见 p04a-d038-barline-stem-guard）；历史预测/评分仍保留独立物理重映射，不改旧记录。",
        "truth_files": [
            source("truth-dispute-p06p07/print-literal-p06p07.json"),
            source("truth-dispute-p06p07/arbiter-p06.json"),
            source("truth-dispute-p06p07/arbiter-p07.json"),
            source("truth-dispute-p06p07/prediction-physical-measures.json"),
        ],
        "disputes": [],
        "related_defects": ["D-038"],
    },
    {
        "id": "p08p09",
        "pages": ["p08", "p09"],
        "measure_range": "m111-m134",
        "first_physical_stage": "r2",
        "final_stage": "r4",
        "stages": [
            physical("r2", "独立印刷仲裁、调号重放与物理重映射后的盲测基线",
                     "truth-dispute-p08p09/scorecard.json", 576, 549, 525),
            physical("r3", "冻结残余审计后的三票定向恢复",
                     "observation-first-adjacent-p08p09-r3-residual-recovery/scorecard.json",
                     576, 573, 568),
            physical("r4", "紧裁复核与白隙筛除收尾",
                     "observation-first-adjacent-p08p09-r4-localization-refinement/scorecard.json",
                     576, 576, 576),
        ],
        "first_evidence": {
            "kind": "scorecard_per_measure",
            "source": source("truth-dispute-p08p09/scorecard.json"),
        },
        "final_evidence": {
            "kind": "scorecard_per_measure",
            "source": source("observation-first-adjacent-p08p09-r4-localization-refinement/scorecard.json"),
        },
        "truth_layer": "印刷对照层print-literal-p08p09.json（576物理唯一符头）；规范truth/page-map未改。D-038、D-039 均已按 P-04 A 修复（见 p04a/p04b 证据）；历史预测/评分仍保留独立重映射和局部筛除记录。",
        "truth_files": [
            source("truth-dispute-p08p09/print-literal-p08p09.json"),
            source("truth-dispute-p08p09/arbiter-p08.json"),
            source("truth-dispute-p08p09/arbiter-p09.json"),
            source("observation-first-adjacent-p08p09-r4-localization-refinement/prediction-physical-measures.json"),
        ],
        "disputes": [],
        "related_defects": ["D-038", "D-039"],
    },
    {
        "id": "p10",
        "pages": ["p10"],
        "measure_range": "m135-m146",
        "first_physical_stage": "r2",
        "final_stage": "r5",
        "stages": [
            physical("r2", "两路独立印刷仲裁与调号零调用重放后的盲测基线",
                     "truth-dispute-p10/scorecard.json", 272, 254, 250),
            physical("r3", "冻结残余审计后的三票定向恢复",
                     "observation-first-adjacent-p10-r3-residual-recovery/scorecard.json",
                     272, 268, 266),
            physical("r4", "紧裁局部化与重复碎片筛除",
                     "observation-first-adjacent-p10-r4-localization-refinement/scorecard.json",
                     272, 271, 271),
            physical("r5", "末枚菱形8倍紧裁三票一致后收尾",
                     "observation-first-adjacent-p10-r5-column-disambiguation/scorecard.json",
                     272, 272, 272),
        ],
        "first_evidence": {
            "kind": "scorecard_per_measure",
            "source": source("truth-dispute-p10/scorecard.json"),
        },
        "final_evidence": {
            "kind": "scorecard_per_measure",
            "source": source("observation-first-adjacent-p10-r5-column-disambiguation/scorecard.json"),
        },
        "truth_layer": "两路独立印刷首读一致的print-literal-p10.json（272物理唯一符头）；规范truth/page-map仍写16小节，未改。D-039、D-041 已按 P-04 A 修复（p04b/p04c）；D-041 后新登记 D-042 未修（raw flat→Bb5 vs 对照 B5）。",
        "truth_files": [
            source("truth-dispute-p10/print-literal-p10.json"),
            source("truth-dispute-p10/arbiter-p10-a.json"),
            source("truth-dispute-p10/arbiter-p10-b.json"),
        ],
        "disputes": [],
        "related_defects": ["D-039", "D-040", "D-041"],
    },
]


PAGES = [
    {"page": "p01", "first_measure": 1, "last_measure": 25, "measures": 25,
     "printed_unique_heads": 219, "first_correct": 156, "final_correct": 219,
     "final_predicted": 219, "related_defects": []},
    {"page": "p02", "first_measure": 26, "last_measure": 37, "measures": 12,
     "printed_unique_heads": 288, "first_correct": 256, "final_correct": 288,
     "final_predicted": 288, "related_defects": []},
    {"page": "p03", "first_measure": 38, "last_measure": 49, "measures": 12,
     "printed_unique_heads": 288, "first_correct": 246, "final_correct": 288,
     "final_predicted": 288, "related_defects": []},
    {"page": "p04", "first_measure": 50, "last_measure": 62, "measures": 13,
     "printed_unique_heads": 304, "first_correct": 297, "final_correct": 304,
     "final_predicted": 304, "related_defects": ["D-035", "D-036"]},
    {"page": "p05", "first_measure": 63, "last_measure": 86, "measures": 24,
     "printed_unique_heads": 191, "first_correct": 178, "final_correct": 190,
     "final_predicted": 191, "related_defects": ["D-035", "D-037"]},
    {"page": "p06", "first_measure": 87, "last_measure": 98, "measures": 12,
     "printed_unique_heads": 259, "first_correct": 257, "final_correct": 259,
     "final_predicted": 259, "related_defects": []},
    {"page": "p07", "first_measure": 99, "last_measure": 110, "measures": 12,
     "printed_unique_heads": 288, "first_correct": 280, "final_correct": 288,
     "final_predicted": 288, "related_defects": ["D-038"]},
    {"page": "p08", "first_measure": 111, "last_measure": 122, "measures": 12,
     "printed_unique_heads": 288, "first_correct": 253, "final_correct": 288,
     "final_predicted": 288, "related_defects": ["D-038", "D-039"]},
    {"page": "p09", "first_measure": 123, "last_measure": 134, "measures": 12,
     "printed_unique_heads": 288, "first_correct": 272, "final_correct": 288,
     "final_predicted": 288, "related_defects": ["D-038", "D-039"]},
    {"page": "p10", "first_measure": 135, "last_measure": 146, "measures": 12,
     "printed_unique_heads": 272, "first_correct": 250, "final_correct": 272,
     "final_predicted": 272, "related_defects": ["D-039", "D-040", "D-041", "D-042"]},
]


def sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for block in iter(lambda: fh.read(1 << 20), b""):
            h.update(block)
    return h.hexdigest()


def locked_paths() -> list[str]:
    paths: set[str] = set()
    for group in GROUPS:
        for item in group["stages"]:
            paths.add(item["source"])
        for key in ("first_xml_only_observation", "first_evidence", "final_evidence", "final_xml_dual"):
            if key in group:
                paths.add(group[key]["source"])
        paths.update(group["truth_files"])
    return sorted(paths)


def build() -> dict:
    locked = {}
    for rel in locked_paths():
        path = ROOT / rel
        if not path.is_file():
            raise FileNotFoundError(rel)
        locked[rel] = {"bytes": path.stat().st_size, "sha256": sha256(path)}
    return {
        "schema": "r213-observation-first-stage-closure-v1",
        "date": "2026-12-22",
        "status": "limited_stage_closure_signed",
        "gate_signed": True,
        "plan_source": "docs/quality/R213-observation-first-plan.md",
        "owner_decision": {
            "date": "2026-12-22",
            "user_reply": "好，全部按建议。",
            "effective": True,
            "selected": {
                "P-01": "A",
                "P-02a": "A",
                "P-02b": "A",
                "P-03": "A",
                "P-04": "A",
                "P-05": "A",
            },
            "scope": "P-05 A：仅签限定范围的十页音高符头观察样机阶段收尾；下一步只授权按 P-04 A 的 D-038→D-039→D-041 逐项修；不授权生产化、产品验收或完整真值重建。",
        },
        "p01_primary_denominator": {
            "decision": "P-01 A",
            "name": "printed_unique_pitched_noteheads",
            "count": 219,
            "parallel_xml_event_count": 243,
        },
        "canonical_truth_usage": {
            "decision": "P-03 A",
            "physical_page_boundaries_accepted": {
                "p04": "m50-m62 (13)",
                "p05": "m63-m86 (24)",
                "p10": "m135-m146 (12)",
            },
            "old_canonical_truth_not_valid_for_scoring_or_training": [
                "p04", "p05", "p10",
            ],
            "files_unchanged": True,
            "full_rebuild": "separate future round; not started by P-05 A",
        },
        "open_disputes": ["D-037"],
        "authorized_repair_order": ["D-038", "D-039", "D-041"],
        "scope": (
            "十页印刷有音高符头的记谱音高/升降还原拼写/八度多重集；P-01 A 以219唯一印刷头"
            "为p01主分母、243冻结XML事件并列；P-02a A 启用版本化p04/p05对照层，p05 D-037未决。"
        ),
        "non_scope": [
            "时值、休止、声部、读序、事件角色、完整乐谱正确性",
            "生产识别链、正式产品门槛、规范真值或page-map改写；P-03完整重建未启动",
            "整本/整曲/跨字体泛化或产品验收",
            "新模型调用或推理档位A/B",
        ],
        "totals": {"pages": 10, "measures": 146, "printed_unique_heads": 2685},
        "pages": PAGES,
        "groups": GROUPS,
        "defect_ids": ["D-035", "D-036", "D-037", "D-038", "D-039", "D-040", "D-041", "D-042"],
        "locked_files": locked,
    }


if __name__ == "__main__":
    manifest = build()
    target = HERE / "manifest.json"
    target.write_text(json.dumps(manifest, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")
    print(f"wrote {target.relative_to(ROOT)}: {len(manifest['pages'])} pages, "
          f"{len(manifest['locked_files'])} locked files")
