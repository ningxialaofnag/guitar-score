# v33 演奏法/装饰类 18 行：重音 12/12 真命中，4 个指法 1 被报成 staccatissimo，1 条斜线被报成 tenuto，1 个圈 4 被报成 fermata

2026-12-22。计划出处：`ROUTE-v2.3` §38 下一步；V21-203。只读重读同一六页 Sor PDF，使用 v22 的 35 系统 staff band；未读/重跑 detector，未改阈值、桥接、冻结契约、规则/引擎、模型或产品，未写 `LineResult`、`Score`、`MusicXML`、`AcceptedPage` 或证据包。

## 1. 独立 PDF 真值

`extract_articulation_truth_v33.py` 只取 PDF Type3 音乐字体字形和矢量路径，不读 raw：

| 独立 PDF 对象 | 数量 | 几何/字形定义 |
|---|---:|---|
| Type3 重音 `>` 字形 | **12** | T4/T5/T6 中 `char='>'` 的所有字符，保留 origin；全部在 p004-s01/02 共12个 |
| Type3 数字 `1` 字形 | **118** | T4/T5/T6 中 `char='1'` 的所有字符；只是印刷数字字形清单，不声称每个都是某种指法语义 |
| 短非水平直线段 | **16** | 非虚线 0.5pt 纯描边路径中的直线 item，长3–15pt、dx>0、绝对斜率0.02–0.6；属于多个路径，不预赋语义 |
| “圆圈+中心数字”标注 | **23** | 0.5pt 纯描边路径中闭合的两段三次 Bézier 轮廓，框内恰有一个音乐字体数字 origin；数字分布 2×2、3×13、4×6、5×2。只作几何，不把每个都断言为产品语义 |

真值全部来自同一 PDF（SHA-256 `e416dca7…b81788507`）；没有任何 raw 行输入真值脚本。

## 2. 18 行 raw 候选对账

raw 快照中这四类共 **18** 行：`artic_acc` 12、`artic_stacciss` 4、`artic_ten` 1、`fermata` 1；18/18 无 attrs。

| raw 类 | 行数 | 独立 PDF 命中 | conf | 结论 |
|---|---:|---:|---|---|
| `artic_acc` | 12 | **12/12** 对应 Type3 `>`；PDF 总12个，全部唯一命中，无多/漏 | .966–.997 | **真印刷重音字形**。glyph origin 在 raw 框内(0.5pt容差)；origin_x−raw左缘 **-0.005–0.27pt**、origin_y−raw下缘 **-0.225–0.075pt**。本类无新缺陷 |
| `artic_stacciss` | 4 | **4/4** 唯一对应印刷 Type3 数字 `1`（T4/T5）；4个不同数字字形，origin 均在 raw 框内 | .066–.447 | **不是** staccatissimo 楔形记号；raw 把数字 `1` 指法字形候选报成 staccatissimo。登记 D-076 |
| `artic_ten` | 1 | **1/1** 只对上一条 0.5pt 短斜直线：p002-s04 det52，端 **(281.88,489.0)–(289.44,488.0)**，长 **7.6258pt**、绝对斜率 **0.1323**、signed angle **-7.5351°**；两端均在 raw 框内 | .111 | **不是水平 tenuto 横线**；raw 框对到的是两音之间的短斜线（同绘图还含一个圈2）；不据此猜它是何种原文连线。登记 D-077 |
| `fermata` | 1 | **1/1** 对到一个闭合双三次 Bézier 圆 + 中心印刷 Type3 数字 `4`：p004-s03 det59，raw中心[488.1375,407.7625]、圆心[488.095,407.75]，中心距 **0.0443pt**；与圆轮廓 bbox IoU **0.7267**；含 `4` origin[485.48,407.5] | .339 | **不是 fermata 弧**；实际是PDF 23个“圆圈+中心数字”标注之一（含4）。登记 D-078 |

**不把数字清单当指法真值**：118个音乐字体 `1` 是全六页印刷数字1字形清单；4条 staccatissimo raw 只是落到其中4个，不能因此声明它们都是正确的左手/弦号语义（D-044/Q-01 仍未决）。同样，23个圆圈数字的几何不等于所有圈号的产品语义，只证明 raw `fermata` 框中心对的是圈4。

## 3. 结论与边界

- 本轮 18/18 raw 行都能找到独立可见 PDF 对象；其中 **12条重音是真匹配**，另外 **6条（4 staccatissimo+1 tenuto+1 fermata）是误类**：实际为数字1、短斜线、圈4。
- **D-076（未修）**：`artic_stacciss` 4/4 是印刷数字 `1`，不是 staccatissimo 楔形符号；conf .066–.447。误标数字不能当已识别演奏法或已识别指法（指法字段/独立检测仍 D-044/Q-01）。
- **D-077（未修）**：`artic_ten` 唯一行 conf .111 对到长7.6258pt、斜率0.1323、-7.5351°的短斜矢量线，不是水平 tenuto 线。
- **D-078（未修）**：`fermata` 唯一行 conf .339 中心精确落在圈4（23个圈数标注之一）上，不是 fermata 弧。
- 独立真值只覆盖可见 Type3 `>`/数字1、短斜线、圆圈数字这些几何；不证明六页所有演奏法/装饰符号的召回、不证明全曲无其他 fermata 或 staccatissimo，也不把它们写成产品准确率/K1–K6/整本盲测。
- 未改冻结契约/桥接/阈值/规则/模型/产品或开关，未造 `LineResult`/`Score`/`MusicXML`/`AcceptedPage`/证据包。D-044/Q-01 的独立指法字段/证据未决不变；本轮仅登记，不修、不把 `1` 塞进指法字段。

## 4. 复现与哈希

```bash
D=docs/recognition-v2.1/evidence/route-detector-2026-12-22-v33-articulation-fermata-audit
/tmp/r210-candidates/venv-oemer/bin/python "$D/extract_articulation_truth_v33.py" \
  --out "$D/sor-articulation-vector-truth-v33.json"
python3 "$D/audit_articulations_v33.py" \
  --out "$D/articulation-vector-audit-v33.json"
```

真值与审计各在两个异路径输出复跑；各自与仓库版本 `cmp` 逐字节相同，两路之间也相同。SHA-256：

- `extract_articulation_truth_v33.py`：`5b10f05f9355ff6f2122402ef01b738d67f7312a40db7f81dd970ea8e9b769bc`
- `audit_articulations_v33.py`：`e305f88a939ffcbae84c64ed5ab7cc377ddd528ce9a075c15063e7e203a068a8`
- `sor-articulation-vector-truth-v33.json`：`65d244f1ec3b083bfbcbb73775264514fbb4e5c44eff576cbc6c6a886c9f409d`
- `articulation-vector-audit-v33.json`：`4aac7f13bc12f3491e618198d22cfbf1ec6ac032edad6b082eb873a5b3a1f716`

## 5. 收尾

- **计划出处**：`ROUTE-v2.3` §38 下一步；V21-203。
- **完成项**：独立从 PDF 提取12个重音`>`、118个音乐字体数字1、16条短非水平线段、23个圆圈数字标注；对账全部18条演奏法/fermata raw 行，确认重音12/12真命中、staccatissimo4/4实为数字1、tenuto1/1实为短斜线、fermata1/1实为圈4。
- **新登记的问题**：D-076（4条 staccatissimo 是数字1字形，未修）；D-077（tenuto行是短斜线非水平 tenuto，未修）；D-078（fermata行是圈4标注非 fermata弧，未修）。
- **下一轮计划项**：仍在 V21-203，只读审计 v20 raw 尚未独立核验的 `accid_*` 65行候选（sharp48/natural9/flat5/dsharp3）对独立PDF变音号字形/几何，区分真实临时变音号、印刷指法数字误标与其他来源；只登记，不改 D-044/Q-01 字段、不改阈值/契约/桥接/Score，不跳 V21-501。
