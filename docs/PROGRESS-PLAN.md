# 看谱软件 · 识别替代闭环计划（2026-12-22 用户定稿）

> **本页从 2026-12-22 起是新计划的进度总览。**权威执行文件是 [识别替代 · 产品闭环计划](recognition-v2.1/REPLACEMENT-CLOSURE-PLAN.md)。
>
> 用户已定：先把已验证的新识别替换进软件现有识别入口并做成端到端可用闭环（M1–M5，已完成封存）。随后完成第一次统一审计并登记造册；审计已结束，[精修登记册与公开队列](recognition-v2.1/REFINEMENT-REGISTRY.md)初始为 D-001–D-106 共106条（关闭19/公开队列54/归档33）。现在按 [识别精修计划](recognition-v2.1/REFINEMENT-PLAN.md) 严格一次只修一条、验收通过才下一条；**截至精修5第三十二段：D-098、D-100、D-047、D-050 已验收关闭，关闭23/剩余公开队列50（归档33）；当前 #05 D-053 唯一进行中，首段至第三十二段已推进，尚未验收**。精修硬指标：**识别准确率严格 >99%、单页识别耗时 ≤10.0 秒**；全部达标后先上 iPad 实测，再做功能审计与完善。旧 v2.1 阶段任务卡、v81–v90 校核/契约/证据支线和旧研究路线不自动执行；“不重做准确率验证”仅限 M1–M5 替代期，不适用于审计后的精修。

## 1. 一句话现状

产品识别运行时已经切到新识别（本机检测器 `copisteria/copista-28m+v12-geometry`，经本机宿主承载），旧识别入口/配置已删；M1–M5 已封存，第一次统一审计的20条主路径与6项入口专项已全部走完（通过/部分通过如实记录，不等于可交付）。精修 #01 D-098、#02 D-100 已在模拟器真实入口验收通过，#03 D-047、#04 D-050 已按真实样本本机宿主/CLI阶段验收；当前已关闭 **23**、剩余公开队列 **50**、归档33；**#05 D-053 唯一进行中，首段至第三十二段已推进但未验收**。历史第二十九段：真实 p005 三份 raw 中四条跨小节同一写谱音高、同voice、half持续音两端（s02 m2→3 A3 n009→n015、m4→5 A3 n022→n028；s03 m3→4 A3 n017→n023；s04 m2→3 E3 n008→n016），旧纵向带恰中两端但一律因跨小节不猜。新增窄门仅当纵向命中恰2且小节相邻、两端普通非装饰有谱音高/同具体声部/同写谱音高/同声部时值类型无既有 tie/slur、前音 `onset+duration` 恰等于完整小节时钟末端、后音 `onset=0` 才投影 tie；其余跨小节保持旧未决。新身份 `64bea6e1…b09a` 的7次真实local-detect共25/25系统exit0/stderr空/身份绑定，严格schema25/25；25份旧输出22份逐字节同，仅 p005-s02/s03/s04 变（新增四对互补tie、8端点），事件计数32/35/29与小节5/5/4不变，warning两小节，uncertainties 5→3/5→4/6→5只移除跨度原因；新增App JVM真实回归（p005-s02两对A3 tie、无TIE错误）；Python76/76、AppJVM895/895、CLI29/29、iOS模拟器目标编译通过；独立审计15/15、acceptance_claimed=false。权重/params未变。D-053未验收，G-A/G-B未达标。完整状态见 [登记册](recognition-v2.1/REFINEMENT-REGISTRY.md)、[精修5证据](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md) §34。

## 2. 新计划：五步，只按顺序做当前一步

| 步骤 | 任务 | 交付物 | 本步出口 | 状态 |
|---|---|---|---|---|
| M1 | 新识别输出对接 | 新识别结果到现有乐谱/校对页数据结构的适配层；识别入口改为调用新识别 | 固定输入经新适配层得到非空、结构合法的校对页数据；确认走新识别而非旧识别 | 已完成（2026-12-22 返工：本地检测器） |
| M2 | 单页闭环 | 文件/相册单张图片从导入、新识别、校对页、保存到重开看谱和指法的完整链路 | 在软件真实入口走通一页：能看到识别结果、能保存、重开后仍在、能进看谱和指法 | 已完成（2026-12-22 构建 App 实跑） |
| M3 | 整本闭环 | PDF/多图逐页新识别接上队列、进度、续跑、重试、取消、整本合并、打开和再校对保存 | 三页以上样本逐页完成并合成整本，可打开、校对、保存、重开 | 已完成（2026-12-22 构建 App 用 3 页 PDF 样本走通，整本 114 小节/450 音） |
| M4 | 全部入口替换干净 | 文件、相册、相机、原谱查看器、识别队列、重试等全部入口；旧识别停用且不兜底；错误/取消/无结果提示接通 | 生产路径不存在旧识别调用；所有识别入口只走新链路；构建成功 | 已完成（2026-12-22 清扫 + 守卫测试 + 三端编译 + 模拟器 App 构建） |
| M5 | 整体验收并封存 | 真实谱页在构建好的 app 上走单页和整本，留输入、界面状态和产物证据 | 单页、整本端到端有实证；替代闭环完成并冻结，随后才进入统一审计 | **已完成并封存（2026-12-22）**：最终包可执行文件 SHA-256 `789b37bb…40668f`；单页和 3 页整本真实跑通、重开读谱/校对、指法编辑；见 [M5 验收](recognition-v2.1/evidence/replacement-m5-2026-12-22-final-acceptance/README.md) 与 `SEAL.json` |

## 3. 现在 / 下一步

- **现在**：M1–M5 已封存；第一次统一审计 A-P01–A-P20 + E-01–E-06 全部走完；精修0登记造册完成；**#01 D-098、#02 D-100、#03 D-047、#04 D-050 已验收关闭，#05 D-053 首段至第三十二段已推进但尚未验收**；当前关闭23、公开修复队列剩余50、归档33。
- **最新（第三十二段）**：精修 #05 D-053 进行中（2026-12-23，第三十二段：真实 `p005-s01→s02`、`p005-s03→s04` 同页相邻系统低音 A3 延音线成对；已实施，未验收）。`p005-s01` m4 raw `.98 [2010.1,228.7,2362.7,245.2]` 与 `p005-s03` m5 raw `.974 [1977.6,205.3,2359.6,226.8]` 均为最后小节框下方的长弧；旧纵向带分别只有 1/0 个命中，弧起点在 `n042`/`n031` 检测框右缘后 0.2/12.4px，二者均为 `voice2` A3 half、onset 0、duration 2，恰收满完整小节时钟 2 且无既有 tie/slur。新增 Python `_below_staff_outgoing_single_note_candidate` 只在 0/1 纵向命中且最后小节下方、右缘≤4px、最后小节纵向恰一个满足身份/节奏/位置的音符时命名右开口 hint，不写 tie。App 新增 `SystemBoundaryCurveHint` 与 `OmrCrossPageTieResolver.resolveWithinPage`，仅同页相邻系统恰一对 outgoing/incoming、同书写音高/MIDI、同 voice、左端满小节且右端 onset 0、两端无既有关系时写互补 tie `xsys-tie-1-2`/`xsys-tie-3-4`；中间系统 hint 不泄漏给跨页 resolver。真实入左对端为 `p005-s02/n002`、`p005-s04/n002`（A3 half/voice2/onset0），两份输出未改。新身份 `e7c9eb60…59da` 重跑 7 次真实 local-detect 共 25/25 系统 exit0/stderr 空/身份与 stdout 哈希绑定，严格 schema25/25；25 份旧真实输出 23 份逐字节同，仅 `p005-s01`、`p005-s03` 变：仍 46/35 事件、4/5 小节，事件/小节数组逐项不变，仅 `sem-curve-unresolved-001` 由 `event_id=null` 及 0/1 命中泛因改为命名 `n042`/`n031` 的右开口未决，uncertainties 3→3/4→4，非曲线未决全保留，未写 Python tie/slur；`p005-s04` 高位末弧仍未决。新增 Python 单测 1 条（2 正例/5 反例）、App common 单测 1 条、真实四系统 JVM 回归 1 条：142 音/18 小节，共 6 个 tie_start/6 个 tie_stop（4 旧+2 新：m4→m5、m14→m15）、4 条 LEGATO slur 不变、无 TIE 错误，页边界 hints=0；Python79/79、App JVM899/899、CLI29/29、iOS 模拟器目标编译通过；独立审计40/40、acceptance_claimed=false。锁/App 同值，权重/params 未变。D-053 仍未关闭：只覆盖同页相邻系统低音的这两条 A3 tie；其它高位开口、多音/和弦、其余低/长/跨系统/跨页弧与 tie/slur/tuplet、固定独立真值逐字段评分、最终模拟器/iPad 整本入口未完成；累计关闭23、公开队列50，D-053 仍唯一 running，G-A 严格>99% 与 G-B 单页≤10.0秒未同包达标。
- **历史（第二十九段）**：**真实 `p005-s02/s03/s04` 相邻小节同音高持续音跨小节 tie 窄门**。三份真实 raw 共四条跨小节 curve 的纵向带恰中两个同音高 half 端点（s02 m2→m3 A3 `n009→n015`、m4→m5 A3 `n022→n028`；s03 m3→m4 A3 `n017→n023`；s04 m2→m3 E3 `n008→n016`），旧逻辑因跨小节一律留 `spans more than one measure`。新增 `_adjacent_measure_tie_pair_is_complete` 仅在恰两纵向端点、小节索引相邻、普通非装饰有谱音高且同具体声部/写谱音高/无既有tie-slur、具体onset/duration/type且为正有理数、前音 `onset+duration` 恰等于完整小节时钟末端2、后音 `onset=0` 时，才投影同音高 tie；其余跨小节/不同音高/非相邻等保持旧未决，warning同时落在起止两小节。同一新身份 `64bea6e1…b09a` 重跑7次真实local-detect共25/25系统exit0/stderr空/身份绑定，严格schema25/25；25份旧输出22份逐字节同，仅 p005-s02/s03/s04 变（事件仍32/35/29、小节5/5/4，新增四对互补tie、8端点；uncertainties 5→3/5→4/6→5只移除四条跨度原因）。新增 App JVM 真实回归 `realCrossBarlineTiesEnterProofreadingScoreAsAdjacentMeasurePairs`（32音/5小节/两对A3 tie，measure_index1→2与3→4、同组一致、无TIE错误）；Python76/76、App JVM895/895、CLI29/29、iOS模拟器目标编译通过；独立审计15/15、acceptance_claimed=false。源码身份`1ba37ded…7388e7`→`64bea6e1…b09a`，锁/App同值，权重/params未变。
- **下一步（唯一进行中）**：继续 **#05 D-053（P0）**：先核对 `p005-s04` 高位 A5 右开口弧与真实下一篇 `p006` 的入左证据，以及 `p002-s04` 的 4 个纵向命中/缺 onset 真曲线；仅对可独立原图/像素复核且能保持 fail-closed 的一类补窄门；继续其余 tie/slur/tuplet、同音高 tie 独立真值与最终整本入口；不开始 #06 D-026。详见 [精修5记录 §37](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)。

## 4. 已停止的旧计划

- `docs/recognition-v2.1/IMPLEMENTATION-PLAN.md` 中 v81–v90 及更早的校核原则、协议、证据口径、K1–K6 研究阶段，全部停止；文件只留历史，不再作为执行依据。其开头已写明被新计划覆盖。
- `docs/recognition-v2.1/ROUTE-v2.3-SYMBOL-DETECTOR.md` 与各 v 号研究资产停止继续推进、调参或补证；已验证成果作为替代来源保留。
- DSH 任务看板：M1–M5 与审计卡保持 done；精修0与建立队列卡已 done；**54 张精修具体卡**中 #01 D-098、#02 D-100、#03 D-047、#04 D-050 done，**仅 #05 D-053 running**，其他49张 todo（另有硬指标A/B与最终收口三张总闸门卡 todo）。D-098、D-100、D-047、D-050 外部验收记录已写入各自任务卡执行历史。原泛化“逐条执行”占位已归档，避免与具体队列双轨。
- 每小时 QQ 进展汇报是用户明确要求的强制汇报，不属于旧开发任务，继续保留。
- 更早的产品巡检、功能表等只作导航与历史记录，不自动执行。 [功能闭环总表](feature-closure.md) 同步注明：F-08/F-09 的“已接”仅指上一代识别链接通。

## 5. 记录与追溯

- 每轮收尾必写：计划出处 / 完成项 / 新登记的问题 / 下一轮计划项。
- 完成状态只按新计划 M1–M5 的出口判定，并用本轮代码、测试、构建或实跑证据支持。旧文档、旧组件测试、旧研究成绩不再作为新步骤完成的依据。
- 右侧栏“任务看板”读 [sidebar-progress.json](sidebar-progress.json)：M1–M5/审计保持 done，精修0 done，#01 D-098、#02 D-100、#03 D-047、#04 D-050 done；**唯一 doing 是 FIX-D-053**，其他49条修复队列 todo；硬指标A/B与最终收口仍 todo。部分通过/未修事实不被用 done 冒充产品通过。

## 6. 精修阶段（审计结束后，用户 2026-12-22 晚定）

- 权威执行文件：[识别精修计划](recognition-v2.1/REFINEMENT-PLAN.md)。
- 顺序：审计收口 → 缺陷登记造册 → 公开修复队列（DSH 任务看板每条一卡）→ 一次只修一条、修一验一，新问题也登记处理 → 全量复查 → 上 iPad 实测 → 功能审计审核与完善。
- 两大硬指标：**识别准确率严格 >99%**（固定独立真值逐音，错/漏/多都计入，不用音高子集冒充整谱）、**单页识别耗时 ≤10.0 秒**（真实入口到校对可用，最终 iPad 真机复测，逐页最慢也须达标）。
- 时间目标：今晚先收口审计，随后连夜按台账逐条推进；**2026-12-23 07:00 前汇报可核查的实质结果**（已验收条数、当前条、实测指标、剩余条数），未完成不宣称达标。

## 7. 精修 0 实测结果（2026-12-23）

- 原始台账共106行：D-001–D-106 每号恰好一次；D-094在被 66b5d669 覆盖遗失后，按 375d6256 原行原样恢复；该文档事故登记为 D-106（已在精修0恢复，不是产品代码修复）。
- 公开登记册：[REFINEMENT-REGISTRY.md](recognition-v2.1/REFINEMENT-REGISTRY.md)，机器副本：[refinement-registry.json](recognition-v2.1/refinement-registry.json)，证据：[精修0](recognition-v2.1/evidence/refinement-0-2026-12-23/README.md)。
- 三分类互斥覆盖106：已关闭 **19**；公开修复队列 **54**（P0 5 / P1 39 / P2 7 / P3 3）；归档不排修 **33**（旧 homr/旧 LLM/旧研究证据/工程历史事故，保留不冒充修好）。
- 精修0结束时唯一进行中曾是 **#01 D-098**；随后见 §8。
- 硬指标没有通过：G-A >99% 与 G-B 单页最慢 ≤10.0 秒未在同一最终包实测；M5 本地适配器只产音高+变音观测，D-053 明确列为 P0，不能把音高子集或合成占位冒充整谱。
- 精修0只改文档/记录/追踪；封存包与产品源码未动，修复当时未开始。

## 8. 精修 1 实测结果（D-098，2026-12-23）

- **完成项**：D-098 原失败根因是 v13 适配器只认整裁图 >95% 全宽暗行，而真实 PDF 按 2380px 栅格后的 S1 裁图有页左缩进/页边，谱线整行覆盖只有约 94.36–95.33%；旧规则只命中中间带 `129.5`。只改 `find_five_staff_lines` 的严格优先 + 相对最强近邻带兜底，保留原线距/拟合守卫；同步合法的检测器源身份；模型、权重、后处理阈值、真值/期望/样本和真实入口均未动（详见 [精修1记录](recognition-v2.1/evidence/refinement-1-d098-2026-12-23/README.md)）。
- **真实验收**：同一 `r160-lagrima.pdf` 两页从原谱查看器「识别」，两页各 4/4 系统、出现新检测器进度、到可操作「校对乐谱」（0 待确认）。第2页先「保存到乐谱」→「本页已保存」；第1页随后保存并「打开曲谱」；合并本真实阅读器第 **1/2** 页并翻到第 **2/2** 页，终止重开后仍可读，随后从原谱查看器两页分别「识别」都直接读回已保存校对稿。落盘每页 18/19 小节（72/75 音，另第2页1休止），合并 37 小节 147 有音高音+1休止。
- **回归**：Python 18/18（含新增5条）；旧 98 个真实 S1 裁图坐标 98 个完全不变；App JVM 882/882；CLI 28/28；XCUITest 1/1，207.701 秒、0 失败。新构建可执行文件 SHA-256 `b1af3b0d…9b3201a`，安装后哈希同值。
- **精修1结束时进度（历史）**：当时关闭 **20**、剩余公开队列 **53**、归档33；任务卡 D-098 done、#02 D-100 随后接续。G-A/G-B 仍无同一最终包实测，不宣称达标；真机还没做。最新进度见 §11，已关闭23、剩余队列50、当前 #05 D-053。

## 9. 精修 2 实测结果（D-100，2026-12-23）

- **完成项**：D-100 在 D-098 修复后精确复现仍卡 `p000-s03`：真实补页保存后的 A4 PDF 重渲染把最上谱线抗锯齿到灰度160..180，`gray<160` 只见四条线；只改 `find_five_staff_lines`，在原两轮均失败后用一次 `<180` 抗锯齿墨迹带重跑原覆盖率/线距/拟合/评分守卫，并同步源码身份锁。未改原图/PDF/重渲染、模型权重、后处理或真值；D-050 扫描裁图仍拒绝（详见 [精修2记录](recognition-v2.1/evidence/refinement-2-d100-2026-12-23/README.md)）。
- **真实验收**：沿用 AP06 真实补页后状态；先经 UI 在旧整本第2/2页加书签并重开确认；真实补页第1页点识别，6/6系统读完到可操作校对（0待确认，既有D-096提示2个音无指法），保存成功。旧`rqp-…-1`逐字节不变，新`rqp-…-0`落盘，两页链接同一旧整本id；整本38→76小节、152→304 note节点（含4休止）；旧书签/续读索引1→3，保存后阅读器第4/4页；杀进程重开仍第4/4页且「取消本页书签」；Pending文件1→0。截图12张，状态审计见[state-audit.json](recognition-v2.1/evidence/refinement-2-d100-2026-12-23/artifacts/state-audit.json)。
- **回归**：Python20/20；旧98真实裁图网格0变化，D-098 8裁图不变，D-050仍拒绝；App JVM882/882；CLI28/28；XCUITest3/3通过（70.431+47.341+32.919=150.691秒、0失败）。新构建可执行文件SHA-256 `fb233789…76288ec5`。
- **精修2结束时进度（历史）**：当时关闭 **21**、剩余公开队列 **52**、归档33；任务卡 D-100 done、#03 D-047 随后接续。G-A>99%与G-B最慢≤10.0秒仍无同一最终包实测，不宣称达标；真机未做。最新进度见 §11，已关闭23、剩余队列50、当前 #05 D-053。

## 10. 精修 3 实测结果（D-047，2026-12-23）

- **完成项**：同一 Leyenda p1 600dpi 宿主路径退出 0，**5/5 系统 180 事件 / 9 uncertainties / 8 observations**；s01 36 事件且 5/5 严格 LineResult 1.1 schema 0 错、manifest 裁图/模型/源码锁/结果哈希绑定全通过。根因是同一 s01 边界链 3 处：v12 `refined_cy` 包含行循环访问 `im[h]`；v3 `profile_features` 未裁剪同样越界；适配器 `normalized_bbox` 对 3 个真实下沿越界音符框拒绝（h=136，y1 到 139.4）。只改边界：行钳到 h-1、宽度扫描跳过界外行、bbox 与可见裁图取交集（完全在外仍拒绝）；未改模型权重/阈值/音高/置信度/真值，身份 `3ea42f08…749481118`→`1154d341…9a05e99207`（详见 [精修3记录](recognition-v2.1/evidence/refinement-3-d047-2026-12-23/README.md)）。
- **回归**：修复前同一整页退出2；修复后重建 CLI 再次整页 5/5 同哈希；s02–s05 与修复前 HEAD 宿主结果 **4/4 逐字节相同**，与 v15 原 1.0 结果也 **4/4 逐字节相同**；Python **26/26**（新增 6 条边界用例）、App JVM **882/882**、CLI **28/28**，0失败；身份锁相等。独立审计 15 项全 true。
- **精修3结束时进度（历史）**：当时关闭 **22**、剩余公开队列 **51**、归档33；任务卡 D-047 done、#04 D-050 随后接续。**仅本机研究宿主/CLI阶段，不代表 G-A 严格>99%、G-B 单页≤10.0秒或 iPad 真机通过**，真机未做。最新进度见 §11。

## 11. 精修 4 实测结果（D-050，2026-12-23）

- **完成项**：同一 scan72 p3 `p002-s01` 真实扫描裁图（4311×625、hint 38.372625）修复前 `local-detect` 退出 2、无结果；修复后退出 0，**1/1 系统 42 事件 / 1 小节 / 0 uncertainties / 0 observations**，严格 LineResult 1.1 schema 0 错、manifest 裁图/模型/源码锁/结果哈希绑定通过。根因是 `<180` 墨迹带下最上谱线行覆盖峰值 90.7%、最强线 94.2%，旧相对最强 96.5% 阈值 90.9% 仅差 0.2 个百分点排除了真实最外线；函数原有绝对 90% 覆盖率下限可容纳它。只在该相对轮失败后用既有 90% 下限在同一墨迹带重跑原 `best_grid`，线距±2.5、逐间隙≤7、score≤24 全部不变，低于90%的行仍不晋升；未改模型权重/后处理阈值/音高/置信度/真值，身份 `1154d341…9a05e99207`→`271a3bd0…f46c24f8`（详见 [精修4记录](recognition-v2.1/evidence/refinement-4-d050-2026-12-23/README.md)）。
- **回归**：旧 98 真实裁图网格 98/98 不变，D-098 8/8 不变，D-100 6/6 不变；`r160-lagrima` 两页同根复跑 2/2 页 8/8 系统 147 事件，8/8 结果 SHA-256 与 D-098 旧宿主结果逐个相同。Python **27/27**（新增1条真实D-050回归）、App JVM **882/882**、CLI **28/28**，0失败/错误/跳过；重建 CLI 后 D-050 与 D-098 两页共 9 个结果文件与重建前逐字节相同。独立审计 20 项全 true，网格审计 10 项全 true。
- **当前进度（历史，精修4收尾）**：已关闭 **23**、剩余公开队列 **50**、归档33；任务卡 D-050 done、#05 D-053 running（尚未改码）；看板/侧栏同步。**仅本机研究宿主/CLI阶段，不代表 G-A 严格>99%、G-B 单页≤10.0秒或 iPad 真机通过**，真机未做。

## 12. 精修 5 首段实施记录（D-053，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；队列第 5 条 D-053。
- **本轮完成的首段**：新增 `semantic_producer.py` 把 v12 raw note 行/measure 框/候选 group 投影为 LineResult 的时值、类型、附点、声部、onset 和小节；`worker.py` 接入并把源身份锁同步为 `fe6b406f…d470897b`。`NewRecognitionAdapter.kt` 不再按 4 音切小节/全四分/补休止，按真实字段生成 MusicXML/Score；关键字段缺失时 fail-closed，属性 fallback 写成 warning/uncertainty。
- **实测**：D-050 真实裁图 before 1 个合成小节 / 42 事件 duration/type/onset 全 null / voice unspecified → after 6 小节 / 42 事件全部 `1/2`+`eighth`+有 onset / voice=1；音高 ID/bbox 不变。r160 两页 8 系统 after 32 小节 / 147 事件全部有 rhythm，pitch 身份 8/8 与旧结果不变。严格 LineResult 1.1 schema 10/10 通过。Python 33/33、App JVM 883/883、CLI 28/28。
- **未验收（首段结束时；休止部分已由 §13 第二段补充）**：r160 key 8/8 fallback、time 7/8 fallback + 1/8 由时值合计派生；首段时休止、tie/slur/tuplet producer 未完成；没有固定独立真值逐字段评分；未走最终模拟器/iPad 入口。D-053 仍 running，G-A/G-B 仍未同一最终包达标。证据：[精修5记录](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)。

## 13. 精修 5 第二段实施记录（D-053 休止符，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053。
- **本轮完成（仍只一条）**：`semantic_producer.py` 按 v12 既有 `conf >= 0.50` 门槛，把明确 raw `rest_*` 行投影为 `kind=rest` 事件（真实类型/时值/声部/onset/bbox/置信度），低置信与不支持 `mRest_measure` 等只留 uncertainty、已重分类成音符的 raw rest 不重复报告；同列异声部休止不重复推进时钟。源码身份同步为 `85eeb3b6…f971607a`（App 同值；模型/权重/参数哈希不变）。
- **实测**：D-050 真实扫描裁图的低置信 rest (conf=.138) 不被投影，输出仍 42 音符/6 小节，音高按 ID 与原基线不变，新增一条 `sem-rest-low-confidence-001`；r160 两页 8/8 系统 147 音符/32 小节与首段逐字节相等。`r5-s1-all` 彝族舞曲真实 `p004-s01` 得 53 音符 + 1 个四分之一休止（`id=r001`、voice=2、onset=5/4、conf=.999），54/54 有 duration/type/onset；App JVM 真实输入测试装配后休止 `onset_tick=600`、`duration_tick=480`、音高为 null，同时仍如实报第2小节 `MEASURE_DURATION_MISMATCH`（4/4 fallback 未验收）。同组件 `p001-s01` 投影到 2 个休止，但仍有 1 条缺时值+45 条 onset=null，不冒充通过。（此前“Sor”字样为记录样本归属笔误，PDF SHA-256 `36f29a89…` 属彝族舞曲 15 页。）
- **验证**：Python **38/38**、App JVM **884/884**、CLI **28/28**、iOS 模拟器目标编译通过；严格 LineResult 1.1 schema **14/14**；独立审计 `acceptance_claimed=false`。详见 [精修5记录 §7](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md) 与 [审计 JSON](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/audit-rest-slice.json)。
- **仍不能关闭**：key/time 仍 fallback/派生；tie/slur/tuplet 与块状/整小节休止未完成；真实样本仍缺时值/onset；固定独立真值逐字段评分与最终模拟器/iPad 未做。累计关闭仍 23、剩余公开队列 50，G-A/G-B 未达标。

## 14. 精修 5 第三段实施记录（D-053 跨系统属性继承，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053。
- **本轮完成（仍只一条）**：`semantic_producer.py` 允许当前系统在没观察到新属性时，继承**同一页紧邻前一个物理系统**已解析的谱号/调号/拍号；本系统印刷证据优先，首系统无前序可继承时仍保留原 fallback/派生行为，fallback/由统一时值派生的拍号不向后复制。应用继承时移除对应 fallback warning，改加显式 `*_inherited_from_previous_detected_system` warning 与 `sem-*-inherited-001` uncertainty。`worker.py` 按 `(page_id, order)` 只在真实 raw 文件存在时维护顺序 carry，重跑会清除该页后续旧态。记录样本归属笔误：该组真实输入是 `r5-s1-all` 彝族舞曲 15 页。检测器源码身份同步为 **`3070037481a4b8de6a6473882e847b13de308a6fbcdc9583c09b4c9cf9f0c796`**（App 锁同值）。
- **实测**：彝族舞曲第一页四系统真实 `local-detect` 退出 0：`p000-s01` time=2/4 本系统观察；`p000-s02` 修复前 raw 无拍号 fallback 4/4，修复后继承 **2/4**（新增 `sem-time-inherited-001`，无 `sem-time-fallback-001`），34 音符/3 小节与音高 ID/bbox/confidence 逐项不变；`p000-s03` 本系统观察 **3/4**；`p000-s04` 继承 **3/4**。D-050 单系统结果与第二段 JSON 逐项相同；r160 两页 8/8 系统结果与第二段 8/8 JSON 完全相同（147 事件/32 小节）。
- **验证**：Python **42/42**（新增4条继承/印刷优先/派生不抢先/不复制 fallback）；App JVM **884/884**、CLI **28/28**、iOS 模拟器目标编译通过；严格 LineResult 1.1 schema **13/13**；[独立审计](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice3/audit-attribute-slice.json) `acceptance_claimed=false`。详见 [精修5记录 §8](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)。
- **仍不能关闭**：p000 四系统调号全部无印刷证据/fallback；p000-s02 第3小节检测时值合计仍 7/4，s03 有 8 条缺时值/29 条 onset=null，s04 小节时值合计 29/8、19/4、31/8 仍不符；跨页上下文、tie/slur/tuplet、固定独立真值逐字段评分、最终模拟器/iPad 未做；累计关闭仍 23、剩余公开队列 50，G-A/G-B 未达标。

## 15. 精修 5 第六段实施记录（D-053 继承拍号时值冲突留证，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053。
- **本轮完成（仍只一条）**：高分原裁图确认彝族舞曲 `p000-s02` m3 可视内容为 `12×32nd+2×eighth=5/2` 个四分音符（等长5/8），不是漏音；同系统 m1/m2 各2，raw 无 meter 行，所以 m3 只能继承2/4。raw m3 measure frame 仅 `.196 [1429.1,98.1,2453.8,161.0]`，与m2重叠且超2380画宽，不能据它反推5/8。`semantic_producer.py` 新增 `_inherited_meter_conflict`，只在继承拍号且完整同声部、字段齐全、无grace/tie/slur/tuplet时比较小节总时值与拍号；不等则添加 `inherited_meter_conflicts_with_complete_detected_measure_duration` 和 `sem-measure-duration-conflict-003`（measure3、ambiguous），**不改音/时值/onset/拍号**。源码身份同步为 `37310381…86aa7d`，App锁同值；权重/params不变。
- **实测与验证**：真实 p000-s02 的34事件逐字段不变、三小节合计仍 `[2,2,5/2]`、time仍2/4，仅m3新增 warning/uncertainty（该系统uncertainties 2→3）；p000-s01/s03/s04、D-050、r160两页8/8与第五段JSON/字节完全相同；严格schema 13/13。Python **51/51**（新增3条）、App JVM **884/884**、CLI **28/28**、iOS模拟器目标编译通过；独立审计17/17 expectations true、`acceptance_claimed=false`。
- **仍不能关闭**：m3 5/2对继承2/4的冲突仅被显式报告，尚未有独立权威真值裁决或合法产品处理；key仍fallback，s03有8条缺时值/29条onset=null与三连音，s04合计/多声部未过，跨页/tie/slur/tuplet/固定真值/最终模拟器与iPad未做；累计关闭仍23、公开队列50，G-A/G-B未达标。下一轮仍只继续 D-053，先处理 `p000-s03` 证据清楚的缺时值/onset。

## 16. 精修 5 第七段实施记录（D-053 小节内按声部独立 onset 时钟，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053。
- **本轮完成（仍只一条）**：`semantic_producer.py` 将每小节单一 `cursor` 改为按 `voice` 的独立 `cursors`。每个候选列中，每个声部只按自己的时钟取onset；同声部同列和弦仍同onset并按该声部该列最大时值前进；缺时值只阻断该声部；仍无raw行且 `duration=null` 的 `unassigned` 事件保持onset=null，并把该小节之后所有声部onset置null，绝不把未知时值当作零穿过。只改onset以及按onset排序的同列次序，不改音高/时值类型/声部/小节属性/置信度、权重/阈值/真值/契约。源码身份同步为 **`84c7ed88c6fdfdfee9ed2c986b84de557779f9b0c134aa6ccd0ab13db64faf72`**，锁与App同值；权重/params未变。新增2条Python单测（独立声部时钟；未知归属缺行阻断后续）并扩充原缺行用例。
- **实测与验证**：真实彝族舞曲 `p000-s03` m3同时有voice1 16×32nd（各1/8）和voice2 half（2）同起0；旧共用时钟取max=2，把voice1第二个音推至2、vo1结束到31/8。修复后仅 **15个事件（n034–n048）的onset**变化，由`2…15/4`变为`1/8…15/8`，vo1与vo2均结束2；n032=0、n033不变，m1/m2与其余字段完全不变，8条缺行仍全null，全系统29条null onset未变。`p000-s04` 55个事件仅onset变化且每声部从0连续无空档/重叠，小节结束由29/8、19/4、31/8变为2、5/2、2，但仍不合继承2/4。p000-s01/s02、D-050、r160两页8/8与第六段完全相同；严格LineResult 1.1 schema 13/13；Python **52/52**、App JVM **884/884**、CLI **28/28**、iOS模拟器目标编译通过；[独立审计](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice7/audit-voice-clock-slice.json) `expectations_pass=true`（15/15）、`acceptance_claimed=false`。
- **仍不能关闭**：s02 m3 5/2对继承2/4冲突未解决；key仍fallback；s03 m1/m2仍8条缺时值/29条onset=null与未投影三连音（本轮实证8条缺行中7条与raw-adaptive把音头误标`tuplet_3`的框IoU≥0.57，1条与宽框部分重叠；D-058只登记，不改raw）；s04 m1/m2节奏仍不符；跨页/tie/slur/tuplet/固定独立真值逐字段评分/最终模拟器与iPad未做；累计关闭仍23、公开队列50，G-A/G-B未达标。下一轮仍只继续 D-053，不开始 #06。

## 17. 精修 5 第八段实施记录（D-053 休止符小节框纵向归属，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053。
- **本轮完成（仍只一条）**：真实 `p000-s03` 第1小节左侧谱表上方的小节号「7」被raw报成 `rest_eighth` conf `.556`，旧投影只按x把它附到小节生成 `r001` 并把 `n001.onset` 推到 `1/2`；该raw框 `[101.4,110.3,116.0,126.0]` 与唯一横向候选小节框 `[37.1,131.5,636.5,191.5]` 纵向无交集、间隙-5.5px。`semantic_producer.py` 对raw rest增加y区间正重叠要求，不满足者不投影并保留 `sem-rest-outside-measure-frame-001` missing_evidence；不改raw、模型、阈值、置信度或契约。源码身份同步为 **`91b94536300e6e0334aae18b117f9703f3261f56f435f1898f39a4a76d6cda6c`**，锁与App同值；权重/params未变。
- **实测与验证**：真实 `p000-s03` 事件 **49→48**、仅移除误投影 `r001`、仅 `n001.onset` 由 `1/2→0`、m1去掉rest warning、uncertainties **10→11**；其余事件逐字段不变，8条缺raw行仍 `type/duration/onset=null`，m1/m2后续仍null。`p000-s01/s02/s04`、D-050、r160两页8/8与第七段**逐字节相同**；严格LineResult 1.1 schema **13/13**；Python **53/53**（新增1条小节框纵向交集回归）、App JVM **884/884**、CLI **28/28**、iOS模拟器目标编译通过；[独立审计](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice8/audit-rest-frame-slice.json) `expectations_pass=true`（20/20）、`acceptance_claimed=false`。
- **仍不能关闭**：s03仍有8条缺raw行、29条onset=null及未投影三连音；s02 m3 5/2与继承2/4冲突仅留证未解决；key仍fallback、s04节奏仍不合继承2/4、跨页/tie/slur/tuplet/固定真值逐字段评分/最终模拟器与iPad未做；累计关闭仍23、公开队列50，G-A/G-B未达标。下一轮仍只继续 D-053，不开始 #06。

## 18. 精修 5 第九段实施记录（D-053 完整三连音时值/连音/声部投影，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053。
- **本轮完成（仍只一条）**：真实 `p000-s03` m1四个、m2五个完整三连音组：每条高置信 beam 恰含3个不同候选列、组内同具体声部且无 grace/dots/tie/slur/tuplet，每个组恰有一条高置信 `tupletNum` 在 beam内并有一条 `tuplet_3` 与成员正重叠，全部标记/部分高置信beam一一配对，组外事件已有 concrete duration。拍号状态只接 observed/inherited；m1继承2/4四组 → 每组1/2、每音1/6；m2印3/4五组+四普通32分 → (3−4×1/8)/5/3=1/6；1/6×3/2=1/4命中16分，写 `type=16th,duration=1/6,tuplet={3,2}` 并按组内证据填回8条缺raw行的声部。`tuplet_3` 不当组范围，组范围只取 beam+候选列；不改音高/bbox/confidence/属性/raw/权重/阈值/契约。源码身份同步为 **`c330f0f0fd03a4e080d2b265468b8983f62bfe561c7ede3652694ac725bba405`**，锁与App同值；权重/params未变。新增2条Python回归，总55/55。
- **实测与验证**：真实 `p000-s03` 仍48事件、ID集合不变；m1 12/12、m2 19/19 的duration与onset全有值（旧8条缺duration、29条缺onset归零）；27个三连音成员全 `16th/1/6/3:2/voice1`，m1总2、m2总3；m2 `n025–n028` 仍 `32nd/1/8/无连音`，只有onset后移；m3逐字段不变。共31个事件在允许字段内变化。其他12份真实输出与第八段逐字节相同；4次local-detect退出0/stderr空，schema13/13、独立审计27/27、`acceptance_claimed=false`。详见 [精修5记录 §14](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)。
- **仍不能关闭**：s03 key仍fallback；s02 m3 5/2对继承2/4冲突仅留证未解决；s04节奏/低置信三连音未处理；跨页/tie/slur/tuplet其它producer、固定真值逐字段评分、最终模拟器与iPad未做；累计关闭仍23、公开队列50，G-A/G-B未达标。下一轮仍只继续D-053，不开始#06。

## 19. 精修 5 第十段实施记录（D-053 并行声部八分三连音投影，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053。
- **本轮完成（仍只一条）**：真实 `p000-s04` m1/m2为两个独立声部：上声部为两组连续 beam 的16个32分（每组8个），下声部为两组各3个八分三连音。raw高置信`beam`10条、`tupletNum`4条（conf .798–.997）；`tuplet_3`4条均低置信（.093–.296）且几何混杂，不采用、不改阈值。`semantic_producer.py` 新增 `_reconcile_concurrent_voice_triplets`：按符干方向同侧+最近矩形距离把每个音唯一归到beam；每条beam以成员原voice候选的置信度加权多数定声部且胜出至少为第二名2倍；至少一条无标签beam长≥4，每条三成员beam恰配一条高置信`tupletNum`，所有高置信标签/beam和全部事件均通过成员、声部、时值门槛。逐声部用拍号：上声部16×1/8=2恰为2/4；下声部 (2−0)÷2组÷3=1/3，1/3×3/2=1/2唯一命中eighth，写`type=eighth,duration=1/3,tuplet={3,2},voice=2`。仅`duration/type/tuplet/voice/onset`可变化；不改音高/bbox/confidence/属性/raw/权重/阈值/契约。源码身份同步为 **`fa57cb7184b94bb2fd554ba7d735c30bdf0bc2975e5eb40d7f18d6be23cfc189`**，锁与App同值；权重/params未变。新增2条Python回归（并行声部正例+5类反例），总57/57。
- **实测与验证**：真实 `p000-s04` 事件仍61、ID集合与三小节数量`[22,22,17]`不变；m1/m2共25个事件仅在允许字段内变化（onset23、duration12、tuplet12、voice5、type3），m3逐字段/顺序不变。m1/m2各声部现为：voice1 16/16 `32nd/1/8/无连音`、onset `0,1/8,…,15/8`收于2；voice2 6/6 `eighth/1/3/3:2/voice2`、onset `0,1/3,2/3,1,4/3,5/3`收于2。3条低音把误报`32nd/1/8`改`eighth/1/3`；5个声部标签纠正为beam加权多数（`n010/n011`→1，`n005/n016/n038`→2）；m1/m2各加同一条triplet warning，uncertainties仍2条且内容不变。`p000-s01/s02/s03`、D-050、r160两页8/8共12份真实输出与第九段逐字节相同；4次local-detect退出0/stderr空，schema13/13、独立审计30/30、`acceptance_claimed=false`。源码身份`fa57cb71…cfc189`，权重/params未变。[精修5记录 §15](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)。
- **仍不能关闭**：调号仍fallback；s02 m3 5/2对继承2/4冲突仅留证未裁决；跨页/tie/slur/tuplet其它producer、固定独立真值逐字段评分、最终模拟器与iPad未做；累计关闭仍23、公开队列50，G-A/G-B未达标。下一轮仍只继续D-053，不开始#06。

## 20. 精修 5 第十一段实施记录（D-053 孤立双音曲线圆滑线投影，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053。
- **本轮完成（仍只一条）**：`semantic_producer.py` 新增 `_project_slurs`，置于三连音与继承拍号冲突检查之后；仅处理互不重叠的 raw `curve`：横向（含12px端点容差）恰好接两个相邻事件音头框、二者同小节同具体声部、非装饰有音高音符、中间无第三列、左右onset有序、两端无既有tie/slur、两音高不同（不同音高排除tie、确立slur）时，写起点 `slur={start:true,stop:false,kind:legato}`、终点 `slur={start:false,stop:true,kind:legato}` 并在受影响小节加 `slur_endpoints_projected_from_isolated_raw_curve_geometry`。相互重叠的raw曲线整簇不猜，记 `sem-curve-ambiguous-*`；同音高/多音/跨小节/跨声部/超长等不满足者保持不写并记 `sem-curve-unresolved-*`。未改音高、节奏、声部、onset、属性、raw、权重、阈值、契约。源码身份同步为 **`b9ab36876f13a45a9834a00a8acf84a2b7c262df1dfb990facb8112487a008f9`**，锁与App同值；权重/params未变。新增2条Python回归，总59/59。
- **实测与验证**：真实 p000-s01 30事件中6条圆滑线12端点（n003→n004、n008→n009、n013→n014、n018→n019、n023→n024、n028→n029）；p000-s02事件34、6条圆滑线12端点（n003→n004、n008→n009、n013→n014、n018→n019、n028→n029、n033→n034），三小节均加slur warning，uncertainties3→4，新增 m3 `sem-curve-ambiguous-001`，原有继承拍号/5-2冲突记录保留；D-050 p002-s01 42事件仅n034→n035两事件slur变化，仅m5加warning，uncertainties仍3；p000-s04事件/警告不变，仅新增长弧unresolved uncertainty，2→3；s03与r160两页8/8共9份输出与第十段逐字节相同。4次local-detect退出0/stderr空，严格schema13/13，独立审计23/23、`acceptance_claimed=false`。App JVM新增真实p000-s01 LineResult→MusicXML→Score圆滑线回归（6条LEGATO、12个slur_ids），App JVM885/885、CLI28/28、iOS模拟器目标编译通过。详见 [精修5记录 §16](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)。
- **仍不能关闭**：调号仍fallback；s02 m3 5/2对继承2/4冲突仅留证未裁决；同音高tie、跨小节/跨系统弧、多音圆滑线、s04长弧、其余tie/slur/tuplet组合未投影；固定独立真值逐字段评分与最终模拟器/iPad未做；累计关闭仍23、公开队列50，G-A/G-B未达标。下一轮仍只继续D-053，不开始#06。

## 21. 精修 5 第十三段实施记录（D-053 跨页属性上下文与缓存失效，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053。
- **本轮完成（仍只一条）**：`worker.py` 的 `_attribute_carry` 从仅同页 `(page_id, order-1)` 改为 `(page_index, order)`；`order>1` 只取同页恰好前一条，`order=1` 且 `page_index>0` 只取同一持久 worker 中紧邻前页已记录的最后一个系统；无前页、跳页或乱序继续 fallback，fallback/derived仍不写入carry。重识别清除同页该行及以后、后续所有页的 worker 上下文；`LocalDetectorSystemRecognizer.kt` 只在真实 worker 成功返回后同步失效当前系统/同页后续/后续页缓存，纯缓存命中不改上下文。未改契约、模型、权重、阈值或语义继承规则。源码身份同步为 **`86d335947c1a41023007ba667d701f78dba0dc3c4a287ebba345a12f40fa98eb`**，锁与App同值；权重/params未变。Python **65/65**（新增3条）、CLI **29/29**（新增1条）。
- **实测与验证**：真实重建 CLI 后，由**一个持久 `local-host`**按页序处理 `r160-lagrima` p0004系统→p0014系统，8/8成功、顺序与结果SHA绑定、stderr空；有序 p0004/4 与第十二段逐字节相同，p0014/4 只把 key fallback warning/uncertainty 改为继承来源（s01继承p000-s04的 `{fifths:0,mode:null}`，s02–s04同页继续），事件/时值/音高/onset/声部/attributes/tie/slur全不变；真实样本调号数值恰为0，变化的是来源。独立单页 local-detect 的 p0004/D-0501/r1608共13/13与第十二段逐字节同；没有前页的新 worker r160-p001 仍 fallback，D-050 p002 仍 fallback。严格 LineResult 1.1 schema **21/21**、[独立审计](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice13/audit-cross-page-slice.json) **17/17**、`acceptance_claimed=false`；App JVM **885/885**、iOS模拟器目标编译通过。见 [精修5记录 §18](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)。
- **仍不能关闭**：s02 m3 5/2冲突未裁决；同音高tie、跨小节/跨系统弧、多音弧、s04长弧、其余tie/slur/tuplet组合未投影；固定独立真值逐字段评分与最终模拟器/iPad未做；累计关闭仍23、公开队列50，G-A/G-B未达标。下一轮仍只继续D-053，不开始#06。

## 22. 精修 5 第十四段实施记录（D-053 孤立同音高双音弧 tie 窄门，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053。
- **本轮完成（仍只一条）**：`semantic_producer.py` 将 `_project_slurs` 扩为 `_project_curves`，不同音高仍按原分支写 slur；同音高仅在单条不相交 raw curve、含12px端点容差横向恰接两个相邻事件、同小节同具体声部、非休止/装饰有写谱音高、中间无第三列、左右onset有序、两端无既有tie/slur、两端音名相同、两端type/duration已知正有理且前音onset+duration等于后音onset时，才写前音 tie start、后音 tie stop，并加 `tie_endpoints_projected_from_isolated_raw_curve_geometry`。缺时值/非连续时钟、重叠、第三列、跨声部或已有关系保持不投影并留证；未改时值/音高/onset/raw/模型/权重/阈值/契约。源码身份同步为 **`70cce251b7728612d71a6e4b662aba75f60fc1e6da5ed2bb8b4ad610f1a3c563`**，锁与App同值；权重/params未变。Python **67/67**（新增2条）。
- **实测与验证**：重跑真实4次 local-detect（p000 4、D-050 1、r160 两页8）与一个持久 local-host 有序 r160 8/8，全部stderr空、结果SHA与stdout/汇总一致；13份单页与8份有序共 **21/21 与第十三段逐字节相同**；严格LineResult 1.1 schema **21/21**、[独立审计](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice14/audit-tie-slice.json) **19/19**、`acceptance_claimed=false`；App JVM **885/885**、CLI **29/29**、iOS模拟器目标编译通过。**真实21份输出的tie仍全null，当前样本没有孤立同音高双音弧正例；正例仅合成单测，p000-s02 m3重叠候选仍整体不猜。** 见 [精修5记录 §19](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)。
- **仍不能关闭**：s02 m3 5/2冲突未裁决；跨小节/跨系统弧、多音弧、s04长弧、其余tie/slur/tuplet组合未投影；固定独立真值逐字段评分与最终模拟器/iPad真实入口未做；累计关闭仍23、公开队列50，G-A/G-B未达标。下一轮仍只继续D-053，不开始#06。

## 23. 精修 5 第十五段实施记录（D-053 双符尾16分消解 p000-s02 m3 拍号假冲突，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053。
- **独立原谱复核**：原 PDF 4×全页/真实原裁图 `p000-s02`（4885×474，SHA-256 `19574e28…0d473`）/raw 几何与第三方公开用户上传的吉他谱第6小节互证：`n025`、`n030` 各有两条符尾，是 `16th/1/4`，而不是上一段投影的 `eighth/1/2`；m1/m2 同类独立音是一条符尾的八分。raw 的6条高置信 flag 中，4条单符尾附着 `note_eighth`，flag高/note头高=1.9573–2.1656；m3两条双符尾附着 `note_32nd`，比值=2.8854–2.9684。第三方谱第6小节拍号2（分母默认4，范围tick9600–11520）、14音共1920 tick=2个四分音符，两个带符尾音各240 tick=16分（起点tick480/1200）；它只是非官方独立互证，不是验收真值。[第三方摘要](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice15/independent-tab-evidence.json)、[高分裁图目录](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice15/raw-evidence/)。
- **实现**：`semantic_producer.py` 将 `_flag_only_eighth_note_ids` 改为 `_flag_only_note_types`，仅对唯一挂接、无 beam、无 grace 的 raw `note_32nd/64th`，按 flag/note 盒高比窄带投影：1.5–2.3→`eighth`，2.7–3.3→`16th`；带间/其他形状保持raw。新增 `short_note_duration_reconciled_from_isolated_double_flag_raw_evidence`；原单符尾 warning 保留给真实单符尾分支。未改音高/bbox/confidence/voice/tie/slur/拍号/调号/谱号/raw/模型/权重/阈值/契约。源码身份 `70cce251…f1a3c563`→**`2352125ecd8f0c95232dcf1f34fdb4bf4f8de4987045864f678bc88df2411a05`**，锁/App同值，权重/params未变；Python68/68（新增双符尾16分正例与带间不决反例）、App JVM886/886（新增真实p000-s02双符尾16分进Score且三小节全合2/4回归）、CLI29/29、iOS模拟器目标编译通过。
- **真实结果与无回归**：`p000-s02` 仍34事件、ID顺序不变；仅m3的11事件13字段变化（`n025/n030`由 `eighth/1/2` 改 `16th/1/4`，9个onset前移；如 n026 `1→3/4`、n030 `3/2→5/4`、n034 `19/8→15/8`），三小节合计`[2,2,5/2]→[2,2,2]`，m3不再有冲突warning、`sem-measure-duration-conflict-003`移除（uncertainties4→3），旧单符尾warning换为双符尾16分warning，拍号仍继承2/4。4次真实 local-detect 共13/13与持久 local-host有序8/8均stderr空、结果SHA与stdout/汇总一致、身份/权重/params绑定；21份真实输出中20/21与第十四段逐字节相同（单页其余12+有序宿主8），仅p000-s02变。严格LineResult 1.1 schema21/21、[独立审计27/27](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice15/audit-double-flag-slice.json)、`acceptance_claimed=false`。详见 [精修5记录 §20](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)。
- **仍不能关闭**：D-053 仍缺同音高/跨小节/跨系统/多音弧、s04长弧、其余tie/slur/tuplet组合、重叠raw曲线、固定独立真值逐字段评分与最终模拟器/iPad真实入口；累计关闭仍23、公开队列50，G-A严格>99%与G-B≤10.0秒仍无同包实测；下一轮仍只继续D-053，不开始#06。

## 24. 精修 5 第十六段实施记录（D-053 唯一可见连通弧解决重叠 raw curve，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053。
- **独立原谱/像素复核**：原裁图 `p000-s02`（4885×474，SHA-256 `19574e28…0d473`）原分辨率区域 `[3078,10,3694,229]`（616×219）显示m3只有一条可见印刷弧，自 `n023`（D6）到 `n024`（C6）；`n022→n023` 上方无第二条。raw57 `.292` `[1650.3,49.7,1708.4,67.2]` 完整包含归一化 `<180` 残留墨迹的唯一8连通弧（122px，bbox `[1658,50,1694,57]`，37×8）；raw59 `.130` `[1607.6,45.2,1670.2,60.5]` 只是左侧片段/重复，若误用会接成同音高连续的 `n022→n023` 假tie。证据：[原图](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice16/raw-evidence/p000-s02-m3-overlap-source-fullres.png)、[raw框标注](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice16/raw-evidence/p000-s02-m3-overlap-source-annotated.png)、[像素证据JSON](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice16/raw-evidence/curve-overlap-pixel-evidence.json)。
- **实现**：`semantic_producer.py` 新增 `_unique_curve_owner_from_pixels`；只在重叠簇中、图宽2380且高匹配时，对并集ROI内屏蔽所有非curve raw框后的残余墨迹求8连通分量，要求恰好1个满足 `≥24 px、宽≥12、高≥2、宽≥2×高` 的弧，且恰好1个raw框完整包含其bbox；其余情况皆返回None保持整簇不猜。`_project_curves` 增加可选 `image_path` 并返回像素解决小节集合，选中raw57后仍走原端点/声部/连续性校验，新增 `overlapping_raw_curve_candidates_resolved_from_unique_connected_arc_pixels`；`enrich_from_detector_files` 传归一化图路径。不改raw/模型/权重/阈值/契约。源码身份 `2352125e…411a05`→**`28d1cc914c721f6314c329c893f0f18335ee5754f2b35144623c578c40faac50`**，锁/App同值、权重/params未变；Python69/69（新正例及三类反例）、App JVM887/887（新真实p000-s02的7条LEGATO/14端点进Score）、CLI29/29、iOS模拟器目标编译通过。
- **真实结果与无回归**：`p000-s02` 仍34事件/ID顺序不变；仅 `/measures[2]/events[2]/slur`（n023）、`/measures[2]/events[3]/slur`（n024）、m3 warnings（追加像素归属warning）、uncertainties（移除 `sem-curve-ambiguous-001`，3→2）变化。7条LEGATO/14端点；tie仍null；继承2/4、空调号0、其余6圆滑线及所有音高/时值/onset/声部/bbox/confidence不变。4次真实local-detect共13/13与持久local-host有序8/8均stderr空、SHA与身份绑定；21份真实输出中20/21与第十五段逐字节同，仅p000-s02变。严格schema21/21、[独立审计28/28](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice16/audit-overlap-curve-slice.json)、`acceptance_claimed=false`。见 [精修5记录§21](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)。
- **仍不能关闭**：仍缺跨小节/跨系统/多音弧、s04长弧、其余tie/slur/tuplet组合、真实同音高tie正例、固定独立真值逐字段评分与最终模拟器/iPad入口；累计关闭仍23、公开队列50，G-A严格>99%与G-B≤10.0秒未达标；下一轮仍只继续D-053，不开始#06。


## 25. 精修 5 第十七段实施记录（D-053 曲线端点纵向同谱带与跨页开口弧留证，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053。
- **独立几何复核**：`p000-s04` m3唯一raw curve `[1695.4,134.8,2428.3,157.4]`在归一化图2380×216上横向含17个事件，但高音A5 bbox y≈21.5–38.1离弧顶约96.7px；纵向±8px同谱带只剩 `n046`（A3 half、voice2、onset0、duration2、收于小节末2），曲线右端2428.3越过最后小节右框2400.3和图宽2380，是右边界开口弧。同源下一页真实 `p001-s01` 的左入raw curve `[103.2,128.7,170.6,138.8]` 横向/纵向都只接 `n001`（A3 half、onset0）。
- **实现**：`semantic_producer.py` 新增 `_CURVE_ENDPOINT_Y_TOLERANCE=8.0`、`_curve_vertically_admits_event`、`_complete_measure_end`；`_project_curves` 先横向12px再筛纵向±8px同谱带，只有仍恰2个端点才走原slur/tie规则。单端点开口弧（最后小节收于小节末且曲线越过右框；或首小节onset0且从左侧进入）不改事件关系字段，只把 `sem-curve-unresolved-*` 的event_id/measure/reason写准；p000-s04指向n046，p001-s01单页指向n001，仍不猜tie/slur。未改raw/模型权重/阈值/契约。
- **真实结果**：21份真实输出20/21与第十六段逐字节同，仅 `p000/p000-s04.json` 的 `/uncertainties[0]/event_id`（null→n046）与 `/uncertainties[0]/reason` 变化，全部小节和61个事件（含tie/slur/音高/时值/onset/voice/bbox/confidence）及另两条uncertainty不变；p000-s04 raw与归一化图逐字节同。p001-s01单页改码前后只有对应uncertainty两字段变化。4次local-detect13/13与有序host8/8 stderr空、SHA/身份绑定；严格schema21/21、独立审计27/27、`acceptance_claimed=false`。源码身份 `28d1cc91…faac50`→**`6a0852c29bcf2c58d4336a3f25ee87542d54fee1becb2ef87419b7d0abf817b8`**，锁/App同值，权重/params未变；Python70/70、App JVM887/887、CLI29/29、iOS模拟器目标编译通过。
- **仍不能关闭**：两端仍是单页内开口弧证据，同一最终Score内如何成对装配跨系统/跨页start/stop且不产生悬挂校验错尚未完成；跨小节/跨系统/多音弧、其余tie/slur/tuplet组合未投影；真实同音高tie正例仍0；固定独立真值逐字段评分与最终模拟器/iPad入口未做；累计关闭仍23、公开队列50，G-A严格>99%与G-B≤10.0秒未达标；下一轮仍只继续D-053，不开始#06。

## 26. 精修 5 第十八段实施记录（D-053 跨页开口弧成对装配应用层与真实页面缺口，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053，未开始 #06 D-026。
- **实现**：新增 `OmrCrossPageTies.kt`。`OmrCrossPageTieResolver.collectCandidates` 只从既有 `sem-curve-unresolved-*` 的 open-ended 原因提取首/末小节端点；`BoundaryCurveHint` 映射为解析后的页内 Score `note_id`，保留检测器 voice token。`resolve` 只在物理相邻两页各恰一 outgoing/incoming、两端同 `step/alter/octave/pitch_midi` 与同 voice、无既有 tie/slur、左端 `onset+duration==末小节 duration_ticks`、右端 `onset==0` 时写互补 tie（同一 `xpage-tie-{左+1}-{右+1}` 组）；任何一项不满足原样返回，不单边写关系、不改音高/时值/onset/声部/bbox/score_id。`NewRecognitionAdapter` 把提示挂到 App 内部 `RecognitionProofreadingPage.boundaryCurveHints`（不改冻结模型）；`App.finalizeBookIfComplete` 从同队列完成页收集 hints；`rebuildRecognitionBookInLibrary` 先把成对页缓存写回再合并；`OmrBookMerger` 不给 `xpage-tie-` 组号加页前缀，冷重建无内存 hints 仍保留 tie。未改 Python/raw/模型/权重/阈值/契约。
- **验证**：新增 `OmrCrossPageTiesTest` 两条（同 A3/voice/时钟闭合 → tie start/stop 同组且 `ScoreSemantics.validate` 无 tie error；写回页缓存后不带 hints 再重建与 MusicXML 往返仍保留；不同音高/声部、多提示、左音未到小节末均不写）。新增真实探针：`p000-s04` 经适配层得唯一 outgoing 提示（源 n046、voice2）；同源 `p001-s01` 候选提取得唯一 incoming（源 n001、voice2）。**但真实右页 45/64 事件缺必要字段（44 缺 onset，其中1个还同时缺 duration/type/voice）被 `NewRecognitionAdapter` 按原 fail-closed 拒绝，故真实整本跨页 tie 仍是 0，合成两页不等于真实验收，未绕适配器。** Python70/70、App JVM890/890（新增3条，0失败/错误/跳过）、`:ios:app:compileKotlinIosSimulatorArm64` BUILD SUCCESSFUL；[独立审计11/11](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice18/audit-cross-page-tie-slice.json)、`acceptance_claimed=false`。未改识别源，21份真实 LineResult 与第十七段逐字节相同。证据：[精修5记录 §23](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)、[验证汇总](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice18/validation-summary.json)。
- **仍不能关闭**：真实跨页tie正例0；跨小节/跨系统/多音弧、其余tie/slur/tuplet组合未投影；固定独立真值逐字段评分与最终模拟器/iPad入口未做；累计关闭仍23、公开队列50，D-053仍唯一running，G-A严格>99%与G-B≤10.0秒未有同一最终包实测。下一轮仍只继续D-053：先查清并补齐真实 p001-s01 m3 缺失 onset 等上游字段，再重走同一配对；不开始 #06。

## 27. 精修 5 第十九段实施记录（D-053 真实 p001-s01 补齐记谱字段并通过应用层 Score/跨页 A3 配对，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053，未开始 #06 D-026。
- **根因与独立证据**：raw p001只有3个measure框，末框右缘1663.7之后恰有两条raw小节线中心1672.85、2365.1，两线间是漏框末小节；旧投影把其后24事件并进m3。候选索引18 `source=morph`、`det_conf=null`、flags含`low_conf,morph_only`、bbox `[1008,115,1024,134]`，与raw note最大IoU 0，被raw `accid_sharp` `[1008.9,107.8,1023.5,140]` conf .984以IoU .558464、覆盖 .9125包住；高分辨率标注图见[原图证据](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice19/raw-evidence/p001-s01-m3-annotated.png)。
- **实现**：`semantic_producer.py` 新增 `_recover_trailing_measure_box`（只凭两条尾随raw小节线补末框，距离/数量/宽度守卫明确）与 `_unmatched_morph_accidental_glyph`（只删被恰一条高置信raw accidental解释的morph_only影子，普通缺raw行仍fail-closed）；`NewRecognitionAdapter.kt` 修正grace写谱，同onset装饰音优先、先forward再写无duration的`<grace/>`，不开启和弦桶、不推进声部游标。源码身份`e85723ba933c34399eba7d517fd5da9c27a6bf870fdefde67ce52e9a38140b9b`，锁/App同值，权重/params未变。
- **真实结果与无回归**：真实p001-s01 3小节64事件/12 uncertainties→4小节63事件（62音符+1休止）/11 uncertainties；仅移除n019，m1/m2逐字段不变，44个存活旧m3事件只有onset变化；m3现20事件收于2个四分音符，m4现24事件收于3个，63/63事件均有具体type/duration/onset/voice（含5个grace）。真实p001首次经适配器得到4小节/62 recognized notes的Score（m3 duration_tick960、m4 1440），与p000-s04的唯一A3提示经resolver配成`xpage-tie-1-2`；单页LineResult tie/slur仍全null，最终App整本/模拟器/iPad未验。5次真实local-detect共14/14系统与持久local-host有序8/8均stderr空/SHA绑定，此前21/21真实输出逐字节不变；严格schema22/22、[独立审计33/33](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice19/audit-p001-fields-slice.json)、`acceptance_claimed=false`；Python72/72、App JVM891/891（新增1条真实p001回归）、CLI29/29、iOS模拟器目标编译通过。详见[验证汇总](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice19/validation-summary.json)与[精修5记录§24](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)。
- **仍不能关闭**：未做固定独立真值逐字段评分；跨小节/跨系统/多音弧、其余tie/slur/tuplet与最终App整本/模拟器/iPad入口未做；累计关闭仍23、公开队列50，D-053仍唯一running，G-A严格>99%与G-B单页≤10.0秒未同一最终包实测。下一轮仍只继续D-053，先走真实两页App整本成对/缓存/冷重建，再其余语义与最终入口；不开始#06。

## 28. 精修 5 第二十段实施记录（D-053 真实相邻页跨页 tie 经整本写回、冷重建与重开保留，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053，未开始 #06 D-026。
- **新增真实回归**：`NewRecognitionRealInputTest.realP001CrossPageTieSurvivesWholeBookCacheWritebackColdRebuildAndReopen`。真实 `p000-s04` 与 `p001-s01` 边界系统分别经 `NewRecognitionAdapter.toProofreadingPage` 得到第 0/1 页 Score 和各唯一 A3 开口候选；`UserLibrary.writeRecognitionPage` 写两页缓存确认初始无 tie；`rebuildRecognitionBookInLibrary(... boundaryCurveHints)` 生成 `mx-book-d053realp000p001` 7 小节整本，恰一条 tie start/stop、同 A3、`measure_index` 2→3、同组、`ScoreSemantics.validate` 无 TIE ERROR；两页缓存各有互补端点（左 start、右 stop）。
- **冷重建与重开**：把落盘字节复制到全新 store/`UserLibrary`，不传任何内存 hints 调用同一重建入口，仍得到同名整本、`entries()` 只有这一本；MusicXML writer→parser 重开后仍恰一对同组 tie。初版测试误要求单页缓存 group 字符串相同；确认 MusicXML 逐页导入会重编页内 group id，跨页持久关系是互补 start/stop，合本/重开由解析器恢复同组一致，故按真实语义断言，非产品缺陷。
- **验证**：产品源码/语义生产者/模型权重/阈值/契约未改，源码身份仍 `e85723ba933c34399eba7d517fd5da9c27a6bf870fdefde67ce52e9a38140b9b`；仅改测试，未重跑真实识别（无新 LineResult，严格 schema22/22 仍指同最终输出）。Python72/72、App JVM892/892（112 文件，0失败/错误/跳过，新增1条真实回归）、CLI29/29、iOS模拟器目标编译通过；[独立审计16/16](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice20/audit-persistence-slice.json)、`acceptance_claimed=false`。见[验证汇总](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice20/validation-summary.json)与[精修5记录 §25](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)。
- **仍不能关闭**：本轮是 JVM 曲库/整本持久化核心路径上、两张真实相邻页边界系统级输入的闭环，不是完整两页最终模拟器/iPad 整本界面、不是固定独立真值逐字段评分；跨小节/跨系统/多音弧、其余 tie/slur/tuplet 组合仍缺。累计关闭仍23、公开队列50，D-053仍唯一running，G-A严格>99%与G-B单页≤10.0秒未同包达标；下一轮仍只继续D-053，不开始#06。

## 29. 精修 5 第二十一段实施记录（D-053 真实 p002-s01 高位符梁上方曲线的双端点投影，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053，未开始 #06 D-026。
- **真实证据**：新增真实 `r5-s1-all` 彝族舞曲 `p002-s01`（manifest crop SHA-256 `5fe336e4…d1a3f18`、裁图 4885×589、归一化 2380×287），持久探测保留 raw。raw55 `.825 [939.4,31.3,996.7,49.1]` 与 raw61 `.738 [2075.4,4.2,2143.3,19.2]` 是带符梁高音区的孤立曲线，与音符头最近纵向间距 61.0px，旧 ±8px 纵向带命中 0；但横向各恰 2 个同小节同具体声部且无第三列的音：`n018`G5→`n019`A5、`n041`D6→`n042`E6。证据见 `docs/recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice21/raw-evidence/`。
- **实现**：只改 `_project_curves`：主纵向带命中 0 且横向候选恰 2 个时才改用这两个横向候选；随后的同小节/同具体声部/onset 有序/中间无第三列/音高等原校验全部保留；>2 列、重叠歧义、单侧开口、长弧不改仍不猜。新增 Python 单测（高位符梁弧正例 + 第三列反例，Python72→73/73）与真实 p002-s01 进 Score 回归（App JVM892→893/893，2 条 LEGATO/4 端点/45 recognized_notes）。源码身份 `e85723ba…140b9b`→`ac8cfdc43f51a5070406861eff7a57177bb37d5e7277eebfb3de5336d70a5099`，锁/App 同值，权重/params 未变。
- **真实结果与无回归**：同身份真实 `local-detect` 4 次 7 系统 exit0/stderr空/身份绑定；p000 4、D-050 1、r5 p001-s01 1 与第十九段逐字节相同；新 p002-s01 仍 4 小节/45 事件，仅 n018/n019/n041/n042 的 slur（2 对 LEGATO）、m2/m4 warning、uncertainties 4→2（只移除两条 curve 未决，保留 time/key fallback）变化，其余字段与 tie 全不变；严格 LineResult 1.1 schema 7/7；[独立审计22/22](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice21/audit-high-curve-slice.json)、`acceptance_claimed=false`；CLI29/29、iOS模拟器目标编译通过。
- **仍不能关闭**：raw 在该真实页只检出 2 条 curve，原图仍可见更多弧未被 raw 检出；多音/和弦弧、其余跨小节/跨系统关系、其余 tie/slur/tuplet、固定独立真值逐字段评分、最终模拟器/iPad 真实整本入口未做。累计关闭仍 23、公开队列 50，D-053 仍唯一 running，G-A 严格 >99% 与 G-B 单页 ≤10.0 秒未同包达标；下一轮仍只继续 D-053，不开始 #06。

## 30. 精修 5 第二十二段实施记录（D-053 raw 漏框六条高位短弧由归一化墨迹窄门恢复，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053，未开始 #06 D-026。
- **真实漏检**：`p002-s01` 的 raw-adaptive 仍只有 2 条 curve，raw-hi 只重复大弧；`p003-s01`/`p004-s04`/`p005-s01` 的 raw curve 为 3/4/3 条，也缺短弧。对 r5 15 页 63 个持久归一化系统筛查：88 个满足候选形状/高度/符梁交叠；37 个命中既有 raw curve 中心；45 个被其他 raw 字形框或 tuplet/span 邻接守卫排除；余 6 个且恰为 p002-s01 三条（m1 `[462,38,477,41]`、m2 `[1061,46,1082,51]`、m4 `[2222,13,2246,17]`）、p003-s01 一条（m1 `[635,13,660,18]`）、p004-s04 一条（m2 `[1199,38,1224,41]`）、p005-s01 一条（m2 `[1248,38,1273,42]`）。六弧均为孤立上拱墨迹、宽≥3×高、sag1.5–2.67px、距下方墨迹7–11px、在最高音符头上方≥29.2px。[证据图](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice22/raw-evidence/arc-recovery-evidence.png)、[63系统筛查](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice22/raw-evidence/unboxed-arc-screening-63.json)。
- **实现**：`semantic_producer.py` 新增 `_project_unboxed_high_pair_slurs`，读取2380×页高的归一化图，对**完整图**求8连通 `<180` 墨迹分量；只在暗像素24–300、宽12–90、高2–12、宽≥3×高、上轮廓sag≥1.0、与下方墨迹净空≥4、在整系统全部事件框上缘之上≥4、与raw `beam` 横向重叠且在其上方、不碰任何非beam/非note raw字形框（含curve）、与raw tuplet/span/grpSym在x±120/y±40无邻接时，才作为候选。整图连通后再筛高度，避免试跑中把斜符梁上缘切成假弧（p002 m3 假候选已归零）。候选仍须经两列同小节/同声部/普通有音高/具体type与duration/onset有序/无既有tie或slur/无中间列/两端异音高等全部校验；通过写互补LEGATO slur并追加明确 warning `unboxed_high_normalized_ink_arc_projected_as_pair_slur`；达到端点校验但失败则记 `sem-pixel-arc-unresolved-*`。不造 raw 行、不改 raw/模型/阈值/契约。
- **真实 before/after**：7次真实 local-detect 共25系统全部 exit0/stderr空/新身份绑定，25/25严格schema。4个系统变：p002-s01新增`n008→n009`、`n020→n021`、`n043→n044`（2→5对）；p003-s01新增`n010→n011`（2→3对）；p004-s04新增`n021→n022`（3→4对）；p005-s01新增`n021→n022`（2→3对）。四系统uncertainties条数不变，ID/顺序/音高/时值/onset/声部/bbox/confidence/tie及其他全部字段不变。19份可比旧真实输出中15份逐字节相同，仅上述4份按允许的6对slur+warning变化；[独立审计15/15](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice22/audit-unboxed-high-arc-slice.json)、`acceptance_claimed=false`。
- **验证**：Python73→74/74（新增高位墨迹弧正例、直线零sag反例、第三列反例、邻接tuplet反例）、App JVM893/893（更新真实p002回归为5对/10端点/45音）、CLI29/29、iOS模拟器目标编译BUILD SUCCESSFUL；源码身份 `ac8cfdc4…a5099`→`b3aadd62…bde5ed`，锁/App同值、权重/params未变；见[验证汇总](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice22/validation-summary.json)与[精修5记录§27](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)。
- **仍不能关闭**：只恢复一类高位孤立短弧，不等于全部圆滑线；多音/和弦弧、低音/长弧/开口弧、其余tie/slur/tuplet、固定独立真值逐字段评分、最终模拟器/iPad整本入口仍未做；累计关闭仍23、公开队列50，D-053唯一running，G-A严格>99%与G-B≤10.0秒未同包实测。下一轮仍只继续D-053，优先建立固定独立真值逐字段评分第一份，不开始#06。


## 31. 精修 5 第二十三段实施记录（D-053 固定独立真值的首份真实逐字段评分，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053，未开始 #06 D-026。
- **固定独立真值**：新增 `build_d053_p000_field_truth.py` 和 `truth-p000-fields.json`（SHA-256 `e3701873…830d`），只从 r218 人工终稿 `transcription.tsv`（`f106c86e…7049c`）、`final-notes.json`（`8c137bb1…b069`）与既有冻结的 p000 系统划分 `truth-p001.json`（`4c9ab54a…fc49`）生成；强制三份源哈希、页1 173音一致、系统长度30/34/48/61。只裁定系统顺序、音序、pitch(step/alter/octave)、印刷小节归属；duration/type/dots/onset/voice/grace/tuplet/rest/tie/slur/bbox/confidence/clef/key/time/barline_end 明确为未裁定。不读预测，不把预测值当真值。
- **评分器与真实评分**：新增离线 `score_d053_field_truth.py`，以稳定编辑距离对齐音高序列，错音高/漏/多分计，并独立比较小节归属；非等音异名不混同，uncertainty 不排除。6个单测通过。对同一当前身份 `b3aadd62…bde5ed` 的真实 p000 四系统173个输出评分：pitch_exact=173/173、wrong=0、missing=0、extra=0、measure_exact=173/173、音序4/4、已裁定音字段173/173；16条 uncertainty 仍保留在分母。报告明确 full_field_accuracy_claim=false、acceptance_claimed=false。**这三个1.0只对应已裁定字段，不能写成整谱准确率或G-A通过。**
- **验证**：独立审计重读原始TSV/冻结音稿/真值/四份真实输出与报告，21/21通过；产品源码/权重/阈值/契约/期望零改动，源码身份不变；因无产品变化没有重跑真实识别、Python语义套件、App JVM、CLI、iOS编译，仅实跑6评分器单测+21独立审计。见 [truth-p000-fields.json](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/truth-p000-fields.json)、[field-score-p000.json](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice23/field-score-p000.json)、[audit-field-score-slice.json](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice23/audit-field-score-slice.json) 与 [精修5记录§28](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)。
- **仍不能关闭**：真值还没有时值、声部、休止、连音裁定；多音/和弦弧、长/低/开口弧、其余tie/slur/tuplet与最终模拟器/iPad整本入口仍未做；累计关闭仍23、公开队列50，D-053仍唯一running，G-A严格>99%与G-B单页≤10.0秒无同一最终包实测。下一轮仍只继续D-053：补独立裁定的时值/声部真值再评分，并核对未覆盖的多音/和弦弧与长/低/开口弧；不开始#06。

## 32. 精修 5 第二十四段实施记录（D-053 p000-s01 图像盲读节奏/声部固定真值与真实逐字段评分，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053，未开始 #06 D-026。
- **盲读隔离与固定真值**：唯一的谱面源是既有真实 `p000-s01.normalized.png`（2380×243，SHA-256 `2eb7d34bfbe55fc160f3cfa0abb470b1e5a6bd1d246dd24460b69909fff804ba`）。一名单独盲读者只读这张图，不拿识别输出/旧真值/代码/其它系统；先把结果冻结为 [blind-rhythm-p000-s01.json](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice24/blind-rhythm-p000-s01.json)（`2be1525e…716e`）。图中3小节、印刷2/4；每小节两遍4个32nd（三道符梁）+1个eighth（单条符尾），全30个有音高符头；各音时值 `1/8×4+1/2`，onset `0,1/8,1/4,3/8,1/2,1,9/8,5/4,11/8,3/2`，每小节恰2个四分音符；无附点/倚音/连音数字或括号/休止，单声部。新增 [构建器](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/build_d053_s01_rhythm_truth.py) 与 [truth-p000-s01-rhythm.json](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/truth-p000-s01-rhythm.json)（`a15576e5…2f30`），仅并入旧固定 `truth-p000-fields.json` 的pitch/印刷小节/系统划分，严格校验三方哈希和每小节时值算术，不读预测。`human_signature_claimed=false`；只覆盖p000-s01 30音，p000-s02/s03/s04余143音节奏/声部未裁定，tie/slur/bbox/confidence/clef/key/time其它子字段/barline_end仍未裁定。
- **评分器、真实结果与验证**：新增 [score_d053_s01_rhythm_truth.py](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/score_d053_s01_rhythm_truth.py)：按音高编辑距离对齐，音高/小节任一错、漏、多都留30分母且不让节奏字段计正确；`duration`/`onset`按有理数等价比较，错字段不能互相掩盖，uncertainty不排除。12个单测全通过；同一最终身份`b3aadd62…bde5ed`真实 `p000-s01`（30音/0休止/0uncertainty）：pitch/measure/type/duration/dots/onset/voice/grace/tuplet各30/30、七项节奏字段联合30/30，印刷2/4与无休止一致。报告 [field-score-p000-s01-rhythm.json](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice24/field-score-p000-s01-rhythm.json) 明确 `full_field_accuracy_claim=false`、`acceptance_claimed=false`、`GA_G_B_claimed=false`。独立审计[20/20](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice24/audit-rhythm-truth-slice.json)不导入构建器/评分器，重读源图/盲读/旧真值/新真值/真实输出与报告并独立复算；[验证汇总](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice24/validation-summary.json)记录源码身份/权重/params不变。
- **仍不能关闭**：产品源码/权重/阈值/契约/期望零改动，未重跑真实识别、Python产品套件、App JVM、CLI或iOS编译，只实跑12评分器单测+20审计；这是30音的已裁定字段评分，不是173音整页节奏准确率或整本/G-A通过。余143音节奏/声部、多音/和弦弧、低/长/开口弧、其余tie/slur/tuplet、真实同音高tie正例、最终模拟器/iPad整本入口仍未完成。累计关闭23、公开队列50，D-053仍唯一running，G-A严格>99%与G-B单页≤10.0秒未同包实测。下一轮仍只继续D-053：盲读并固定p000-s02的34音节奏/声部再评分，随后p000-s03/s04；不开始#06。

## 33. 精修 5 第二十五段实施记录（D-053 p000-s02 图像盲读节奏/声部固定真值与真实逐字段评分，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053，未开始 #06 D-026。
- **固定真值与隔离**：唯一源图 `p000-s02.normalized.png`（2380×231，SHA-256 `e826d765…f205`）给一名单独盲读者；先冻结 [盲读标注](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice25/blind-rhythm-p000-s02.json)（`10c9cf38…1fb5`）：3小节/34个有音高符头/单声部；m1/m2各两组“4个32nd＋1个eighth”，m3为“4个32nd＋1个16th＋4个32nd＋1个16th＋4个32nd”，无休止/附点/倚音/连音/不确定。裁图无可见拍号，2/4仅明示继承自已固定s01；新增 `truth-p000-s02-rhythm.json`（`8a10e18a…6cfd1`），只读旧固定真值与盲读。
- **实测与验证**：新增离线评分器，12单测全通过；真实同源 `b3aadd62…bde5ed` 的p000-s02（34音符/0休止/2 uncertainty）已裁定字段各34/34、七项联合34/34，继承2/4与无休止一致；独立审计22/22。只覆盖34音，不是整页或G-A；产品零改动，仅跑12单测+22审计。累计关闭23、公开队列50，D-053仍唯一running。

## 34. 精修 5 第二十六段实施记录（D-053 p000-s03 节奏/声部/换拍图像盲读固定真值与真实逐字段评分，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053，未开始 #06 D-026。
- **盲读隔离与固定真值**：唯一源图 [p000-s03.normalized.png](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice26/raw-evidence/p000-s03.normalized.png)（2380×284，SHA-256 `40530e17…f3b1dc`），隔离复制给一名盲读者先冻结 [盲读标注](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice26/blind-input/blind-rhythm-p000-s03.json)（`73c1a0fb…455d8c`）：3小节/48符头；m1声部1的12个十六分三连音（4组），m2声部1的15个十六分三连音（5组）＋4个无连音32nd，m3双声部（声部1的16个32nd、声部2的1个二分音符），总时值2/3/2，无休止/附点/倚音/不确定。m1裁图无可见拍号，m2印3/4、m3印2/4；m1有效2/4明示继承自已固定s01/s02。新增确定性构建器与 [truth-p000-s03-rhythm.json](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/truth-p000-s03-rhythm.json)（`69f5a65c…67c000`，schema1.3），只并入旧固定pitch/小节/系统真值，不读预测；人类签名未声称，s04余61音未裁定。
- **评分器、真实结果与验证**：新增离线评分器与15单测全通过（并修正该新增工具空tuplet比较缺陷、加回归）；同一身份 `b3aadd62…bde5ed` 的真实p000-s03（48音符/0休止/11 uncertainty）已裁定字段各48/48、七项节奏字段联合48/48，有效拍号[2/4,3/4,2/4]与顶层初始2/4均对，无可见休止一致；full/acceptance/G-A/G-B均未声称。独立审计不导入构建器/评分器重读并复算26/26。至本段s01+s02+s03共112/173音有节奏/声部真值。产品源码/权重/阈值/契约/期望零改动，只跑15单测+26审计，不冒充产品全回归。仍缺s04余61音、其余弧线/tie/slur/tuplet、真实同音高tie、最终模拟器/iPad整本入口；累计关闭23、公开队列50，D-053仍唯一running，G-A/G-B未达标。证据 [README §31](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)。

## 35. 精修 5 第二十七段实施记录（D-053 p000-s04 双声部/三连音图像盲读固定真值与真实逐字段评分，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053，未开始 #06 D-026。
- **盲读隔离与固定真值**：唯一源图 [p000-s04.normalized.png](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice27/raw-evidence/p000-s04.normalized.png)（2380×216，SHA-256 `46e2521a…de9ce`），隔离复制给一名盲读者先冻结 [盲读标注](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice27/blind-input/blind-rhythm-p000-s04.json)（`6094a400…6d064`）：3小节/61个有音高符头；m1/m2各22音，声部1各16个32nd（两组8个），声部2各6个八分三连音（单梁、3括号，`duration=1/3`、`3:2`），各声部均合计2；m3为17音，声部1的16个32nd＋声部2的1个二分音符；无休止/附点/倚音。全图三小节无可见拍号，盲读据实记`visible_in_crop=false`、分子分母null，每小节明示有效拍号继承未知；m3另有1条不确定记二分音符右侧弧线出图外，无法仅凭本图确认是否延音线。新增确定性构建器与 [truth-p000-s04-rhythm.json](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/truth-p000-s04-rhythm.json)（`56a40710…86b29`，schema1.4），只并入旧固定truth-p000-fields.json（`e3701873…830d`）的61音pitch/印刷小节/系统划分与s01/s02/s03真值哈希，不读预测；人类签名未声称；有效2/4仅从已固定s03最终有效拍号明示继承（m1）/延续（m2/m3），不伪称可见，tie/slur仍未裁定。
- **评分器、真实结果与验证**：新增离线评分器（report schema1.3）与15单测全通过；首次实跑发现**新增评分器自身**把m2/m3 `attributes.time=null` 误判为拍号错，核对真实LineResult只重复印拍号时，改为从初始/最后显式拍号向前继承有效拍号，并追加m2/m3缺失重复属性与显式错拍号单测；未改产品代码、候选或真值，不作产品缺陷编号。同一身份 `b3aadd62…bde5ed` 的真实p000-s04（61音符/0休止/3 uncertainty）已裁定字段各61/61、七项节奏字段联合61/61；三小节有效2/4（继承/延续）与顶层初始2/4均对、无可见休止一致；3条uncertainty与`n046`开口弧保留。`full_field_accuracy_claim=false`、`acceptance_claimed=false`、`GA_G_B_claimed=false`，不是整页/整本准确率。独立审计不导入构建器/评分器重读源图/盲读/旧真值/s01+s02+s03真值/新真值/真实输出与报告并复算29/29。至本段p000四系统共173/173音有节奏/声部真值。产品源码/权重/阈值/契约/期望零改动，只跑15单测+29审计，不冒充产品全回归。仍缺m3开口弧续接、多音/和弦弧、低/长/开口弧、其余tie/slur/tuplet、真实同音高tie、最终模拟器/iPad整本入口；累计关闭23、公开队列50，D-053仍唯一running，G-A/G-B未达标。证据 [README §32](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)。

## 36. 精修 5 第二十八段实施记录（D-053 真实和弦成员延音线由曲线正下方唯一符头窄门投影，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053，未开始 #06 D-026。
- **真实证据与窄门**：源图 [p004-s03.normalized.png](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice28/raw-evidence/p004-s03.normalized.png)（2380×253，`14ca2517…f8a7`）两列 A5＋E5 和弦；raw 三条 curve 中上 `.994 [2096.8,53.0,2125.4,62.0]`、下 `.997 [2096.6,75.0,2126.1,85.2]`。上弧纵向带仅中 n052/n054（gap3.6/3.9px），旧已投影 A5 tie；下弧旧带同中 n052/n053/n054/n055 四成员。新增窄门仅当命中>2、按横向重叠恰成两个印刷列且每列≥2成员、每列恰一普通有音高成员符头顶在曲线下缘0–8px（n053 3.1px、n055 3.0px；A5 −19.6/−19.3px排除）、选中两事件同写谱音高且具体voice/type/duration/onset/无既有tie/slur且同声部时收窄为E5 n053→n055；再走原同小节、onset有序、无中间列、连续时钟校验。仅该分支不把同列另一成员误算中间列；不满足保留旧未决原因。
- **实测与验证**：同一新身份 `1ba37ded…7388e7` 重跑7次真实local-detect共25/25系统exit0/stderr空/身份绑定，严格schema25/25；25份旧真实输出24份逐字节同，仅p004-s03变（`b3089fe9…171b`→`be80d428…f87f`）：仍2小节/55事件，仅n053 tie start、n055 tie stop新增；既有A5 n052→n054、warning、其余字段不变；uncertainties3→2只移除`sem-curve-unresolved-001`。新增App JVM真实回归`realChordMemberTiesEnterProofreadingScoreAsTwoDistinctPairs`（55音/2小节/55 Score事件，两条tie分两组、A5/E5成对、无TIE错误）；Python75/75、App JVM894/894、CLI29/29、iOS模拟器目标编译通过；独立审计17/17、acceptance_claimed=false。源码身份`b3aadd62…bde5ed`→`1ba37ded…7388e7`，锁/App同值，权重/params未变。
- **仍不能关闭**：只覆盖一种和弦成员tie，不代表所有多音/和弦弧；低/长/开口弧、其他多音/和弦弧、其余tie/slur/tuplet、同音高tie独立盲读真值与最终模拟器/iPad整本入口未完成。累计关闭23、公开队列50，D-053仍唯一running，G-A/G-B未达标；下一轮仍只继续D-053，不开始#06。证据[README §33](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)。

## 37. 精修 5 第二十九段实施记录（D-053 真实 p005 相邻小节同音高持续音跨小节 tie 窄门，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053，未开始 #06 D-026。
- **真实证据与窄门**：真实 p005 三份 raw-adaptive 四条跨小节 curve：s02 `[553.5,192.5,1060.3,207.5]`/`[1413.4,191.7,1920.5,207.9]`、s03 `[1026.2,207.0,1482.9,224.7]`、s04 `[574.6,235.9,1136.0,249.5]`；纵向带恰中两个普通非装饰有谱音高的 half 端点（s02 m2→3 A3 `n009→n015`、m4→5 A3 `n022→n028`；s03 m3→4 A3 `n017→n023`；s04 m2→3 E3 `n008→n016`），同voice2、onset0/duration2，前音在小节末2终止、后音onset0。新增 `_adjacent_measure_tie_pair_is_complete`，仅在恰两纵向端点、小节索引相邻、同具体声部与写谱音高（含alter）、两端无既有tie/slur、具体onset/duration/type且两时值为正、前音onset+duration等于该小节完整时钟末端且后音onset=0时才走既有同音高tie输出；其余跨小节/不同音高/非相邻保持旧未决，warning同时加在两端小节。
- **实测与验证**：同一新身份 `64bea6e1…b09a` 重跑7次真实local-detect共25/25系统exit0/stderr空/身份绑定，严格schema25/25；25份旧真实输出22份逐字节同，仅s02/s03/s04变：仍32/35/29事件、5/5/4小节，新增四对互补tie（8端点），其余事件字段与slur不变；warning只在s02 m2–5、s03 m3–4、s04 m2–3；uncertainties 5→3、5→4、6→5，只移除四条跨度曲线原因；s03/s04后续顺序诊断编号相应重排。新增App JVM真实回归 `realCrossBarlineTiesEnterProofreadingScoreAsAdjacentMeasurePairs`（p005-s02 32音/5小节/两对A3 tie，measure_index1→2与3→4、同组一致、无TIE错误）；Python76/76、App JVM895/895、CLI29/29、iOS模拟器目标编译通过；独立审计 [15/15](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice29/audit-cross-bar-tie-slice.json)、acceptance_claimed=false。源码身份`1ba37ded…7388e7`→`64bea6e1…b09a`，锁/App同值，权重/params未变。证据[README §34](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)、[验证汇总](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice29/validation-summary.json)。
- **仍不能关闭**：只补相邻小节同音高持续音tie一类；低/长/跨多小节/跨系统弧、其他多音/和弦弧、其余tie/slur/tuplet、同音高tie独立盲读真值与最终模拟器/iPad整本入口未完成。累计关闭23、公开队列50，D-053仍唯一running，G-A严格>99%与G-B单页≤10.0秒未同包达标；下一轮仍只继续D-053，不开始#06。

## 38. 精修 5 第三十段实施记录（D-053 真实 p005-s04 高位三连梁三音组圆滑线窄门，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053，未开始 #06 D-026。
- **真实证据与窄门**：真实 `r5-s1-all` 彝族舞曲 `p005-s04` 的系统图 2380×293（`94c1d11a…fe4f4`）、raw-adaptive（`8d3c94f3…539c82`）有4条curve；目标 `.756 [1305.3,15.2,1386.4,26.1]` 位于整系统符头上方，旧纵向带0命中。横向±12px恰接同m3同voice1的三列：`n017` A5 32nd/1/8/onset1/2、`n018` B5 32nd/1/8/onset5/8、`n019` A5 16th/1/4/onset3/4；三音头中心1292.30/1334.75/1379.10px，弧宽81.1px覆盖首尾中心距86.801px的93.432%，弧底距最高（y最小）音头62.400px净空；raw beam `[1131.2,30.3,1393.2,75.6]`位于弧下并覆盖整弧与三中心。中间B5与两端A5均不同，排除同音高tie。新增 `_high_three_column_legato_slur_is_complete`，仅当纵向0命中、横向恰3个同小节不同从左到右列、同具体声部、普通非休止非装饰有谱音高、具体可解析正时值且onset递增、无既有tie/slur、弧高于全部音头≥8px、弧宽覆盖首尾中心距≥80%、有raw beam在弧下覆盖全组与三中心、中音写谱音高不同于两端时才取首尾为legato端点，中间不写端点；该分支跳过“中间列”拒绝但保留其余原门。两音弧或三列不够覆盖仍拒绝；不改raw/权重/阈值/契约/真值。
- **实测与验证**：同一新身份 `22d9db5b…d9cc` 重跑7次真实local-detect共25/25系统exit0/stderr空/身份与结果SHA绑定；严格schema25/25；25份旧真实输出24份逐字节同，仅p005-s04变：仍29事件/4小节，仅`n017.slur` start、`n019.slur` stop新增（legato），`n018`保持null，tie/音高/时值/onset/声部/bbox/confidence等均不变；仅m3追加 `slur_endpoints_projected_from_isolated_raw_curve_geometry` warning；uncertainties5→4只移除m3零纵向命中弧，其余未决保持（后续顺序编号重排）。新增真实输入App JVM回归 `realHighRawCurveOverThreeBeamedNotesEntersProofreadingAsOneOuterLegatoSlur`（29 recognized notes/4小节/29 Score事件，`score.slurs.size=1`为LEGATO，仅2端点事件带slur_ids）；Python77/77、App JVM896/896、CLI29/29、iOS模拟器目标编译通过；[独立审计20/20](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice30/audit-three-note-slur-slice.json)、`acceptance_claimed=false`。源码身份`64bea6e1…b09a`→`22d9db5b…d9cc`，锁/App同值，权重/params未变。证据[README §35](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)、[验证汇总](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice30/validation-summary.json)。
- **仍不能关闭**：只覆盖高位raw弧恰跨三连梁音、同小节同声部且raw beam覆盖的一窄类；其它多音/和弦弧、低/长/开口/跨系统弧、其余tie/slur/tuplet、真实同音高tie独立盲读真值与最终模拟器/iPad整本入口未完成。累计关闭23、公开队列50，D-053仍唯一running，G-A严格>99%与G-B单页≤10.0秒未同包达标；下一轮仍只继续D-053，不开始#06。


## 39. 精修 5 第三十一段实施记录（D-053 真实 p003-s01 / p004-s04 高位两框短弧窄门，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053，未开始 #06 D-026。
- **真实证据与窄门**：`p003-s01` m3 raw `.596 [1693.1,22.5,1725.8,30.9]` 与 `p004-s04` m3 raw `.167 [1839.7,42.8,1868.1,51.1]` 均在符梁上方、旧纵向带0命中；±12px宽松容差恰接3列，但 raw 弧框按2px只附着前两框：p003 前两列 `n031` D6 32nd/1/8/onset1、`n032` B5 32nd/1/8/onset9/8（第三 `n033` 离弧11.2px）；p004 前两列 `n033` A5 32nd/1/8/onset11/8、`n034` G5 32nd/1/8/onset3/2（第三 `n035` 离弧10.6px）。新增 `_high_first_pair_of_three_tolerance_columns_is_complete` 仅在恰3横向有序列、同小节同声部具体正节奏/递增onset/无既有tie-slur、2px附着恰前两框、异音高前两音、弧高于三音头≥8px、弧宽≤前两框宽和、raw beam横跨两框并延伸至弧底以下时，只投影前两音互补legato slur；其余保持0命中未决。
- **实测与验证**：同一新身份 `d56f4029…a1ad` 重跑7次真实local-detect共25/25系统exit0/stderr空/身份与stdout哈希绑定；严格schema25/25；25份旧真实输出23份逐字节同，仅p003-s01与p004-s04变：p003仍47事件/4小节、only n031 start/n032 stop slur new、warning m3追加、uncertainties3→2；p004仍46事件/4小节、only n033 start/n034 stop slur new、m3原已有warning所以集合不变、uncertainties3→2；其余字段不变。新增App JVM真实回归 `realShortHighPairSlursEnterProofreadingScore`（p003 47音/4小节/4条LEGATO/8端点，p004 46音/4小节/5条LEGATO/10端点）；Python78/78、App JVM897/897、CLI29/29、iOS模拟器目标编译通过；独立审计32/32、acceptance_claimed=false；锁/App同值，权重/params未变。
- **仍不能关闭**：只覆盖两条高位短弧贴着前两框的一窄类；其它多音/和弦、低/长/开口/跨系统弧、其余tie/slur/tuplet、真实同音高tie独立盲读真值与最终模拟器/iPad整本入口未完成。累计关闭23、公开队列50，D-053仍唯一running，G-A严格>99%与G-B单页≤10.0秒未同包达标；下一轮仍只继续D-053，不开始#06。证据[README §36](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)。

## 40. 精修 5 第三十二段实施记录（D-053 真实 p005 同页相邻系统两条低音 A3 延音线成对，2026-12-23，进行中未验收）

- **计划出处**：`REFINEMENT-PLAN.md` §1 第 4 步；当前唯一队列条目 #05 D-053，未开始 #06 D-026。
- **真实证据与窄门**：`p005-s01` m4 raw `.98 [2010.1,228.7,2362.7,245.2]`（最后小节框 `[1918.2,133.4,2364.5,190.4]` 下方，右端差1.8px）与 `p005-s03` m5 raw `.974 [1977.6,205.3,2359.6,226.8]`（框 `[1901.2,112.7,2356.6,171.4]` 下方，右端越出3.0px），旧纵向带分别只有1/0个命中；`p005-s01/n042`、`p005-s03/n031` 均为 voice2 A3 half、onset0、duration2，完整小节时钟末尾均为2且无既有tie/slur，弧起点在音符框右缘后0.2/12.4px。右对端 `p005-s02/n002`、`p005-s04/n002` 原本就是唯一入左弧所接的 voice2 A3 half、onset0、duration2，写谱音高/声部/时钟相合。新增 Python `_below_staff_outgoing_single_note_candidate`（仅最后小节框下方、右缘≤4px、最后小节唯一纵向命中、完整小节时钟、起于音符框右缘-2..+14px）命名右开口 hint，不写 tie；新增 App `SystemBoundaryCurveHint`/`OmrCrossPageTieResolver.resolveWithinPage`（相邻系统界恰一对一out/in、同写谱音高/MIDI、同voice、左端满小节右端onset0、两端无既有关系）写互补tie `xsys-tie-1-2`/`xsys-tie-3-4`，页内中间hint不泄漏到跨页resolver。未改raw/权重/阈值/契约/真值。
- **实测与验证**：同一新身份 `e7c9eb6047d399cd7b025eb08b2ecfed5dd9d935194fe720f56d6253c69759da` 重跑7次真实 local-detect 共25/25系统 exit0/stderr空/身份与stdout哈希绑定；严格schema25/25；25份旧真实输出23份逐字节同，仅 p005-s01、p005-s03 变：仍46/35事件、4/5小节，事件/小节逐项不变，仅 `sem-curve-unresolved-001` 的 event_id 由null变 `n042`/`n031`、reason 改为右开口未决，uncertainties 3→3/4→4，非曲线未决全保留。新增 common 单测与真实四系统 App JVM 回归：142音/18小节、6个tie_start/6个tie_stop（4旧+2新 m4→m5、m14→m15）、4条LEGATO slur不变、无TIE错误、页边界hints=0；Python79/79、App JVM899/899、CLI29/29、iOS模拟器目标编译通过；独立审计40/40、acceptance_claimed=false。
- **仍不能关闭**：只覆盖同页相邻系统低音的这两条A3 tie；其他高位开口、多音/和弦、其余低/长/跨系统/跨页弧与tie/slur/tuplet、固定独立真值逐字段评分与最终模拟器/iPad整本入口未完成。累计关闭23、公开队列50，D-053仍唯一running，G-A严格>99%与G-B单页≤10.0秒未同包达标；下一轮仍只继续D-053，不开始#06。证据[README §37](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/README.md)、[验证汇总](recognition-v2.1/evidence/refinement-5-d053-2026-12-23/artifacts/after-slice32/validation-summary.json)。
