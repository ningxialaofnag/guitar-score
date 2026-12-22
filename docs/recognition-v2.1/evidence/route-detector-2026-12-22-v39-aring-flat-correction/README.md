# v39 v34「inline flat」真值纠错：15 个都是 `å` /aring 装饰字形，不是变音号

2026-12-22。计划出处：`ROUTE-v2.3` §44「Q-01 未批前只读复核」、V21-203。只读核对 v25 与 v34 两份既有独立 PDF 真值；没有重跑检测器/模型，没有改阈值、草案、冻结契约、KMP、桥接、规则、产品，没有写 `LineResult`、Score、MusicXML、`AcceptedPage` 或证据包。

## 1. 发现：同一批 15 个 `å` 被两套真值给了互斥用途

- v34 提取 PDF Type3 音乐字体的 `å`（字体字形名 `/aring`）15 个，把它们按外形列为 `inline flat`。v34 的 71 个 inline「accidental-like」由此含 `flat 15`。
- v25 已独立从同一 PDF 确认：17 个小号 `ä` grace 头中，15 个单头组各有一个 `å` 装饰字形，位置在每个 grace 短符干顶端；另 2 个头是一组带斜划的连梁 grace 对，无 `å`。
- v39 逐项比对：**15/15** 个 v34 `flat` 与 v25 `aring` 按 page/system/font/origin 精确双射；记录的 bbox 最大差 0.0004 pt 只是存储小数位差。全部 15 个：aring 原点 x=短符干 x、原点 y=短符干 y0、短符干 y1=grace 头 y，干长 10.0 pt，干在头右 3.43–3.63 pt，0 层梁。它们是挂在 grace 短符干顶端的 `å` 装饰记号，不是位于音符前、与音头对齐的降号。
- v34 全 174 个 accidental-like glyph 中 `å` 恰这 15 个；103 个调号字形不含 `å`。因此这六页的 inline 变音号真值应改为 **56 = sharp 41 + natural 8 + double_sharp_x 7**；**真实 flat 字形 0**（只限这六页已见集，不外推全曲/盲测）。

## 2. 更正后的 raw 几何指标

| raw 类 | raw 行 | 独立真字形 | 真命中 | 假行 | 漏真字形 | raw 精确率 | 真字形召回 |
|---|---:|---:|---:|---:|---:|---:|---:|
| `accid_sharp` | 48 | 41 | 41 | 7 | 0 | 85.4167% | 100% |
| `accid_natural` | 9 | 8 | 8 | 1 | 0 | 88.8889% | 100% |
| `accid_flat` | 5 | 0 | 0 | 5 | 0 | 0% | 不适用（分母 0） |
| `accid_dsharp` | 3 | 7 | 1 | 2 | 6 | 33.3333% | 14.2857% |
| **合计** | **65** | **56** | **50** | **15** | **6** | **76.9231%** | **89.2857%** |

仅候选框对可见字形的几何，不是产品识别准确率；也不写 alter、音高或变音作用域。D-079 的 **「raw `accid_flat` 5/5 假，精确率 0」仍成立**（5 行分别是 4 个印刷数字区域、1 条曲线弧），但「漏 15/15 个真 flat、recall 0/15」作废：真值为 0，召回无定义。D-080 的双重升号漏 6/7、D-081 的 sharp 全召回但多 7 假、D-082 的 natural 全召回但多 1 假均不变。

## 3. 下游影响与边界

- v38 的 `accidental.observed_truth` 仍写 inline 71（含 flat15）、`missed_true_inline=21`；应按本审计更正为 inline 56（flat0）、漏 6。v38 未改历史 JSON/脚本。
- **v38「0/8 类能组成完整诚实观察对象」的结论不变**：校正后的 56 个真 inline 变音号仍没有 `event_ids`，而草案的 `accidental` 必填至少一个已接受事件引用；不能拿字形框冒充已绑定事件。v37 schema 草案、O-01–O-04 四项待决点均不受影响，`flat` 仍可保留为其他谱面的合法 glyph 枚举值。
- 新登记 **D-086**：v34 把 15 个 aring grace 装饰字形按外形误纳入 inline 变音号真值，连带 v38 计数错误；只登记未修，不改 v34/v38 原文件。D-079 仅上述召回口径撤回，已在缺陷台账注记。
- D-046–D-085 保持未修（本轮无产品源码/阈值改动）；Q-01/Q-02 仍待用户批准，不能据此改契约或产正式观察项。

## 4. 复现

```bash
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v39-aring-flat-correction/audit_aring_v39.py
```

仓库、`/tmp/v39-alt-a.json`、`/tmp/v39-alt-b.json` 三份输出 `cmp` 逐字节相同。脚本 SHA-256 `ff9b8398b4c4434afd5907e92c387cd17389e336e207a4dab4347cf00d39c8e0`；报告 SHA-256 `b53ca0892da31fae2561c040140f7d5d09907d6794ec96e3a8d5bb329ae177e0`。脚本断言输入计数、15/15 双射、符干对齐和更正后的指标，任一前提漂移会直接失败。

## 5. G0 实跑

提交 `dd529b2e` 后执行 `JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home ROLE=A0 VISUAL_SKIP=1 bash _ci/g0.sh`：KMP jvm/iosArm64 编译、A0 写权、依赖方向/platform、core 无平台依赖、契约快照未变、提交格式、改动规模 **9 文件 / 325 行**、无写权目录均通过；视觉按 `VISUAL_SKIP=1` 跳过。**总门禁只卡既定 `T-XXXX` 卡号检查**（沿用 V21 文档/证据提交惯例，未伪造卡号）；D-085 的 DATA_GLOB 排除问题未修，本轮未触发。G0 不改变上述事实，也未修任何既有缺陷。
