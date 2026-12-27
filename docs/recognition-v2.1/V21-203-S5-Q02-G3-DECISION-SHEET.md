# V21-203 · S5/Q-02-G3 决策单：是否新增页级汇总与证据包（v54）

日期：2026-12-22。计划出处：[ROUTE-v2.3](ROUTE-v2.3-SYMBOL-DETECTOR.md) §60 / [实施计划](IMPLEMENTATION-PLAN.md) V21-203 v53 的下一项。**状态：待用户决定，本稿是收口的建议，不是批准、契约或实现。** 本轮只把 v37/v49/v50–v53 的事实和选项合并；不改 KMP/契约/producer/模型/产品，不实现页编码/finalizer/bundle/verifier，不造真实结果/证据/Score，不新增动态测试，不联网。下表的“批准”均指**用户另行明确批准**，审计报告自身不授予任何权限。

## 1. 一句白话 + 要用户决定的内容

**问题**：现在可以逐行识别、逐行检查，但不能把一页里多行的最终结果正式合成为“一份可复核的整页结果和整页证据包”。是否允许新增这一步（只新增这一步的契约、纯代码和测试；不改已有格式/功能，不接产品）？

**助手建议：只批准这一步（`G3-APPROVE-BOUNDED`）**。若同意，可明确回复：

> 批准 Q-02-G3：按页级 finalizer + 页级证据包方向，由 A0 定义并新增所需的新契约，先做纯函数、测试和文档；不改已有单行结果/证据/冻结 Score，先不接产品，其它待决项仍分别待定。

这不是“识别已经可用”或“整条链路完成”。批准只解锁缺失的**页级汇总/证据层**，不会让现有占位小节/空节奏变成真实乐谱，也不会自动产可演奏的 `Score`。

## 2. 可选项（只选其一；未选前保持现态）

| 选项 | 内容 | 影响 | 建议 |
|---|---|---|---|
| **G3-APPROVE-BOUNDED** | 批准新增页级 finalizer + 页级证据包；由 A0 定稿新版本契约，之后按计划实现纯代码/测试/文档 | 解锁多行→一整页规范结果/一份页 evidence/可验证据包；不触及冻结 Score、S4、旧单行包、产品 | **建议** |
| G3-DEFER | 暂不批准，保持只读研究 | 无越界风险，但页级证据只能继续停留在合成夹具/提案，S5 仍不实现 | 合法现状，不推荐长期停留 |
| G3-PARTIAL-CODEC-ONLY | 只批准规范编码/验包，不批准聚合生产者 | 可有编码门，但没有诚实多行生产者，仍不能产生正式页证据，S5 仍阻塞，收益低 | 不建议 |

没有“默认同意”：不回复即维持 `pending_user_decision`，本轮/后续不把沉默当批准。Q-02-G3 与 G1/G2/G4、Q-06 是分开的决定，不能把批准 G3 解释为全部同意。

## 3. 为什么只批这一步就够推进、为什么仍不等于 S5 完成

- 已核实的缺口是**页级生产者/边界**：冻结 `recognition.evidence/1.0` 的字段是页级，但现有 `S4VerificationOutcome.toRecognitionEvidence` 每行各给一份页形状 evidence；`RecognitionEvidenceBundleBuilder.build` 只收一条 `LineResult`，checksums 只有单行 `line_fingerprint`；core main 无页 result 契约/编码器/finalizer/页 bundle/verifier（v50–v53，v54 重新核对当前仍为 0）。
- v53 把页结果/包的最小方向做成只读候选：**C1** 独立版本页结果 envelope + 按 manifest 顺序的完整 1.0/1.1 行 DTO，typed 固定字段序/紧凑 UTF-8，结果哈希只覆盖实际字节；**B1** 独立四文件页包（原始 `manifest.json`、规范 `result.json`、唯一一份页 `evidence.json`、`checksums.json`），包根哈希记到包外。**这些名称/细节仍是建议**，A0 在批准后定稿，不能把候选当契约。
- 批准后新增页层是实际可落地的软件开发（契约、代码、正反测试、三端编译）；但 **Score 仍需 G1/G2**：`Score` 的 18 个必填中提案上下文只覆盖 7；未覆盖 11=`version/parts/measures/playback_map/slurs/tempo_map/key_signatures/time_signatures/rehearsal_marks/revision_history/unparsed_nodes`。`parts` 无来源/批准默认，真实小节/节奏/声部/元信息仍缺，v45 p001 的四行仍只有合成小节与空节奏，AcceptedPage/真实 evidence/ScoreAssembler 实现均 0。**页证据不能把这些字段变真。**

## 4. 若 G3 获批准：具体授权范围（建议稿，供裁定）

### 4.1 可以新增/实施的（只在获批准后）

1. **A0 新版本契约**：页结果规范编码契约/结构（以 v53 C1 为起点）；页证据包版本、四文件名、checksums/根算法（以 B1 为起点）。只新增版本化页级契约，**不修改**现有 line-result 1.0/1.1、page-manifest、recognition-evidence、violation 的冻结含义/字段，不改 `Score`，A0 才写 `contracts/`。
2. **纯 KMP 规范编码 + 严格 decode**：对 1.0/1.1 行和页 envelope 固定字段顺序；完整保留 observations/uncertainties/null/顺序；任一个字段、一条 observation、顺序变化都改变实际字节哈希；严格读入后 typed DTO 相等且重编码字节一致；禁止以 parse 成功或非规范空白冒充规范字节。具体类名待 A0/实现，不在本决策单先造符号。
3. **页级聚合器/finalizer（纯函数，不调模型）**：按 manifest 顺序核对每系统恰一条最终行/校核 outcome；校验页身份/来源/预处理/裁图/结果绑定；将 calls/violations/corrections/pending 按顺序聚成**一份**页级 `RecognitionEvidence`；完整保留 1.1 observations/uncertainties；缺行、多行、乱序、跨页、失败行一律不产成功页/证据包；只到建议稿/证据包，不宣称 G2 或产品验收。
4. **页级 bundle builder + 独立 verifier**：四件包实际字节互相绑定，manifest 原字节参与哈希，`result_json_sha256` 只来自实际规范 `result.json`；verifier 从字节重算全部链并再次解析/比对，不能信 runner `completed`/断点。旧单行三文件 builder 保持不变。
5. **测试与证据**：把 v51 的 24 条 AC 与 v53 的 8 条 ENC +10 条 BND 落成真实条件测试（现均为未执行计划），覆盖正例/反例/三端金字节/输入篡改/unknown 与 observation 保留；用合成夹具可验证页层本身，不能当真实识别或 K1–K6；同步文档/进度。

### 4.2 不因批准 G3 自动获准的

- **不改冻结 `Score`/现有契约**；不补猜 `parts`/调弦/发声换算/version/revision_history/小节/拍号/节奏/声部/调号/速度/playback/rehearsal/unparsed nodes；这些仍由 G1/G2 决定，缺真实来源就阻塞留 pending。
- **不修 D-088 / D-089，不改 runner 或旧单行 encoder 来顺手修 bug**。D-088 未修：页层必须独立重验，不能把 runner 当验收器；D-089 未修：现有证据 encoder 对 correction 任意 Map 插入顺序敏感，A0 要在新契约中明确批准的 evidence 输入/编码边界；如它阻挡批准后的工作，按流程停报/登记，不在 G3 内私修。
- **不碰 S4 自动校核/误报规则（Q-06 未决）**；finalizer 只保留输入已给 active violations/pending，不重解释成 resolved、不偷消音；O-05/O-07 仍待定。
- **不切产品/不删旧 OMR/不调模型/不联网/不写真实 Score 库/不冒充真实识别**；证据仍只到纯对象/字节，独立工作区落盘策略与产品数据归属另定。S2 真实行准确率、S4 自动纠正能力、S5 全链路、K1–K6 均未由本批准完成。
- **不带入其他待定值**：POL-02 stage_timings 来源/顺序、POL-03 wall_ms API、POL-04 零调用 cost、POL-05 跨系统重复 id 仍待 A0 批准后定稿；本单只给建议（下表），未自行拍板。

## 5. 批准后要 A0/A6 收口的页层细节（建议，尚未定稿）

| 项 | 建议口径 | 现态 |
|---|---|---|
| 编码/结果版本（POL-01） | C1 typed 多行页 envelope，独立版本名；逐行保留自身 1.0/1.1；固定字段/数字/字符串/转义/严格 decoder；规范字节 SHA-256 即页结果指纹。完整嵌套字段表与跨端金字节待 A0 落契约 | 建议，未批/未实现；v53 的 Python compact 示范不是产品编码器 |
| 页包（AC-22） | B1 独立四文件包；原始 manifest 字节、唯一页 evidence、规范 result、checksums；无签名夸称，外部可信根记录 bundle hash；不改旧单行包 | 建议，未批/未实现 |
| 空页/无谱（AC-17） | **不**静默产可演奏成功页或填 `lines=[]` 冒充证据；返回明确的 skipped/rejected 非接受结果（若需记录，定义 typed 状态），不产 AcceptedPage/bundle | 推荐；A0 在批准后定具体类型/返回语义 |
| wall_ms（POL-03） | 只收调用方显式实测的页墙钟（非负整数），缺失即失败；绝不拿 call latency 合计/stub 0 代替 | 推荐；API/字段名由 A0 定 |
| stage_timings（POL-02） | 只复制显式测量，不拿 calls 推算；`[]` 只表示未提供，不证明全阶段 0/完整 | 来源/顺序仍待 A0 |
| 零调用 cost（POL-04） | 本单不擅定；A0 必须区分“无调用”与“显式已知零费用”（后者保留 0.0；任一调用未知总费用 null）并写进测试 | 仍未定 |
| 重复 id（POL-05） | 绝不静默去重/改 id；A0 选“保序保留并显式报冲突”或“拒绝”其一并测 | 仍未定 |
| pending/Q-06（POL-06） | 只保留已给定未解项和 active violations；不自动误报消音/不重新解释为 resolved | Q-06 待用户 |

**风险/顺序**：D-089 是既有编码层缺口，新增页 evidence 仍会调用现有 `RecognitionEvidenceJson`。A0 需在契约/测试中明确批准的输入类型与确定字节；当前 S4 的 linkedMap 构造未被证明受影响。若实现中发现它实际阻断，按推进铁律只登记/停报，不顺手改编码器/旧契约。D-088、D-089 及 D-046–D-089 其余项也不在本轮修。

## 6. 验收追溯（都是待实现计划，不是本轮已跑）

- v51 **AC-01–AC-24 共 24 条，executed=0**：页身份/来源/结果和校核覆盖/失败隔离/聚合完整性/账目/规范编码/页包/断点独立重验/输出契约。其中 **AC-17** 空页政策由本单建议收窄、**AC-19** wallMs 口径待 A0、**AC-23** 仍须 finalizer 独立重验（D-088 不复用 runner 证明）。
- v53 **ENC-01–ENC-08（8）与 BND-01–BND-10（10）全部未执行**；v53 真跑过的只有对旧单行编码器/打包器的 3 个合成探针、以及 Python 字节敏感性小例，v51 真跑过的只有旧 runner 17 个合成探针；都不能当新页实现通过。
- 现有不合法的路径已有动态证据：v51 runner 13 负例仍报成功（其中 10 直接同 D-088）；v53 旧单行 builder 在 evidence 声明哈希自洽时接受无行信息 `{}`、但不解析 result、不把 result 和行比较，且哈希不符时抛 `IllegalArgumentException`；v53 还证明相等 DTO 的 Map 异序可致不同 SHA-256。**页级新实现必须把这些反例纳入自己的验收，不得以旧接口的通过/哈希相等替代。**

## 7. 仍待决定（分开记，不互相代替）

| 编号 | 待决定 | 对批准 G3 的影响 |
|---|---|---|
| **Q-02-G3（本单）** | 是否批准新增页级 finalizer + 页级 bundle；按建议范围先做纯函数/测试/文档 | 不批：保持只读，不能新增页契约/实现；批：只解锁 §4.1 |
| Q-02-G1 | context 是否补 `parts`（或批准推导规则）；version/revision_history 政策；书写→发声音换算 | 不决就不能诚实产完整 `Score`（18 必填只覆盖 7）；不阻止单独批 G3 的页证据层 |
| Q-02-G2 | playback_map/tempo_map/rehearsal_marks/unparsed_nodes 谁产、缺失是否阻塞；真实小节/节奏/声部等上游 | 不决就 S5 装配仍阻塞，页证据不补语义 |
| Q-02-G4 | D-088 处理顺序；是否接受页 finalizer 自带独立重验、不依赖 runner | D-088 仍登记未修；不碰 runner，页入口必须独立重验 |
| Q-06 | S4 对误报消音/只改 event 的裁定（v49 四档 A–D；16 条条件测试未执行） | 不决就让自动校核保持隔离；G3 不动 S4 |

**下一步只在用户明确批准 Q-02-G3 后**：按上面范围让 A0 先定新契约/精确字段与边界，再实现 KMP 纯函数/测试，按三端与全量回归验证；批准前保持只读。若用户暂不批准，就停在此边界，不自行换路线/扩大范围。

## 8. 交付与复现

- 机器报告：[q02-g3-decision-sheet-v54.json](evidence/route-detector-2026-12-22-v54-q02-g3-decision-sheet/q02-g3-decision-sheet-v54.json)，SHA-256 `67874f6c576bf17d04967cae4eb99fab9bbc5b66bdf25aa5a795da574723347d`。
- 生成脚本：[assemble_q02g3_decision_v54.py](evidence/route-detector-2026-12-22-v54-q02-g3-decision-sheet/assemble_q02g3_decision_v54.py)；[README](evidence/route-detector-2026-12-22-v54-q02-g3-decision-sheet/README.md)。脚本仅读前证据/当前源码/schema 并算哈希，断言既有 24+8+10 待实现、7/18 覆盖、0 页实现、D-088/D-089 在册；两次不同工作目录重跑 JSON 逐字节同（无时间戳/临时路径/模型）。
- 报告 `decision_state` 明确全部 pending、`approved_by_this_report=false`；没有生成页契约/代码或任何真实/完整验收结果。

## 9. 收尾

- **计划出处**：V21-203 / S5-Q-02 v53 下一项（收口 Q-02-G3 决策单）。
- **完成项**：把 v37/v49–v53 收成一张可选择的决策单：一个白话问题、3 个选项与建议、批准后的有限范围/明确不授权项、建议口径、24+8+10 验收追溯、G1/G2/G4/Q-06 分开待决；机器报告反复运行一致。未实现/修改任何 KMP/契约/producer/模型/产品，未新增动态测试/真实数据。
- **新登记的问题**：0（D-088/D-089 保持未修；POL/AC 待定不是新 D）。
- **下一轮**：等用户明确批准 Q-02-G3；批准则按 §4 先让 A0 定新页契约/边界再实现纯函数与测试；未批准则不越界，只可继续不涉及新页 API 的只读准备，S5/真实识别不冒充完成。
