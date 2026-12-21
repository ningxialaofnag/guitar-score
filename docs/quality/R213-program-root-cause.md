# R213 · 程序侧根因追查：116 个未标不确定的错漏

日期：2026-12-21。范围：R213 p01 的初识、盲读、差异校准、终审、两轮复核及
`calls.json` / `snapshots` / 模型输入与裁块。**本轮仍只做诊断和留证**：没有改生产代码、
校验器、门槛或真值，没有修阻塞项，没有启动《开发手册》《实施计划》。

## 结论

1. **“116 个错漏未标不确定”绝大多数发生在第一张模型回话，不在合并/复核。**
   116 个中 **109 个（94.0%）初识已经不严格正确**，6 个在差异校准被改坏，1 个在 verify_1
   被改坏。初识 87 严格正确、最终 87，净收益为 0。
2. **初识 87/243 不能归为“模型能力不行”。R212 旧路径的 97.12% 不是单次视觉直读，而是模型
   反复调用读图/像素工具得来的。** 旧子代理自查：s6 用 4 次 `read_image` 后，又跑了约
   60 条 PIL/NumPy 墨迹、谱线、符干、符头、横梁测量和 ASCII 放大核对，这一行 60/60；s3 也读了
   小节级裁图并再生成了 m12 放大图。R213 产品化把这类步骤去掉了：每次初识只是一次 Messages
   调用，同时塞 full/left/right 三张图，没有工具、没有测量、没有小节级回看。同一 s6 图在
   R213 初识只有 17/60，盲读 0/60。
3. **程序侧已确认的放大器**：粗 bbox 被当裁图依据且从未被校正，25 小节里 13 小节裁图捕获
   目标墨迹不足 90%、7 小节不足 70%、3 小节不足 60%，16 小节混入邻小节；校准/复核 prompt
   又不说明图片顺序，模型真的把 m24/m25 的 crop 角色认错；系统起点属性丢失并把 2/2 反填进
   m17–25 的复核；旧 uncertainties 原文回灌，模型没再列就被程序当作已解决；evidence 门
   只查“有字、裁块 id 存在”，不查证据正确性；`temperature=0` 实际未发送，同一请求两次
   初识得到 87 和 8。
4. **本地图不糊、未在本地缩小。** 18 张系统 JPEG 对 PNG 的 PSNR 52.4–54.6 dB、线距 37.5–38.1px、
   四边留白至少 28px；故障发生在直接模型调用这条通路与随后的坏裁图/总结，不是本地预处理丢像素。
   服务端有没有再缩放，归档只能看到模型自述和输出质量，不能证明具体倍率。

## 1. 116 个错漏的第一出错阶段

完整逐事件表：[uncertain-outside-116.tsv](evidence/R213/diagnostics/stage-provenance/uncertain-outside-116.tsv)；
全部 243 个真值音的六阶段表：[event-stage-matrix.tsv](evidence/R213/diagnostics/stage-provenance/event-stage-matrix.tsv)；
机器汇总：[stage-provenance-summary.json](evidence/R213/diagnostics/stage-provenance/stage-provenance-summary.json)。
重现命令：

```bash
cd /Users/kevin/看谱软件/guitar-score
python3 docs/quality/evidence/R213/diagnostics/stage-provenance/build_stage_provenance.py
```

| 阶段 | 严格正确/243 | 错识 | 漏音 | 备注 |
|---|---:|---:|---:|---|
| initial | **87 (35.80%)** | 132 | 24 | 最终 116 项中 109 项已在此出错 |
| blind（只作 diff，不直接入稿） | 8 (3.29%) | 176 | 59 | 唯一作用是把差异和旧不确定送给校准 |
| calibrated | 80 (32.92%) | 146 | 17 | 10 个原本正确的音被改错，仅 3 个错音被改对 |
| final_audit | 81 (33.33%) | 146 | 16 | 仅净增 1 |
| verify_1 | 87 (35.80%) | 140 | 16 | 新增 8 个正确但也改坏 2 个 |
| verify_2 | 87 (35.80%) | 140 | 16 | 严格数无变化 |

- 116 个都在 `UNCERTAIN` 锚点之外；它们按第一实际出错阶段拆为 **initial 109、calibrated 6、
  verify_1 1**。毛列为 initial 86 错识+23 漏音，7 个初识正确后被改错。
- 分布集中在密集谱面：m24 15、m25 28（合计 43）；m21–23 28；m12–16 30；其余 m3–19 共 15。
- 全页 `initial→final`：正确数 87→87，但集合并非原样；**10 个初识正确的音最终不正确，10 个
  初识错误的音最终修对**。其中 3 个被改坏的在 UNCERTAIN 锚点内、7 个在锚点外；这就是上表
  116 里的 7 个“原本对”。完整 10 项见
  [lost-correct-10.tsv](evidence/R213/diagnostics/stage-provenance/lost-correct-10.tsv)。

## 2. 初识通路：R212 的 97% 是工具分析得来的，R213 产品化删掉了它

这不是拿一张新谱重测，而是把已有 R212/R213 同页、同真值、近同图像的结果并排，再回问旧子代理
当时实际如何看图（回问记录：[r212-agent-recall.md](evidence/R213/diagnostics/stage-provenance/r212-agent-recall.md)）。

| 路径 | m1–5 | m6–11 | m12–16 | m17–20 | m21–23 | m24–25 | 全页 |
|---|---:|---:|---:|---:|---:|---:|---:|
| R212 第 1 轮：带工具的子代理 | 37/37 | 36/36 | 41/42 | 20/20 | 42/48 | 60/60 | **236/243=97.12%** |
| R213 单次 API 初识 | 18/37 | 6/36 | 5/42 | 18/20 | 23/48 | 17/60 | **87/243=35.80%** |
| R213 同图同 prompt 盲读 | 4 | 0 | 2 | 0 | 2 | 0 | **8/243=3.29%** |

- R212 与 R213 的预处理图几乎同尺寸（例如 s6 PNG 4099×740 vs 4100×739），像素内容没有本质差别；
  差的是 **调用形态**。旧 s6 子代理 4 次看图后做了约 60 条 PIL/NumPy 测量：投影找谱线/小节线，
  竖线游程找符干，连通域/符头中心 y，横梁带判 32 分分组，ASCII 区域放大；最后用 Python 验时值。
  旧 s3 子代理额外读了多个小节裁图并回读了 m12 放大图。这些工具步骤让它能稳定读出 m24/25 的
  24 个三十二分、三声部和 m12/13 的和弦。
- R213 `LlmRecognitionEngine` 的初识是 6 次独立 `Messages` 单请求：固定 3 张位图 + 约 2.2k 字
  文本，**没有工具调用、没有测量、没有分小节再看、没有按疑点回读**。后面的裁图只在初识已错、
  盲读又烂的情况下参与“裁决差异”，不是重新读图。这是最直接的程序侧根因。
- 两个单变量探针也没有把 s6 的 17/60 救回来（只是诊断，不计正式成绩；与归档 initial 比）：

| s06 单变量探针 | 改动 | strict | 耗时/输出 |
|---|---|---:|---:|
| 归档 initial call5 | 原样 | 17/60 | — |
| anti-fingering | 只追加“不要用指法/圈号/把位/和弦习惯判音高” | 16/60 | 144.1s / 30,047 tok |
| single-full-image | 只把三图减为一张 full，并同步图片说明 | 12/60 | 130.7s / 28,607 tok |

  结论：**不是多塞左右重复块，也不是只缺一句“别用指法”能解释。** 两个改动都无回补；差别在
  单次 API 视觉推理和 R212 的“看图+数字测量+局部放大”工具过程。探针结果在
  [prompt-probes/summary.json](evidence/R213/diagnostics/stage-provenance/prompt-probes/summary.json)；
  请求/响应（不含凭据）在同目录；打分脚本
  [score_prompt_probes.py](evidence/R213/diagnostics/stage-provenance/score_prompt_probes.py)。

## 3. 图的本地质量与裁块：图本身清楚，程序自造的裁图却常常错/残

图像只读量化（脚本/结果由独立只读审计产出，见 `image_audit.py`、`image_metrics.json`）：

- 每个 system 三图是 full=4100×H、left=0..2378、right=1722..4100，left/right 与 full **同一像素
  比例**，不是更高清；左右重叠 656px=行的 16.0%/块的 27.6%，**独立信息增量为 0**，三图字节约
  2.16× full。文字 prompt 实际没有“高清块”一词，别处数据类注释里有误导性命名。
- 对 PNG 的 JPEG 0.95 编解码：PSNR 52.4–54.6dB、平均误差 0.124–0.187/255、锐度比 1.000–1.002；
  系统 full 四边留白至少 28px，无整行内容被切。18 张都是本地清楚的图；有效线距约 37.8px。
- 但 **bbox 是模型目测、从未被程序按小节线校验，也从不更新**：
  - 25 个 initial bbox 覆盖真实小节宽平均只有 **82.5%**，仅 3/25 完整；
  - 裁图只加 12px，目标墨迹捕获 **13/25 <90%、7/25 <70%、3/25 <60%**；**16/25 混入邻小节**；
  - s01-m1 只框到 44.5% 小节宽，捕获 48.9% 目标墨迹（左侧内容被切掉）；
    s02-m7 只捕获 **32.5%**（丢掉左约40%带宽，左缘直接切 XII 和弦/符干）；
    s03-m16 只给后半，捕获57.4%；s05-m22 捕获62.0%且右边切净梁；
    s03-m15 裁图里 **44.3%** 的非谱线墨迹来自下一小节（s02-m9 40.2%，s02-m10 34.0%）。
  - `sameMusicalContent` 只比 number/events/attributes，不比 bbox 或 start_attributes；25/25 后续
    复核都原样保留 initial bbox，模型即便改 bbox 也会被静默跳过
    （`LlmRecognitionEngine.kt:392,413-414`）。裁图尺寸验证见 `ImagesJvm.kt:87-103`。
- 更糟的是 **calibrate/audit 不声明图片角色**：实际顺序是 full,left,right,各小节crop，只列
  `可用原图：id=…`。call12 thinking 真的把 s6 的 5 张图说成“图1整行前半/图2 m24放大…
  m24是图4、m25图5”，随后就基于这些图改音。它不是“图不够清”，而是交付标签和角色不清。
- 这组缺陷解释不了 109/116 个初识就错的音（当时还没裁图），但它能解释为什么
  **正确的初识也会在后续校准/复核被改错**，是放大器而非第一错根因。

## 4. 流程如何把错改进去、再让错变成“自信稿”

### 4.1 证据门槛只收“形似证据”，拒绝不了一次有说服力的错改

`mergeReviewMeasures` 的硬条件只有：measure/events 变了、有一条同 measure 的非空 `evidence`、
如果写了 `crop_id` 要在本轮图里。它不验证 evidence 是否真对应图、不要求 crop 可见，也没有任何
音高正确性检查。重放全部调用：**62 条 change 记录全是有证据改动，没有 `UNEXPLAINED_CHANGE`/
`REVIEW_OUT_OF_RANGE` 被拒的记录**；同时 62 条 change 只换来 87→87。

- call15 校准 m2：把初识正确的 `D4→G3`、`A3→E3`，理由是“5 in G / 6 in D 的空弦/指法”，
  2 个严格正确音变错（同小节 strict_full 8→5，差额外含分组失配）。两音随后一直是错的。
- call13 校准 m21、m22：各把 `G5→D5`、`B4→G5`、`G5→B4` 三个音轮换，两个小节各 2→0；
  m21/m22 直到最终仍没有一条 uncertainty。call16 m12 `C6→B5`×2，同小节 2→0。
- call28 verify_1 m23：一次接受 10 个音高改动（v1/v2 的 onset 0,1/2,1,3/2,2），含两个正确的
  B4→G4；该小节 19→18，且到 verify2 未完全修回。
- 也不是只收错：call14 m17 `B4→C5` 是正确修（+1），call29 m16 和弦改对（+3）也是真的。
  **同一“有依据”门槛对称地接收对和错**，所以它不是质量门，不能阻止 35.8% 的稿进入下一轮。
- 属性类还有隐蔽账：复核阶段 9 次已解析的正确 `start_attributes`（3/4、6/8；另有解析失败的
  call18 也写了3/4）全部没进 state；
  final-draft 的 change 记录却有 3 条写成“改了 start_attributes”，形成“账上改了、实际没改”。
  错误 2/2 随后被 `startAttributesBySystem()` 反填回每次 audit/verify 的候选，模型多次在
  thinking 中明确指出“候选 2/2 错，图上是3/4/6/8”，却只能改一个会被丢弃的顶层字段。

### 4.2 不见得改对，但会越审越“自信”

- prompt 每轮把当前候选全文与旧 `uncertainty` 原文带给模型；每轮对处理过的旧条目先全删，再把
  本轮模型重新列出的加回。**模型没再列 = 程序当作已由证据解决**（源码注释），没有独立要求
  “撤回须给证据”。最终 uncertainty 53→111(合盲读)→68→52→40→32。
- 关键例子：call14（校准 sys4）把旧 17 条 uncertainties 一次返回 0，m17–20 从此一条不确定都没有；
  call12（sys6）11→0，随后 verify1 1→verify2 0。最终 **m12、m13、m21、m22 strict_full 全为 0，
  却一条 uncertainty 都没有；m25 仅 2/25，也无 uncertainty**。
- 复核 thinking 有直接“保留候选”的自述：call26“候选的 m8 可能确实不对，但无法确认，列入
  uncertainty 而不是改”；call27“我们应尽量按候选，若有疑问列 uncertainties”；call32
  “measures每个number bbox events 照候选（确信）……只修改 changes at least time”，并把前轮
  唯一 uncertainty 删掉。它们不是铁证说“看了错候选就必顺从”，但在低分小节里确实选择不改、
  然后程序又把“未再列”当解决，形成“错→自信”的闭环。
- 盲读 8/243 还被当成对称第二意见。329 条事件级 diff 进入校准；s6 仅 2 小节 50 个事件却塞
  98 条对称差异，diff 段占 call12 prompt 的 **56.4%**。校准的 10 个“正确→错误”中，至少 3 个
  改动后的签名与盲读完全一致；盲读整体是 176 错/59 漏，不能当可靠裁判。盲读没有直接入稿的
  机会，甚至它读对的地方（6 个音最终由错到对）也需校准重新写。

## 5. 同一请求的随机性：`temperature=0` 实际没发出去

`JvmModel.kt:92` 是 `if (request.temperature > 0.0) bodyMap["temperature"]=…`；示例配置
`temperature: 0.0`，所以请求根本没带 temperature。对照：

- 每个 system 的 initial 与 blind 的 `request_system`、`request_user`、`image_ids`、
  `reasoning_effort=high` **逐项完全相等**（`stage-provenance-summary.json` 中
  `request_identity_initial_vs_blind=true`）。
- 同样请求却从 87 变 8（全页）；按系统 initial/blind = 18/4、6/0、5/2、18/0、23/2、17/0。
- 因此“同一模型同图一次不稳定”是实际存在的程序问题。它使单次初识和单次复核不可复现，也让
  “多轮审校”变成抽签；不能靠把 maxRepairRounds 调大来补。

## 6. 什么不是主因 / 仍未证实

- **不是本地图像糊或漏图**：18 张图与 PNG 对照、留白、线距、JPEG 保真都正常；full 没有裁线。
- **不是真值**：未改真值；116 项与 41 项沿用已仲裁印刷字面口径，32 个 UNCERTAIN 的 3 条
  “候选本已对”也不在116里。没有新的真值争议。
- **不是单独“模型不会读谱”**：同图、同模型、同页，R212 工具路径 236/243；R213 直调 87/243。
  这是可归属到程序调用方式的差距。至于服务端视觉编码器到底把 4100px 行图缩到多少、
  output token 分配多少，归档没有这些元数据，不能编出倍率；模型 thinking 有“缩略/压缩/
  分辨率低/看不清”等自述，但那个只是自述，不能当服务端缩放证据。
- **不是“三张图重复”单独造成**：探针 single-full 反而更低（12/60）；三图冗余是多花 token 的
  设计问题，不能解释 109 个初识错。
- **不是“少一句别用指法”**：追加这句后 16/60，没改善；提示确实没有 R212 的隔离条款，但
  单加一句不足以修通路。

## 7. 下一步建议（本轮不实施）

**2026-12-21 用户转交新样机并核查 DSH 会话后已定方向**：不是恢复单次整行高推理或让模型猜 bbox，
而是复刻 DSH 已实测有效的**多轮工具化看图**（`read_image` + 程序裁图/测量，再按固定读序逐音登记）。
完整边界见
[R213 归因纠正与识谱新路线](R213-observation-first-plan.md)。

1. 程序先根据原图定位谱线、小节、读序和全部实心/空心符头候选；裁图必须由已校验的几何生成，
   不再接受模型自报 bbox。
2. 模型在工具循环中多次读取经验证的局部高清图并可请求放大/测量，逐音只登记可见事实，
   字段小而可回指；音高、变音作用域、时值等由确定规则换算，不用模型整行心算或音乐先验补全。
3. 独立验收器先用独立检测/回投查覆盖，再做规则校核；矛盾与不确定项逐条保留，
   只能在具体证据下逐项关闭，任何改动写审计账。
4. 先在同一张 R213 p01 关闭“印刷有音高符头的覆盖与音高”闭环，再加时值、休止、声部等，
   最后才做高/关推理的准确率与耗时 A/B。BWV 1006a 整页 299/299 是可行性样机，
   **不计作 R213 正式 >90 通过，也不证明关闭推理已验收**。
5. D-028–D-034 的程序问题仍是已登记缺陷，但在新路线闭环前不作为继续堆高推理轮数的理由。

## 8. 本轮交付/状态

- 计划出处：用户 2026-12-21「继续查程序为什么让模型读错，暂不动手册」的追查指令；不是
  《开发手册》《实施计划》中的阶段项。
- 完成项：243 个真值发声音符六阶段逐事件轨迹；116 个漏错的第一错阶段/小节分布；R212 工具
  路径 vs R213 直调对照；18 张图/25 小节的图像与裁块量化；62 条改动/3 条虚假 start_attributes
  改动账；两个 s06 单变量探针。
- 新发现：D-031（工具读图路径被产品化删除/单次 API 为瓶颈）、D-032（0 温度未发送，同请求
  87↔8）、D-033（bbox 无校验/永不更新，crop 错切串节且图片角色未声明）、D-034（旧不确定
  “未重列即视为解决”的自动清账）。**均只登记，不修。**
- 未做：未改生产代码/校验器/门槛/真值；未修阻塞项；未启动改版/手册/计划。
- 下一步：用户已明确走“候选定位器 + 忠实登记器 + 独立验收器”路线；
  先在同一张 p01 做覆盖/音高闭环，不把外部样机成绩写成 R213 正式通过。

数据文件：
[事件阶段矩阵](evidence/R213/diagnostics/stage-provenance/event-stage-matrix.tsv) ·
[116 项明细](evidence/R213/diagnostics/stage-provenance/uncertain-outside-116.tsv) ·
[丢失正确 10 项](evidence/R213/diagnostics/stage-provenance/lost-correct-10.tsv) ·
[汇总 JSON](evidence/R213/diagnostics/stage-provenance/stage-provenance-summary.json) ·
[R212 旧路径自查](evidence/R213/diagnostics/stage-provenance/r212-agent-recall.md) ·
[探针摘要](evidence/R213/diagnostics/stage-provenance/prompt-probes/summary.json) ·
[图像/裁块审计结果](evidence/R213/diagnostics/stage-provenance/image_metrics.json) ·
[调用/合并重放](evidence/R213/diagnostics/stage-provenance/merge_replay.json) ·
[校准 diff 统计](evidence/R213/diagnostics/stage-provenance/prompt_diff_stats.json)
