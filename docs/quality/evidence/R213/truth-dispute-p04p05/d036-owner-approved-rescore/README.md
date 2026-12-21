# P-02a A · D-036 版本化订正后的 p04/p05 定点重评

日期：2026-12-22。状态：**负责人已明确回复“好，全部按建议。”，P-02a A 生效。**
本轮不改 `truth.musicxml`、`page-map`、冻结预测、响应、门槛或生产链，只新增版本化印刷对照
v2 并对**同一份冻结 r12 预测**重评分；旧 v1（含争议原值）和旧 493/495 评分卡原样保留。

## 1. 版本化订正

- 旧版本 [print-literal-p04p05.json](../print-literal-p04p05.json)：
  SHA-256 `a91492bd9cb0ff2d74e92e8fd9446032282207375013c2d5b044cb97c1f31192`，不改。
- 新版本 [print-literal-p04p05-v2.json](../print-literal-p04p05-v2.json)：
  SHA-256 `d77de7a6fe8a8e735b22825ee12ecf545524c862b0e555eb31dcd2214bf514dc`。
- 生成脚本 [apply_p02a_d036_versioned_overlay.py](../apply_p02a_d036_versioned_overlay.py)
  读取 v1 并断言其哈希，只在 `physical_by_measure["60"][20]` 和
  `event_by_measure["60"][20]` 把 `Ab5` 改为 `A5`；断言其余每个字段/元素相同。
  即只订正 D-036 的 p04 m60 第4个三音和弦最高音，D-037 与其他未决/已判内容不改。
- 依据：负责人选择 P-02a A，接受现有 7票同向、r10 像素锚定与新鲜独立 blind natural
  复核（见 [D-036 记录](../m60-chord4-top/README.md)）。

## 2. 同一预测的定点重评

- 预测未改：[r12 prediction.json](../../observation-first-adjacent-p04p05-r12-residual-adjudication/prediction.json)
  SHA-256 `72bb1a94e1dff0a4f3878feddb481a803439c059c59a3dc4f8e67a3bc032df0d`。
- 只读评分脚本 `tools/llm-omr/observation/score_adjacent_next.py` 用新版本对照层重评分，
  输出 [scorecard.json](scorecard.json)（SHA-256 `090c9d70…5b92`）。

| 口径 | 正确 | 分母 | 正确率 | 自动=预测 | 错/多 | 未覆盖 |
|---|---:|---:|---:|---:|---:|---:|
| p04 物理唯一印刷头 | **304/304** | 304 | 100.00% | 304 | 0 | 0 |
| p05 物理唯一印刷头（D-037 未决） | **190/191** | 191 | 99.48% | 191 | 1 | 1 |
| p04/p05 整组物理（P-02a 后） | **494/495** | 495 | 99.80% | 495 | 1 | 1 |
| 冻结 XML 事件口径（并列） | **494/500** | 500 | 98.80% | 495 | 1 | 6 |

- 唯一残余仍为 p05 m76：预测 `C5`、冻结 v2 仍保留 `C#5`（D-037，P-02b A 暂不订正）。
  p04 的 D-036 差异已通过新版本对照层消除；没有改 p04 m60 的预测或重调门槛。
- 边界：这是**同一 r12 预测 + P-02a 版本化对照的定点重评**，不是新页盲测、坐标级验收、
  时值/声部/读序或产品验收，也不能写成整组 495/495。旧 v1 的 493/495 与所有历史回应不变。

## 3. 复算

```bash
PY=/tmp/r210-candidates/venv-oemer/bin/python
$PY docs/quality/evidence/R213/truth-dispute-p04p05/apply_p02a_d036_versioned_overlay.py
$PY tools/llm-omr/observation/score_adjacent_next.py \
  --prediction docs/quality/evidence/R213/observation-first-adjacent-p04p05-r12-residual-adjudication/prediction.json \
  --truth-overlay docs/quality/evidence/R213/truth-dispute-p04p05/print-literal-p04p05-v2.json \
  --out docs/quality/evidence/R213/truth-dispute-p04p05/d036-owner-approved-rescore/scorecard.json
```
