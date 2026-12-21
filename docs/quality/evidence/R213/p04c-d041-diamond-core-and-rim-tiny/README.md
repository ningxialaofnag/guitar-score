# P-04 A 第三项：D-041 符干并入菱形头漏检与空心边缘 tiny 重复（检测器已修）

日期：2026-12-22。授权：负责人“好，全部按建议。”后，P-04 A 顺序为
**D-038 → D-039 → D-041**；D-038、D-039 已完成，本文件只记录第三项 D-041。
未改任何已冻结预测、响应、真值、评分、模型提示词或生产 Kotlin 识别链。

## 1. 先失败后修

改实现前新增两条测试，均先失败：

- `test_d041_stem_joined_diamonds_are_detected_on_frozen_p10`：逐条要求 p10 r2
  冻结图的 m143/m144/m145/m146 检出7枚 `stem_joined_diamond_core`（坐标、core 尺寸/面积
  精确匹配）；修前四处集合差7枚全缺。同时要求六个相似大小的左侧谱号卷圈、余下页面上的
  圆形峰不进入该类。
- `test_d041_rim_tiny_duplicate_is_removed_but_genuine_tiny_graces_remain`：要求 p10
  m137 的 rim tiny F176、m139 F192、m143 F212 不再成为候选；保留 m139 真小音符 F35 和
  p01 m9/m11 两个合法 `tiny_distance_peak`（F7）。修前 F176 等仍会返回。

## 2. 根因与两处修复

### A. 符干并入的实心菱形头漏检

原 `notehead_measure_v2.filled_core_candidates_v2()` 只接受 compact diamond
`15–20 × 13–17、peak<normal_threshold、area≥100` 的连通核心。符干并入菱形后，真实核心
变成 15–21×13–20、peak14.8–17.18、area107–156，跳出旧盒；部分又低于 normal 通道。
局部审计曾用 ±30px 锚点逐一量到（`p10-r3 targets` 的 X0/X1），但未改全局检测器。

现在新增独立的 `stem_joined_diamond_core` 类，不放松旧 normal/compact/tiny 门：

- `DIAMOND_PEAK_MIN=14 ≤ peak < 18`；
- 两条 core 边长都在 12–24，且**长边≥18**（并入符干后相对compact盒伸长的结构证据）；
- area 100–180。

为何长边≥18：本页六个相似尺度、逐系统重复的**左侧谱号卷圈** peak 为15.2–15.6、
core 为13–14×15–17，长边仅15–17；若只按面积/peak放宽会把它们误当符头。加入长边条件
后，它们仍被拒绝；7枚被漏的真实菱形恰好长边18–21。没有把“符干并入”简化成全局降门槛。

### B. 空心边缘 tiny 重复候选

`shape_candidates()` 原先把独立填充检测与空心检测直接相加，`tiny_distance_peak`
在已检出空心头深色上缘的同一位置也形成低阈值距离峰。p10 m137 H4（G3，38×26）的
F176（15×9、area72、peak9.59）中心只距 H4 中心16.824px，被当成额外实心 A3。

现在 `shape_candidates()` 对 `tiny_distance_peak` 加几何去重：若 tiny 中心落在任一
已检出 hollow 白腔的包围盒外沿3px内（`|dx|≤w/2+3 且 |dy|≤h/2+3`），视为该空心头的
暗环碎片，不再作为独立形状候选。真小音符与空心头不重叠者保留（p01 m9/m11 F7、
p10 m139 F35）。

## 3. 同批冻结 p10 原图/原响应的零新调复算

[recheck_d041.py](recheck_d041.py) 只读冻结 p10 r2 prediction 的 `views` 与
`runs/p10/preprocess` 原图，用当前 shape v2 重算，**不修改任何冻结文件、调用模型0次**。
结果在 [recheck.json](recheck.json)：

| 版本（同一 p10 r2 输入，印刷唯一符头272） | 自动 | 正确 | 错/多 | 未覆盖 |
|---|---:|---:|---:|---:|
| 冻结r2基线（D-039/D-041修前） | 254 | 250 | 4 | 22 |
| 仅D-039修复后（上一项证据） | 252 | 251 | 1 | 21 |
| **D-039+D-041后** | **255** | **254** | **1** | **18** |

- **7枚真实菱形全部成为检测候选**：m143 两枚（F23 953,309 peak14.8 17×19×122；
  F19 1256,272 peak15.4 16×19×111）、m144 F18（988,308）、m145 F20/F21
  （1344,349；1846,311）、m146 F5/F4（78,34；82,162）。与 `p10-r3 targets` 局部 X0/X1
  坐标逐项一致（映射见 JSON `stem_joined_candidate_mappings`）。
- **自动结果**：其中4枚有对应冻结 raw report，被自动重新配上：m143 G5、B5；
  m146 B6、Bb5。其余3枚（m144 F18、m145 F20/F21）本页原始粗报无对应报告，现只是
  shape候选、没有自动记音；这说明修的是检测器，不用真值或审计标签强行补报告。
- **F176消失**：m137自动24→23、移除错误 A3，F176 不再出现于候选或 notes；剩余的
  唯一 `tiny_distance_peak` 是 m139 F35（144,172），不是空心头边缘碎片。F176、F192、
  F212 三个 rim tiny 全部消失。
- **分项变化**：m137 24→23(-A3)；m138 21→19(-A4×2；D-039)；m143 21→23(+G5,+B5)；
  m144 22→22(-E5,+G5；D-039 的合法 F21)；m146 6→8(+B6,+Bb5)。
  与冻结r2比总正确250→254（+4），错/多4→1，未覆盖22→18。
- **新登记 D-042（不连修）**：新检出的 m146 F4 配有 raw `accidental=flat` 的旧报告，
  自动音高为 **Bb5**，而冻结印刷对照为 **B5**；这是新检测器暴露的模型原始变音误读。
  本项只授权 D-041，不顺手改它；D-042 记入台账留给后续。因此当前唯一剩余自动错拼写是
  Bb5，不是要把254说成全部正确。

## 4. 验证与边界

- 观察回归 **68/68 通过**（新增 D-041 两条单元测试 + 冻结复算一条；D-039的复算脚本
  已固定回放 pre-D041 候选清单，重跑输出同字节）。
- 阶段门 verifier 仍 `gate_signed=true / 51锁 / 28阶段 / 2685头 / P-02a 494/495`；
  历史冻结 R2/各审计恢复分数、规范 truth/page-map 与生产测试链未改。
- 边界：这是 p10 r2 的**修后诊断 replay**，不是新盲测或产品验收；最终历史阶段
  272/272 仍是“先审计+三票恢复”的结果，不拿本复算替换。三项 P-04 已做完，
  是否继续 D-042 / 规范真值重建 / 生产化，不在本次授权内，留待负责人裁定。

## 5. 复算

```bash
PY=/tmp/r210-candidates/venv-oemer/bin/python
$PY docs/quality/evidence/R213/p04b-d039-cross-kind-association/recheck_d039.py
$PY docs/quality/evidence/R213/p04c-d041-diamond-core-and-rim-tiny/recheck_d041.py
$PY -m unittest tools/llm-omr/observation/test_observation.py
```
