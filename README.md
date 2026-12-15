# 古典吉他智能谱务系统

**让古典吉他手手上的谱，看得清、拿得来、弹得对。**

一份乐谱从「发黄模糊的一张纸」到「弹对的那一遍」，中间只有三件事：**看谱**、**识谱与制谱**、**实时校准**。这个项目把这三件事做成一条链，共用同一份标准乐谱数据。

| 项 | 现状 |
|---|---|
| 阶段 | 任务卡 41 张：完成 39、进行中 1（T-0507）、阻塞 1（T-0601） |
| 目标 | 第 30 周最小可用版本（MVD）· 第 44 周正式版 —— **基线已按自研渲染调整**，见 [ADR-002](docs/adr/README.md) |
| 形态 | 大屏平板三端同构（**iPad 首发**、安卓、鸿蒙 NEXT），离线优先，不做服务端 |
| 许可 | 主体 Apache-2.0（[LICENSE](LICENSE)）；识别使用 homr（AGPL-3.0 附 app permission）与其 CC BY-SA 4.0 权重，见文末 |
| 文档 | [详细方案 v1.3](docs/spec/古典吉他智能谱务系统-详细方案%28定稿版%29-v1.3.pdf) · [技术路线 v1.3](docs/spec/古典吉他智能谱务系统-技术路线与可行性论证-v1.3.pdf) · [开发手册 v1.2](docs/spec/古典吉他智能谱务系统-开发手册-v1.2.pdf) |

---

## 这是什么

**面向古典吉他演奏者的智能谱务工具**，不是「吉他谱浏览器」。

它服务的不是「随便看看谱」的人，而是真的要坐下来练琴、要弹完一整首曲子的人。这种人对手上那张谱有三个刚性诉求，正好对应三个功能：

| 功能 | 解决什么 | 产品形态 | 关键体验指标 |
|---|---|---|---|
| **一 · 看谱** | 纸谱摊不开、手机屏太小、PDF 放大就糊、翻页打断演奏 | 大屏平板看谱器：矢量渲染任意缩放不糊；竖屏单页为默认，另给按行放大的演奏模式；光标跟随；脚踩翻页踏板、自动滚屏、常亮、防误触；手写批注与指法 | 翻页零等待、缩放不糊、光标不错位、演奏中不被打断 |
| **二 · 识谱与制谱** | 好谱只存在于纸质教材、复印本、翻拍照片里，既不能编辑也不能播放；而五线谱只说音高，不告诉你怎么按 | 图片/PDF → 可编辑矢量谱；上排五线谱、下排六线谱对照；六线谱给出弦位、品位、左手 ⓵⓶⓷⓸ 与右手 p i m a | 单页修正耗时、指法合不合手、五线六线是否逐音对齐 |
| **三 · 校准** | 练琴最大的坑是「不知道自己弹错了」，等到上课才被老师指出来 | 边弹边听，光标跟着走，当前音对错即时反馈且**不打断**；一曲结束出逐音报告，错音在五线谱与六线谱同一位置高亮 | 跟得住（自由速度、错音不脱轨）、判得准（误报率）、不打断 |

三者不是三个系统，而是**同一份标准乐谱数据的三个使用面**：识谱把谱弄进来，看谱天天读它，校准拿它当真值去比对演奏。所以数据模型必须先立住——这是全项目排第一的原因。

用户视角看，是一条连续的链：

```
手上那张糊谱 → 拍进平板变成矢量对照谱 → 看清每个音怎么按 → 摊开练（脚一踩就翻页）→ 弹完知道错在哪几小节
   起点：纸            识谱与制谱              识谱与制谱                    看谱                    校准
```

**和通用吉他软件的区别**：护城河不在「有六线谱」——制谱软件二十年前就有。真正没人同时做对的是两头：入口把纸谱救成矢量对照谱，出口听着你弹、当场判对错，中间共用同一份数据。任何一环单独做都不成立，必须连成一条链才有价值。

**关于「能不能扒谱」**：校准要求系统听着演奏、知道弹了什么音、跟谱走、判断对错，这套听音能力换个输出方向就是转谱。所以能力是一套、出口是两个——第一版把校准做扎实，转谱作为同源出口一并交付。

---

## 最终会是什么样

不是概念图，是三个具体场景的验收状态。下面每张图都是方案里已经算过账、定过指标的效果预演。

### 看谱：竖屏单页是默认，演奏时切按行放大

同一份谱的两种取用方式。整页通读结构完整但线距只有 1.50 mm（舒适下限）；演奏模式只留当前行与上下各一行，线距翻到 2.88 mm，品位数字和圈号一眼可辨。

![整页模式与演奏模式对比](docs/assets/fig-02-reading.png)

### 识谱：一张糊掉的复印谱，变成能放大、能编辑的对照谱

左边是现状（倾斜、阴影、断线、手写批注、放大即糊），右边是目标：五线谱保留原调号声部时值，六线谱给出弦位品位与左右手指法，矢量、可编辑、可播放、可检索。

![识别前后对比](docs/assets/fig-03-omr.png)

### 校准：边弹，它边跟，错了当场知道

核心约束是**不打断**：不停光标、不弹窗、不中断采集。错误分三档（确定/疑似/无法判定），低置信度不计入正确率，错误在五线谱与六线谱上同时高亮。

![校准模式](docs/assets/fig-04-calibrate.png)

### 判定标准只有一个

> 古典吉他演奏者拿到手，能不能用它看谱练琴、能不能把手上那张糊掉的谱变成清晰的对照谱、能不能知道自己弹对没弹对。三问都答「能」，产品即成立。

所以交付节奏也不是「做完了再给」，而是分波段：**每个阶段结束时，三大功能中至少有一个可以真实使用**。

| 里程碑 | 时点 | 内容 |
|---|---|---|
| M1 | 第 12 周 | 能导入一首真谱并解出合法指法（硬约束零违反） |
| **M2 · MVD** | **第 22 周** | **看谱、制谱、播放、批注可用，能真实练琴** |
| M3 | 第 28 周 | 实时校准上线，转谱出口可用 |
| M4 | 第 44 周 | 性能全部达标，首批 10–20 位用户试用 |

---

## 技术路线

一条数据流，从纸到声音，贯穿到底。每一格都是一个可独立开发、输入输出确定的模块——这是整套方案能并行、能回归、能定位错误的前提。

![数据流](docs/assets/fig-05-dataflow.png)

### 七层架构：哪些能并行，哪些必须串行

分层不是为了好看，是为了让多个开发单元同时动手而不打架。

![七层架构](docs/assets/fig-06-layers.png)

| 层 | 职责 | 平台属性 | 主责角色 |
|---|---|---|---|
| L1 知识库 | 定弦、指板、和弦、权重、阈值（版本化 YAML + Schema） | 纯逻辑 | A2 |
| L2 数据模型 | 统一乐谱模型、格式双向映射、排版结果结构 | 纯逻辑（冻结区） | A0 / A2 |
| L3 乐谱语义 | 演奏顺序展开、变音作用域、乐理校验 | 纯逻辑 | A2 |
| L4 指法求解 | 候选枚举、手型模型、束搜索、右手 pima | 纯逻辑（关键路径） | A1 |
| L5 听音与校准 | 采集、起音、音高、增量对齐、错误分级、转谱 | 半平台 | A5 |
| L6 编排 | 练习流程、播放控制、录音会话 | 平台相关 | A4 |
| L7 渲染与交互 | 五线谱/六线谱渲染、光标、编辑、批注 | 平台相关 | A3 / A4 |

**纪律项**：L1–L4 不得引入任何平台依赖，CI 强制检查——这样两百首曲子的回归可以在桌面上秒级跑完，算法工程师不用开模拟器。

**关键路径**是 `L1 → L2 → L3 → L4` 这条串行链（约 11–13 人周），它决定工期；排版线、附件线、听音线只能在它之后或旁边填充。串行做，工期翻倍。

### 四个决定，把方案钉在这里

1. **数据模型先立住。** 三个功能共用一份数据；模型不先冻结，三个功能各做一套，后期返工等于重做。
2. **演奏顺序必须显式展开。** 反复、跳转、一二房不展开，播放顺序、光标位置、小节编号、录音对齐、错误定位会五套逻辑各错各的。
3. **指法求解必须排在排版之前。** 六线谱上画什么取决于算出了什么，顺序反了就得先画一遍再擦掉重画。
4. **一套听音能力、两个出口。** 校准与转谱共用采集/检测/对齐链路，不做两套。

### 选型现状（阶段 0b 结论与后续变更）

| 方向 | 候选 | 状态 |
|---|---|---|
| 乐谱渲染 | **CMP（Skia）自绘** + SMuFL(Bravura) | ✅ 已落定（ADR-002）：整页 7.04 ms、滚动 59.7 fps、重排 8.15 ms |
| 乐谱识别 | **homr 1.0.0（AGPL-3.0 附 app permission，权重 CC BY-SA 4.0）**：6 个 ONNX 模型 + Kotlin 移植管线，三端 onnxruntime 原生推理，无服务端 | ✅ 已采用（ADR-030），已接入 iOS/Android；oemer 降为参照实现。评测见 [清晰 30 页](docs/handoff/omr-clear30.md)、[真实老扫描](docs/handoff/omr-public-real.md) |
| 音高检测 | 概率 YIN 类（端上首选）/ CREPE（精度高但端上不可行） | ✅ 已落地概率 YIN（T-0503）；真机声学回环 5/5 次检出，采集→回调 7.8 ms（ADR-005） |
| 许可证 | **主体 Apache-2.0**；homr 派生文件 **AGPL-3.0 + app permission**；权重 **CC BY-SA 4.0** | ✅ 已接受（ADR-003 / ADR-030）。训练数据与分发渠道法务确认待外部（T-0507） |
| 实现语言 | **Kotlin Multiplatform（KMP）** + Compose Multiplatform | ✅ 已落定（ADR-001 / ADR-009）：`core/` 一套 Kotlin，JVM 桌面测试 + iosArm64 + Android 外壳 |

### 风险与降级（完整 10 条见方案第 17 章）

| 编号 | 风险 | 降级预案 |
|---|---|---|
| R1 | 混合渲染性能不达标，或渲染库不暴露事件横向坐标 | 换商业排版组件 / 自研五线谱布局（+3 个月）/ 短期只做五线谱+简化六线谱 |
| R2 | 识别准确率上不去 | 后置或去掉识别，主推乐谱导入与快速录入，产品依然成立 |
| R4 | 开源识别引擎准确率不足 | **已缓解**：主引擎改用 homr 1.0.0（ADR-030），清晰印刷谱 30 页与真实老扫描 10 页已有评测；真实古典吉他扫描页逐音真值仍待补（T-0507） |
| R6 | 鸿蒙 NEXT 适配成本失控 | 走 CMP 鸿蒙官方分支，先在 POC 上验渲染与 ONNX 推理 |

`R1` 和 `R4` 必须在阶段 0 解决——它们决定项目骨架，越晚发现代价越大。

---

## 开发步骤

七个阶段、44 周（自研渲染基线），按「每个阶段结束至少有一个功能能真实使用」排。

> **为什么从 32 周变成 44 周**：T-0005 spike 实测后，渲染定为自研（比 WebView 方案快 2.2–3.2 倍，且横坐标完全可控），渲染工作量 24–30 人周，原估漏算鸿蒙分支与 golden-image 回归。宁可现在说清楚，不要做到一半再改口。

![32 周路线（旧基线，实际以 44 周为准）](docs/assets/fig-07-roadmap.png)

| 阶段 | 内容 | 工期 | 累计 | 出口判据（摘一条硬的） |
|---|---|---|---|---|
| 0a 规范冻结 | 定弦/音高/指法标记规范、数据模型、展开规则、黄金集协议、目录与接口签名 | 2 周 | 2 周 | 指板 6 弦 × 20 品共 120 个位置音高全对；无「待定」项 |
| 0b 技术验证 | 渲染十项验证、TAB 识别初测、许可证结论、音频延迟实测、技术栈落定 | 2 周 | 4 周 | 三个「会推翻路线」的问题各有一份明确结论，不留模糊 |
| 1 乐理底座 + 指法 + 导入 | 指板表、展开器、变音作用域、候选枚举、手型、硬约束、代价、束搜索、右手、导入链路 | 8 周 | 12 周 | 硬约束违反 = 0；与专家首选一致 ≥60%，前三覆盖 ≥80% |
| 2 渲染与编辑 | 双谱表共用横坐标、指法标记避让、缩放翻页、指法修改与锁定、导入导出 | 6 周 | 18 周 | 五线六线同一事件 x 差 < 0.5 px；竖屏品位数字 ≥16 磅无遮挡 |
| 3 播放与演奏交互 | 播放、光标跟随、循环提速、踏板、常亮、防误触、手写批注、节拍器 | 4 周 | **22 周** | 光标与音频时钟误差 ≤16 ms；批注延迟 <50 ms → **MVD** |
| 4 实时校准 | 低延迟采集、起音、音高、增量对齐、实时光标、错误分级、报告、转谱出口 | 6 周 | 28 周 | 跟随延迟 ≤150 ms；检出 ≥80%、误报 ≤15%；速度波动 ±30% 可用 |
| 5 识谱图像通道 | 拍照向导、预处理、质量评分、识别接入、原图对照校对 | 8–10 周 | 并行 | 音符级 ≥92%；单页修正 ≤3 分钟 |
| 6 打磨与试用 | 按性能预算逐项打表、鸿蒙原生验收、埋点、打包、首批试用 | 4 周 | **44 周** | 第十四章全部指标达标；试用用户连续 30 分钟不被打断 |

`阶段 5` 与 `阶段 2–4` 并行，不占主时间轴；必须压缩时的裁剪顺序是：图像识别后移 → 逐音报告简化 → 指法只出一条候选 → 降束宽换速度。**阶段 0 与阶段 1 的测试不许压**，那是地基。

### 七个波次、41 张任务卡

阶段是「交付什么」，波次是「谁在什么时候动手」。三个功能不是齐步走，是分波段交付：

![波次矩阵](docs/assets/fig-08-waves.png)

| 波次 | 周次 | 本波必须完成 | 出口判据 |
|---|---|---|---|
| W0 | 0–4 | 契约、模型、指板表、黄金集五首、四份验证结论 | 无「待定」项；许可证与渲染方案各有结论 |
| W1 | 4–9 | 展开器、变音作用域、候选枚举、手型模型、导入链路 | 能导入一首真谱并解出合法指法 |
| W2 | 9–14 | 硬约束、代价、束搜索、右手、局部重算、双谱表坐标 | 硬约束 0 违反；前三 ≥80% |
| W3 | 14–18 | 整页/演奏模式、指法编辑与锁定、视觉回归、播放 | x 差 <0.5 px；16 磅无遮挡 |
| W4 | 18–22 | 踏板、防误触、批注层、性能打磨、MVD 集成 | 第 22 周达到 MVD |
| W5 | 22–28 | 采集、起音、音高、对齐、错误分级、报告、转谱 | 延迟与检出达标；10 分钟不脱轨 |
| W6 | 40–44 | 识别校对界面、鸿蒙原生、埋点、打包、试用 | 第 44 周正式版 |

41 张卡的完整清单（卡号、角色、依赖、交付物）见 **[开发手册 · 表 9-2](docs/plan.md#41-张任务卡)**，或直接 `python3 agents/dispatch.py --list`。每张卡都可独立验收，实际执行可以再拆，但**不许合并成更大的卡**。

### 五道质量门

| 门 | 时机 | 核心问题 | 谁签 | 不过怎么办 |
|---|---|---|---|---|
| G0 提交门 | 每次提交/PR | 这段代码本身合格吗（8 条） | CI 自动 | 打回，不许合 |
| G1 模块门 | 一个模块交付 | 这个模块能独立被信任吗（10 条） | A7 + 消费方 | 打回，补测试 |
| G2 阶段门 | 每个阶段结束 | 验收断言全过了吗 | 人（项目负责人） | 阶段不结束 |
| G3 发版门 | 对外发布前 | 达到发布门槛矩阵哪一列 | 人 | 降级发布或推迟 |
| G4 试用门 | 首批用户试用 | 真实用户能连续用下去吗 | 人 + 试用者 | 回炉 |

---

## 谁来干：九个智能体

并行开发的乱子，八成不是能力问题，是「两个人改到同一个文件而彼此不知道」。所以这项目的分工不靠开会强调，靠**目录写权 + CI 拦截**。

| 角色 | 名称 | 一句话职责 | 唯一写权 |
|---|---|---|---|
| A0 | 架构与契约 | 冻结项、契约、跨模块裁决、选型结论 | `contracts/` `core/model/` `rules/` `docs/` `README.md` |
| A1 | 核心算法 | 五线谱 → 六线谱指法，关键路径最重一环 | `core/fingering/` `core/righthand/` `tools/score-lint/` |
| A2 | 乐理语义 | 定弦指板、演奏展开、变音作用域、格式映射 | `core/theory/` `core/semantic/` `core/musicxml/` |
| A3 | 排版渲染 | 双谱表布局、共用横坐标、避让、按行取子集 | `core/layout/` |
| A4 | 客户端 | 三端外壳（iPad / 安卓 / 鸿蒙）、三种看谱模式、编辑、录音、设备能力 | `android/` `ios/` `ohos/` |
| A5 | 听音校准 | 起音、音高、增量对齐、错误分级、报告、转谱 | `core/audio/` |
| A6 | 识谱 | 图像预处理、homr 识别管线移植、指法候选、校对界面 | `core/omr/` `feature-ocr/` |
| A7 | 测试与数据 | 黄金集、契约测试、回归报告、性能实测 | `core-test/golden/` |
| A8 | 集成与发布 | CI、合并、门禁、打包、发版 | `tools/` `.github/` `_ci/` `bin/` |

三条写进机器的硬规矩：

1. **写权只有 `agents/roster.yaml` 里那份。** 不在这份列表里的目录，改一行也算越界，`_ci/check_boundary.py` 直接拒。
2. **契约变更必须带 RFC 编号**，且只有 A0 能改；`contracts/.snapshot` 是哈希锁，改了不盖章 G0 就红。
3. **黄金集（考卷）只有 A7 能改。** 算法角色改不了它——这是防「改测试让它变绿」的最后一道锁。

九个角色的完整定义（目标/写权/读权/禁止/交付物/完成定义）在 [`agents/roster.yaml`](agents/roster.yaml)，由它生成的九份角色包在 `agents/A0` ～ `agents/A8`。分工怎么落地、边界怎么处置、合并怎么排、每天怎么同步，见 **[协作与边界](docs/process.md)**。

---

## 开发进度

<!-- PROGRESS:BEGIN 由 bin/progress.py 生成，手改无效 -->
**总进度 39 / 41 张卡（95%）**　当前波次 **W4–W6**　进行中 1 张

| 波次 | 周次 | 卡数 | 完成 | 进行中 | 进度 |
|---|---|---|---|---|---|
| W0 | 0–4 | 8 | 8 | 0 | `██████████` 100% |
| W1 | 4–9 | 5 | 5 | 0 | `██████████` 100% |
| W2 | 9–14 | 7 | 7 | 0 | `██████████` 100% |
| W3 | 14–18 | 6 | 6 | 0 | `██████████` 100% |
| W4 | 18–22 | 4 | 4 | 0 | `██████████` 100% |
| W5 | 22–28 | 6 | 6 | 0 | `██████████` 100% |
| W6 | 28–32 | 4 | 3 | 0 | `████████░░` 75% |
| **W4–W6** | 18–32 | 1 | 0 | 1 | `░░░░░░░░░░` 0% |
| **合计** | 0–32 | **41** | **39** | **1** | `██████████` 95% |

> 2026-12-16（T-0301 L-D10b 二度符头错位）：A3 新增 SecondNoteheadDisplacement——同列自然音级连续的二度段内按奇偶错位，奇数位符头右移一个符头宽（两音二度=高音右移；三/四音连续按奇偶交替），低音与 event_x 不动、符干/符尾/符杠留在原位；同线位加线合并为横向并集以盖过被移符头；段内附点排到最右符头右侧，两音二度且低音在线上时低音附点下移一个间；弧锚点跟随被移符头；MinWidthModel 计入右移与附点右排的右包络；引擎 0.17.0→0.18.0，规则/RenderRules/契约未改。新增 SecondNoteheadTest 9 例、AccidentalGlyphTest/LayoutContractEdgeTest 更新；core:layout 194→203、全仓 jvmTest 1378→1387 全绿；视觉 20/20 0 px（19 重出、新增 20-second-clusters，旧 18 张逐文件未变）、基线 19→20 张 345→366 KB；iOS arm64 与 Android assembleDebug 通过。限制：三音以上连续二度的附点纵向避让未做、装饰音列不参与、同 onset 多声部仍共用符干、弧仍不进纵向避让。见 docs/handoff/route-second-noteheads.md、ADR-057。 2026-12-16（T-0301 L-D10 场景 + 相邻二度记号错开）：A3 新增 AccidentalStagger——同列和弦里自然音级连续的二度临时记号，高音记号左移一个记号宽（低音不动、符头与 event_x 不变）；MinWidthModel 计入 width5/左包络，首列谱号让白取全曲最大 stagger；引擎 0.16.0→0.17.0，规则/RenderRules/契约未改。补 3 张视觉（17 高把位两位品位密集 16 分、18 三声部交织、19 四音和弦加二度记号与部分横按/伸展）与 4 例测试（AccidentalGlyphTest +1、Ld10ScenarioTest 3 例）；core:layout 190→194、全仓 jvmTest 1374→1378 全绿；视觉 19/19 0 px（旧 16 张逐文件未变）、基线 16→19 张 258→345 KB。限制：二度符头仍共 x、同 onset 多声部共用符干、BELOW_TAB 仅一行 pima、连续 3 个以上二度保守逐个左移、三声部演奏可读性未复核。见 docs/handoff/route-ld10.md、ADR-056。 2026-12-16（T-0301 L-D6h 逐行纵向实测）：A3 新增 SystemVerticalExtents；引擎改两阶段（3a 用 yTop=0/FULL 量每行字形，3b 用最终 yTop/真实标注层级生成），量出上/下留白与逐列 staff↔tab gap（含符干/符尾/符杠/加线/把位号/装饰音/休止符；符杠按几何覆盖归列；六线谱侧与 tie/slur 不算；逐列配对禁止全行最大保留配最低音），只增不减、按实际 pitch 分页，测量固定 FULL 保 L-D5 稳定；规则默认未改、引擎 0.15.0→0.16.0、契约/schema/MusicXML/RenderRules 未改。VerticalExtentsTest 6 例（E4→C6 显式上符杠上留白 3.93 space；E4 下符干 gap 5.19；01-open-string 4.665 回归；A3+E4 下符杠跨列 7.45；四档标注层级几何一致；窄视口分页），core:layout 184→190、全仓 jvmTest 1368→1374 全绿；视觉 16/16 0 px（未重出基线）；LayoutPerformanceTest 200 小节 1.50mm 5.43 ms / 2.88mm 5.31 ms（预算 200 ms）；iOS arm64 与 Android assembleDebug 通过。限制：tie/slur 弧不参与测量、下留白当前不触发、符杠跨列按整体最低点保守计、测量固定 FULL 使 NONE 仍按 FULL 留白、符杠缺口仍未做、真实谱未逐页复核。见 docs/handoff/route-vertical-extents.md、ADR-055。 2026-12-16（T-0301 L-D6g 装饰音）：A3 让装饰音独立成列并排在主音前（同一 onset 按书写顺序；装饰音和弦连续且 `chord_id` 相同共用一列；`is_measure_start` 落在装饰音首列）；新增小符头 `notehead.text="grace:<千分比>"`、缩短符干、`grace_slash` 开放 kind 与 `LayoutRules.grace_note_scale=0.75`/`grace_note_spacing_spaces=1.2`（不套普通 1.5 space 最小宽）；`MinWidthModel` 计入小符头/斜杠包络；`SystemPainter` 按 token 缩放黑符头、按盒画斜线（`RenderRules.grace_slash_stroke_spaces`）；装饰音不猜时值（不画符尾/符杠、不画附点，临时记号仍按普通大小）。规则 1.12.0、引擎 0.15.0、渲染规则 1.2.0，契约/schema/MusicXML 未改；`GraceGlyphTest` 9 例、`RendererContractTest` +1、core:layout 175→184、ui 89→90、全仓 jvmTest 1358→1368 全绿；视觉新增 16-grace-notes（8 装饰音/20 事件），旧 15 张逐文件未变、16/16 0 px、基线 237→258 KB；iOS arm64 与 Android assembleDebug 通过。限制：装饰音类型（八分/十六分/符尾/斜杠可选）未进契约，0 tick 不猜；多声部装饰音统一排到主音前；装饰音临时记号不进缩放；系统上下留白未重算。见 docs/handoff/route-grace.md、ADR-054。 2026-12-16（T-0301 L-D6f 斜符杠）：A3 给符杠加入斜率（首末列符干外缘、`beam_slope_limit_spaces_per_space=0.5`、中间音约束整组平移、符干/主次符杠共线）；`Glyph.text="s:<千分比>"`（null 仍水平，兼容 L-D6b），`SystemPainter.drawBeam` 用粗线画斜带；规则 1.11.0、引擎 0.14.0，契约/schema/MusicXML 未改；`RhythmGlyphTest` 21→26、`RendererContractTest` +1、core:layout 170→175、ui 88→89、全仓 jvmTest 1358 全绿；视觉 12-rhythm/14-dots 重出（其余 13 张逐文件未变）、15/15 0 px、基线 235→237 KB；iOS/Android 编译通过。限制：符杠缺口、装饰音符干、系统上下留白未做。见 docs/handoff/route-beam-slope.md、ADR-053。 2026-12-16（T-0301 L-D6e 休止符时值字形）：A3 新增 `Rhythm.restValueOf`/`restOriginAboveMiddleSpaces`，`GlyphFactory` 的 `rest.text` 改为 whole/half/quarter/eighth/sixteenth/thirty_second/sixty_fourth，全小节休止由内部小节时长识别；`Smufl.rest` 映射 E4E3..E4E9，`SystemPainter.drawRest` 按 SMufl 原点落笔；规则 1.10.0、引擎 0.13.0，契约/MusicXML 未改；`RestGlyphTest` 10+3 例、全仓 jvmTest 1352 全绿、视觉 15/15 0 px（旧 14 张未变）、iOS/Android 编译通过；见 docs/handoff/route-rests.md、ADR-052。 2026-12-16（T-0301 L-D6d 附点）：契约 1.1.0 新增可选 `Event.dots`（0=无附点、1..N=印刷附点数、null=旧数据/未携带；MINOR，RFC-2026-004）；MusicXML 解析/导出保留 `<dot>` 个数与附点三连音（MusicXmlDotsTest 4 例）；A3 的 `Rhythm.dotsOf`（显式优先、null 按时值保守推断）、`GlyphFactory.emitAugmentationDots`（点只在符头/休止符右侧；线上音上移到上方间、复点按中心距、NONE 仍发）与 `MinWidthModel`（width5/右包络含 dotAdvance）落地；规则 1.9.0、引擎 0.12.0；DotGlyphTest 8 例、RendererContractTest +1；全仓 jvmTest 1339 全绿；视觉新增 14-dots（旧 13 张逐文件未变、14/14 0 px）；iOS arm64 与 Android assembleDebug 通过。限制：休止符时值字形仍未做、和弦第二度附点同 y 不错开、附点不进纵向避让/分页。见 docs/handoff/route-dots.md、ADR-051。 2026-12-16（T-0301 L-D6c 延音线/连音线弧）：A3 新增 `ArcModel.kt`；在引擎层收集全局音符锚点后追加开放 kind `tie`/`slur`（同 system 连符头，跨 system 画行尾/行首半弧与中间行弧）；弧用 glyph 盒 + `u/d:<左>:<右>` 千分比文本编码二次贝塞尔，渲染层 24 段折线；`LayoutRules` 1.7.0→1.8.0（tie/slur 拱高、端点偏移、最小跨度 4 字段）、`ENGINE_VERSION` 0.10.0→0.11.0、`RenderRules` 1.0.0→1.1.0（弧笔宽）；`ArcGlyphTest` 10 例 + RendererContractTest +1，core:layout 142→152、ui 83→84、全仓 jvmTest 1326 例全绿；视觉 13 例（07/08 回填弧、新增 13-slur-across-systems，13/13 0 px）；iOS arm64/Android assembleDebug 通过；实现 `4175e88`/测试 `6300a02`/视觉 `f160715`/CI `af9f71d`，A3/A7/A8 G0 通过。限制：弧不进纵向避让/分页、不做多弧错层、连音线按起点符干统一拱向、跨行中间行弧高线性过渡、行尾最后列起弧用 arc_min_span 略微越线；附点/休止符时值/装饰音符干/斜符杠仍未做。见 docs/handoff/route-arcs.md、ADR-050。2026-12-16（T-0301 L-D6b 节奏字形）：A3 新增 `RhythmModel.kt`（`duration_tick`→基本时值，附点向下取整；显式/符杠组/中线默认方向）与开放 kind `stem`/`flag`/`beam`；二分/全音符 `notehead.text="half"/"whole"`，`ui/SystemPainter` 用 Bravura 二分空心符头（全音符复用二分符头、无符干）；逐音符尾按杆端对齐（上符干墨迹向下、下符干向上，`Smufl.flag` 映射 E240..），有效 `beam_group_id`（≥2 列、全八分及更短）成组：主符杠全组、次层只覆盖需要的连续列（单列短桩）、组不跨行（`blockedBoundaries` 加入差分禁断）；符尾只扩右包络并进 `MinWidthModel`（成杠不逐音符尾，故不预留）；NONE 层级仍发节奏字形；LayoutRules 1.6.0→1.7.0（新增 stem/flag/beam 7 字段）、ENGINE_VERSION 0.9.0→0.10.0；`RhythmGlyphTest` 21 例 + RendererContractTest +2，core:layout 121→142、ui 81→83、全仓 jvmTest 1315 例全绿；视觉扩到 12 例（新增 12-rhythm），旧 11 张因新增符干按新规则重出并逐张查看、12/12 0 px；iOS arm64/Android assembleDebug 通过。限制：符杠只水平（无斜杠/缺口）、休止符仍只画四分、附点/连线弧/装饰音符干未做（附点需契约 PATCH）、高位置音+上符干可能超出系统上留白、同列多声部共用符干、节奏字形未进 VerticalAvoidance 障碍集合、真实导入谱逐页视觉未复核。见 docs/handoff/route-rhythm.md、ADR-049。2026-12-16（T-0301 L-D6a 临时记号）：A3 新增开放 kind `accidental`（四档层级含 NONE 都发射，text=契约 wire 值）；`GlyphFactory` 在符头左侧发字形（宽度 accidental_width_spaces、高度 accidental_height_spaces、与符头 gap，中心 y 同符头，和弦各音按自身 y）；`ui/Smufl` 映射 Bravura E260–E264、`SystemPainter` 无音乐字体时降级 ♯/♭/♮/𝄪/𝄫；`MinWidthModel` 新增实际左右包络、`SpacingModel` 间距下限取 max(对称半宽和, rightExtent[i]+leftExtent[i+1])（前无记号 + 后有记号时 2.28 space）；含任一临时记号的谱面首列统一多让 0.49 space 避开谱号盒；`accidental` 入 `blocksMarkers` 与把位号障碍；LayoutRules 1.5.0→1.6.0（新增 gap 0.10、height 2.4；宽度校验 >0）、ENGINE_VERSION 0.8.0→0.9.0；AccidentalGlyphTest 7 例 + MinWidth +1 + RendererContractTest +2，core:layout 113→121、ui 79→81、全仓 jvmTest 1292 例全绿；视觉扩到 11 例（新增 11-accidentals），旧 10 张逐文件未变、11/11 0 px（新基线已看图）；iOS arm64/Android assembleDebug 通过；G0 A3 abba1b8/ebc1437、A7 374df80、A0 86c6c5a 通过。限制：L-D6 只做了临时记号，符干/符尾/符杠/连线弧/附点未做（附点需契约 PATCH），同列和弦相邻二度记号共用 x 不错开，首列让白是全曲保守，真实导入谱逐页视觉未复核，通用 L-02 整 system 断言未加。见 docs/handoff/route-accidental.md、ADR-048。2026-12-16（T-0301 L-D8 纵向三区）：A3 新增 TabZone/TabVerticalZones（ABOVE_TAB/TAB/BELOW_TAB；圈号/pima 距弦线 0.30 倍字号、构造期校验）与 VerticalSpacing（按行所需 staff↔tab gap = 最低符头盒底 + 不同圈号数×字号 + 首线保留，只增不减）；GlyphFactory 左手圈号统一在 TAB 上方、同列同指号去重、pima 统一在 TAB 下方、品位数字仍居中；VerticalAvoidance 按区边界避让并按区记账（上方丢圈号不再连带下方 pima）；ScoreLayoutEngine 按行自适应 gap 并按实际 pitch 顺序分页；LayoutRules 1.4.0、ENGINE_VERSION 0.7.0、layout_id 加 gap 与 system y；VerticalZonesTest 8 + LayoutAvoidance/LedgerLine/ContractEdge 更新，core:layout 94→102、全仓 jvmTest 全绿，iOS arm64 / Android assembleDebug 编译通过；视觉基线十张重出后 10/10 0 px；限制：BELOW_TAB 只放一行 pima（多余按区丢弃）、同指号去重后圈号只挂首个事件、含低音+圈号的行可能少排一行、NONE 仍占 TAB 空间、position/L-D6 未动。见 docs/handoff/route-tab-zones.md、ADR-046。2026-12-16（T-0301 L-D9 把位号 + 物理把位口径）：A3 新增 PositionLabelPolicy/PositionLabelPlanner（物理把位 max(1,position) 判换把：0↔1 不算、全空弦列不算把位、曲首/换把/跨行行首标、同一把位不重复；1..19 大写罗马数字），GlyphFactory 发开放 kind "position"（x 中心 = event_x，y 在五线谱之上并避开重叠符头/加线，新规则 position_label_gap_spaces 0.40）、ui/SystemPainter.drawPosition；AnnotationLevel.showsPosition（FULL/PERFORMANCE/MINIMAL 有、NONE 无），MINIMAL 现为「弦线 + 把位号」；FretLabelPolicy 公式统一物理把位（raw-0 按弦音在 I 下补标品位，五首共 23 个）；LayoutRules 1.2.0→1.3.0、ENGINE_VERSION 0.5.0→0.6.0；PositionLabelTest 14 + FretLabelPolicyTest 6→7 + RendererContractTest +1，core:layout 79→94、ui 78→79、ios:app 179 全绿；视觉回归 10/10 0 px（十例无指法）；iOS release 模拟器 Sor/Lagrima 默认与 minimal/performance 截图。限制：极端高音（记谱 E6）把位号可能进入上一行 TAB 下方留白、不推挤相邻列、无专家标定。见 docs/handoff/route-position.md、ADR-045。 2026-12-16（N-20 前三覆盖 78.0%→95.1%）：A1 改 BeamFingeringSolver 候选与外层目标——①每个目标的最优叶与已选候选逐音相同时，沿该目标束找次优的不同完整路径补足候选（不再直接丢弃；五首/十段每首候选恢复 3 条，标签仍 least_effort/fewest_moves/classic_positions）；②CLASSIC_POSITIONS 目标在把位 ≤4 的免费区间之前加入食指锚定偏差（最低按弦品−把位），再比手指数、手指编号和、总代价；least_effort 与代价模型不变（top-1 不变）。ALGO_VERSION fingering-beam/1.0.0→1.1.0。route-metrics 五首：前三(音) 78.0→95.1%（giuliani 96.9、sor-b 97.7、sor-op60 96.9、adelita 92.9、lagrima 91.3；前三(曲) 0/5 未变）、top-1 72.1%（单声部 89.1/复音 63.1）、弦品 99.7%、H 0/0、换把 0.83；十段：前三(音) 75.4→94.3%、前三(曲) 5/10→6/10、top-1 68.9%（单声部 71.4/复音 68.3）、换把 0.67、H 0/0。两侧前三覆盖均过 ≥85% 门槛；换把频次（五首 0.83 vs ≤0.6）仍不达标。未覆盖 18 音（五首）几乎全是跨事件横按/和弦握把的静默按弦（如 lagrima n1-6-2 期望 3 弦 4 品指 3、sor-op60 n1-2-3 期望 3 弦 2 品指 3），仍待握把状态手型模型。新增 BeamFingeringSolverTest 3 例（食指锚定、横按优先于多一指、候选补满）；:core:fingering:jvmTest 210→213、:tools:score-lint:test 10 全绿；G0 A1/A8 通过；标注未改仍 pending_expert_review。见 docs/handoff/route-metrics.md §7.3。 2026-12-16（T-0203 连音种类 + T-0206 route-metrics --misses）：A1 让 FingeringSolverImpl 从起点事件的 LinearEvent.slur_kinds 取连音种类（缺失才退回 LEGATO）——击弦/勾弦同弦同把位、滑音两端 is_slide=true；新增 SlurKindTest 3 例、ContractTimelineFixture.timeline 支持 slurKinds。五首 route-metrics：H10/H11 4→0（H1–H5 也 0）、top-1 复音 61.8%→63.1%、换把/小节 0.86→0.83；十段集 H10/H11 3→0、复音 65.3%→68.3%、换把 0.79→0.67；前三覆盖仍 78.0%/75.4%。score-lint 新增 route-metrics --misses 列出 top-3 未覆盖的每个音：五首 81 音（仅手指不同 63、弦品不同 1、类型混合 17），典型为 Bm 横按/高把位食指落点；每首候选仍只有 2 条（CLASSIC_POSITIONS 与 LEAST_EFFORT 去重）。N-20 下一步仍是握把状态（跨事件静默按弦）手型模型；标注未改、仍 pending_expert_review。见 docs/handoff/route-metrics.md §7。 2026-12-16 00:10（T-0507 N-24 计时工具 + 测试包）：新增 tools/omr-corpus/n24_timing.py 汇总 N-24 记录 CSV——校验 3 位不同测试者×10 页、列出缺页/重复测试者/无效用时/未保存与「无法保存」行，算逐页三人中位数、总体中位数、最慢页，按 formal（≤180 s）/internal（≤360 s）给通过判定，退出码 0/1/2；测试包打在 dist/n24/（pages 10 张 PNG、truth 10 份、n24-record.csv、README、sha256，约 0.8 MB，dist 不入库）。用合成记录自测：30 行 10 页全过退出 0；B 缺行、重复测试者、负用时、未保存/无法保存均被列出且退出 1。docs/handoff/t0507-external-acceptance.md §1.2/§1.5/§1.6 同步更新（指向 dist/n24 与该工具）。本批未改 Kotlin；T-0507 仍 doing。 2026-12-15 23:58（T-0507 外部验收执行单）：T-0507 剩余四项均需外部资源——N-24 三人单页修正计时、Android 真机平板耗时、真实吉他扫描页逐音真值、homr 权重/训练数据对外分发法务确认。新增 docs/handoff/t0507-external-acceptance.md：列出每项样本、环境、流程、记录表、判据与回填方式（N-24 用 T-0008 清晰 10 页 429 音，均值 42.9、中位 40，逐页三人中位 ≤6 分钟内测 / ≤3 分钟正式，计时口径为校对页出现到保存成功；Android 用当前 debug APK 且不得触发 60 s 超时；真实吉他扫描页 2–3 页人工核对成 MusicXML 后由 compare.py 出指标；法务两问为训练数据传导风险与 App Store/TestFlight 的 AGPL 源码义务）。T-0601 鸿蒙真机流程沿用 harmony-compat.md §5。本批未改代码；T-0507 仍 doing。 2026-12-15 23:35（T-0303 采样率中途变化重建分析链）：AudioCaptureSession 与 TunerEngine 原先只在第一块 PCM 按 block.sampleRateHz 构造一次 AudioPipeline 与 GuitarAudioAnalyzer/PitchDetector；同一会话中途换到另一采样率时旧链仍按旧采样率解释新块（调音器旧检测器收到新采样率的 PcmWindow 会因 require 抛 IllegalArgumentException，练习采集把 48 kHz 的 440 Hz 读成约 403 Hz）。两个 onBlock 现在比对 pipeline.sampleRateHz 与当前块，不一致就重置并置空 pipeline/analyzer/pitchTracker（调音器同时清环形窗、hop 与 latestReading，core.reset），下一块按新采样率重建。新增 TunerEngineTest 2 例（48 kHz 整引擎检出 G3；48→44.1 kHz 切换后仍读 196 Hz/G3 ±5 音分）与 AudioCaptureSessionTest 1 例（44.1→48 kHz 后仍判 A4、分块采样率 48 kHz）；负向对照撤掉重建后两条切换用例失败。:ios:app:jvmTest 168→171、:core:audio:jvmTest 111 全绿；iOS arm64 编译与 Android assembleDebug 通过；iPad 仍锁屏未验真机。见 docs/handoff/tuner-metronome.md §8。 2026-12-15 23:25（T-0303 调音器 48 kHz 修复 + 真实录音回放）：用 Meta Open Sound 的 CC0 尼龙弦古典吉他 18 个空弦录音（六弦 × 3 动态层，48 kHz）回放 TunerEngine，发现并修复 PitchDetector 固定 4096 点 FFT 在 48 kHz × 90 ms（4320 样本）下被 length > FFT_SIZE 守卫判成无频谱支撑、TunerEngine 全部未检出的 bug；谐波校验改为取前 min(length,4096) 样本、YIN 仍用完整窗（44.1 kHz 基线不变）。新增核心/app 48 kHz 测试与 真实空弦回放测试（18/18 检出、18/18 选对弦、三层极差 ≤4.9 音分）。:core:audio:jvmTest 111、:ios:app:jvmTest 168 全绿；修复后的 Release 包已重新签名安装到 iPad（App installed），设备仍锁屏启动被拒，解锁后补真机读数。见 docs/handoff/tuner-metronome.md §7。 2026-12-15 22:35（T-0303 调音器第三版：古典吉他音孔）：用户要求把「拨一下琴弦」那块空白换成圆形古典吉他音孔、调音器做成圆的、六根弦穿过音孔。TunerPanel 删除横向指针条与 TunerMeter，右列改为 288dp 圆形 Canvas 音孔：径向渐变木面、罗塞塔花环（深棕/米色/橄榄绿虚线/金圈）、深色音孔；六根弦 1→6 从上到下横穿音孔（1–3 银白高音弦，4–6 铜色缠弦），当前弦按调音色加粗发光并同步 220ms 闪烁；音孔中心叠读数（第 N 弦/音名/准或偏低/偏高）或「拨一下琴弦/正在听/错误+重试」，深底亮色+阴影；左列竖排 1→6 与颜色/闪烁不变。iOS 模拟器 --tuner-demo -40/0/40 音孔截图（黄亮/暗两帧、纯绿不闪、红），Android 模拟器重装后点开调音器为竖排+音孔「拨一下琴弦/正在听」；iPad 已重新签名安装但随后锁屏，未能拉起音孔版（现有真机截图仍是第二版）。:ios:app:jvmTest 166 全绿，iOS 编译/Android assembleDebug 通过。见 docs/handoff/tuner-metronome.md §6.8。 收口（A4）：交付物「可运行安装包」已达成（iOS 真机签名安装 + Android APK 可运行），本卡范围全部落地；音孔版真机截图（设备锁屏）与真琴弦连续读数（需用户拨弦）为外部项，不阻塞交付。 2026-12-15 22:20（T-0303 调音器第二版修正，用户看完第一版反馈）：六弦从横排改为左列竖排，一弦最上、六弦最下，音名 E B G D A E；当前弦低=黄、高=红、越接近目标越往绿（5–50 音分线性过渡），±5 音分内纯绿并停止闪烁；未准/未稳定时 220 ms 透明度闪烁；黄底自动用深色字；当前弦指针同一渐变。新增 TUNER_STRING_ORDER 与 pure tuningColor/contrastingText、TunerColorTest 5 例（弦序、纯绿、±50 黄/红、趋绿单调、对比字色）。iOS 模拟器 --tuner-demo -40/40/0 验证黄（亮/暗两帧）/红/纯绿不闪；Android 模拟器重新装包点开调音器为竖排自动开麦；iPad 重新签名安装 --tuner-demo -40 与 --tuner 竖排自动开麦（未拨弦）。:ios:app:jvmTest 161→166，iOS 模拟器编译、Android assembleDebug 通过。见 docs/handoff/tuner-metronome.md §6.7。 2026-12-15 22:10（T-0303 调音器/节拍器改版）：按用户真机反馈——两者不再占整页；曲库「设置」左侧新增两个图标按钮（音叉/节拍器），看谱与演奏控制条也放同一对图标，点开是浮层卡片。调音器打开即自动收音，六弦 1–6 常驻、自动高亮当前弦（准了绿/未准橙），只留读数+±5 音分指针，删掉技术说明段；节拍器浮层含大号 BPM、拖动速度条、Tap、拍点、每小节/细分/重音，「开始」后浮层收起、图标变绿并在根部状态里跨曲库/看谱/演奏继续走拍，绿色图标可再打开改速/停止；顺手修复 Tap 测速的时钟 bug。iOS 模拟器覆盖 --tuner-demo -12/0、--metronome、--metronome-start（库页绿标）、--performance（演奏模式绿标）；Android Pixel Tablet 模拟器 adb 真实点击走通打开→开始→隐藏变绿→运行中改速 103 BPM→停止→看谱页继续运行→调音器打开（顺带停节拍器）→Tap 114 BPM；:ios:app:jvmTest 160→161、iOS 编译与 Android assembleDebug 通过；真 iPad（iPad Pro 12.9 第 5 代/iPadOS 27.2.1）已重新签名安装并验证 --tuner-demo/-12 浮层渲染、--tuner 自动开麦显示正在听+六弦（未拨弦，读数未验）。见 docs/handoff/tuner-metronome.md §6。 2026-12-15 21:55（T-0007 声学回环 + 听音自检）：新增 App 内声学回环自检——同一 AVAudioEngine 挂 AVAudioPlayerNode 与 sink，40 ms/1.8 kHz 点击、250 ms 环境校准定自适应阈值、5 次、两种口径（节点 lastRenderTime 映射起音→捕获、调用 play()→捕获），真机结果落 Documents/loopback-check.txt，听音自检页新增卡片（测完自动滚到结果）与 --loopback-check 调试参数；iOS 仅真机可用，Android/JVM 明确不可用。iPad 真机（iPad Pro 12.9 第 5 代，iPadOS 27.2.1）实测：5/5 次检出，节点映射中位 7.0 ms（逐次 7.02），play()→麦克风捕获中位 32.9 ms（30.7–34.1），阈值 7.1% 满幅；第二轮（加引擎延迟诊断）中位 29.7 ms、节点映射 6.98 ms、引擎报告输出呈现延迟 3.3 ms/输入 0.0 ms；对照采集→回调 7.8 ms。ADR-005 改已接受；T-0007 完成（蓝牙路由与真实琴弦复验仍待外部条件，不阻塞延迟表）。AcousticLoopbackTest +4，:ios:app:jvmTest 156→160，ios 模拟器编译与 Android assembleDebug 通过。见 docs/handoff/device-signing.md §11。 2026-12-15 21:35（T-0507 相册/相机导入 + 识别前检查）：识别导入扩到文件（图片/PDF）/相册/相机——common 新增 RecognitionSource + RecognitionPickResult（Picked/Cancelled/Unavailable/Failed，回调主线程）与 expect pickRecognitionSource，旧 pickRecognitionFile 三个 actual 一并迁移；iOS 文件走 UIDocumentPicker、相册走 PHPickerViewController（不需要相册权限；先要 public.jpeg 转码 HEIC，退回 public.image，后台读取回主线程）、相机走 UIImagePickerController + AVFoundation 权限（无相机/拒绝都返回 Unavailable，Info.plist 加 NSCameraUsageDescription）；Android 相册 API33+ ACTION_PICK_IMAGES/旧系统 GET_CONTENT（不需要存储权限）、相机 ACTION_IMAGE_CAPTURE 写入 MediaStore Pictures/GuitarScore（API29+ 无需权限，API<29 明确不可用，取消删空占位），AndroidHost 新增 pendingCapture 分支。识别流程拆成 inspectPickedPage（只解码+OmrPageQualityAnalyzer）与 recognizePickedFile(inspection=…)；手动导入停在新增 OmrUiState.QualityGate 的「识别前检查」页（左预览/右质量指标与警告/开始识别），确认后才跑模型，60 s 超时只计识别段；校对页与检查页共用 QualitySummary。Android 模拟器真实点击闭环：相册→照片选择器→检查页（无警告）→开始识别→64 音/0 错/16359 ms；相机→系统相机→检查页显示 3 条警告（锐度 39、谱线断裂 26%、无谱表）。iOS 模拟器（release）--import-source/--import-file/--import-album/--import-camera/--omr-demo --omr-preview 截图，--omr-preview-auto 自动继续到校对页 64 音/0 错/5404 ms，--omr-demo 回归 5135 ms；LaunchArgumentsTest +3，:ios:app:jvmTest 144，:android:androidApp:assembleDebug 与 :ios:app:compileKotlinIosArm64 通过。未验：iOS 模拟器无法注入点击（PHPicker 选图后的点击闭环未走）、真机拍照/HEIC 方向/EXIF 未处理、Android API<29 相册回退、质量阈值未在真实拍糊谱页标定。见 docs/handoff/omr-import.md。 2026-12-15 20:45（T-0303 调音器+节拍器+降噪调研）：按用户要求调研开源调音器/节拍器算法并落地——①降噪：AudioPipeline 已有直流阻断+55 Hz 二阶高通+自适应扩展器噪声门，PitchDetector 为概率 YIN（CMNDF+抛物线插值+频域谐波校验），iOS 采集用 AVAudioSession mode=measurement 关系统 AGC/降噪；本批把 Android 采集源改为 API29+ 优先 AudioSource.UNPROCESSED（失败回退 MIC），并新增「拨弦+直流 0.02+50Hz 交流声 0.06+白噪声 0.012 → NoiseSuppressor → PitchDetector」端到端测试：六空弦偏差 ≤5 音分、失谐 −30/−12/+20/+35 音分测量误差 ≤4 音分、纯噪声不误报。②调音器：TunerCore 90 ms 窗/60 ms hop、最近 5 帧中位数、跳变>250 音分清历史、±5 音分且连续 2 帧判准、自动选弦/锁定 6 根弦；TunerEngine+TunerScreen，入口曲库「练琴工具」。③节拍器：一小节循环 PCM（正拍 1 kHz/重音 1.5 kHz×1.5/细分更轻，采样级点击位置），iOS AVAudioPlayer numberOfLoops=-1、Android AudioTrack MODE_STATIC+setLoopPoints、JVM 静默；UI 20–300 BPM、2..12 拍/小节、四分/八分/三连/十六分、首拍重音、Tap 测速（间隔中位数）、按音频时钟高亮；新增 --tuner/--metronome/--metronome-start。测试 :ios:app:jvmTest 118→140（TunerTest 12、MetronomeTest 10）全过，iOS/Android 编译通过；release 模拟器截图 ios-tuner-2026-12-15.png、ios-metronome-2026-12-15.png、ios-metronome-running-2026-12-15.png（--metronome-start 自动开始，高亮第 2/4 拍，AVAudioPlayer 循环启动成功）。未验：模拟器无麦克风（真机读数未测）、Android 节拍器只编译、长时漂移/蓝牙/后台未测、50 Hz 陷波列 core/audio 后续（本批未动 core）。见 docs/handoff/tuner-metronome.md。 2026-12-15 20:30（T-0303 双页 + 长曲预算）：看谱屏新增双页对开——竖屏默认单页、横屏自动双页（根容器尺寸 width>height），工具栏「双页」按钮显式切换；页对 (0,1)(2,3)…，上一屏/下一屏按两页翻，最后一屏右页留白；播放/自动翻页按对开对齐页号；批注撤销/清除按当前可见页（AnnotationEditing.undoOnPages/clearPages）；新增 ReaderSpread 纯函数与 --spread/--single-page/--page 调试参数。修长曲求解预算：契约 400 ms 是单页硬预算，整曲一次求解使 32 小节以上打不开（2×16 小节 release 模拟器 401 ms 抛异常；JVM bench 128 小节仅 120 ms）→ ScoreDocumentBuilder 先按空指法预演排版数出页数、预算=页数×400 ms（ADR-029）。测试 :ios:app:jvmTest 108→118（ReaderSpreadTest 10）、Android assembleDebug 通过、G0 A4 通过；release 模拟器实测 64 小节 2 页（第 1–2/2 页）、128 小节 3 页（第 1–2/3 页、--page 2 第 3/3 页右页留白）、--single-page 第 2/3 页；截图 docs/handoff/assets/ios-reader-spread-*.png、ios-reader-single-page-*.png。限制：双页是整页缩放并排（0.64 倍）非 LayoutMode.SPREAD 重排，横屏自动未实拍（无 Simulator.app 无法旋转），debug 构建长曲仍超时。见 docs/handoff/reader-spread.md、ADR-029。 2026-12-15 20:10（T-0506 转谱界面）：转谱出口接进 App——PracticeController 记录本次练习的 OnsetEvent/PitchResult（@Volatile 列表，start 清空），新增 PracticeTranscription（配对→转谱→MusicXML→入库；score_id 改为检测内容哈希，避免每段录音都写成同一首 transcription）；练习报告页新增「转谱出口（单声部）」→「导出转谱到曲库」，显示小节/音符数与 needsReview 原因，新增曲目即时刷新曲库。PracticeTranscriptionTest +3（导出可回读、未检出音高不猜、起音距音高窗>0.25 s 不配对），:ios:app:jvmTest 108、iOS/Android 编译通过；模拟器 --practice 侧栏正常（无实时麦克风，报告/按钮未点）。见 docs/handoff/transcription-ui.md。 2026-12-15 20:00（T-0303 界面整理）：曲库页底部那三行（本机识别状态、关于与许可链接、匿名统计开关）全部移除，改为曲库顶部「设置」按钮 → 设置页（「关于与许可」入口 + 「匿名统计」卡片）；关于与许可页（apache 许可/Uses homr AGPL-3.0/权重 CC BY-SA 4.0/ONNX Runtime MIT/本机模型状态）变为设置的下一层，返回按钮改「返回设置」；Android 返回键链为 关于→设置→…；新增 `--settings`/`--about` 调试启动参数与 1 个解析用例。:ios:app:jvmTest 105（+1）、Android assembleDebug、模拟器三张截图（docs/handoff/assets/ios-library-settings-entry-2026-12-15.png、ios-settings-2026-12-15.png、ios-about-2026-12-15.png）；见 docs/handoff/telemetry.md、omr-homr-p3.md §4.4。 2026-12-15 19:55（T-0507 真机耗时）：iPad 真机实测 homr 识别（Release 签名包，iPad Pro 12.9 第5代 / iPad13,8 / M1 / iPadOS 27.2.1，4 线程）——清晰 OSMD p01 页（2203×949）4140 ms、64 音符 0 错 0 警；真实扫描 real-lagrima-p1（2480×3509）8097 ms、16 个 MEASURE_DURATION_MISMATCH（与模拟器一致）；ADR-011 真机性能关（iPad M1+ 单页 ≤120 s）已满足，App 60 s 超时余量约 7×。方法：OMR_TEST_PAGE 随包 + `devicectl device process launch --console ... -- --omr-demo`（已在跑的 App 须先 terminate，否则不重读启动参数）+ `devicectl device capture screenshot` 看校对页 elapsedMs；证据 docs/handoff/omr-device-timing.md、assets/device-ipad-omr-clear-p01-2026-12-15.png、assets/device-ipad-omr-real-scan-2026-12-15.png。T-0507 剩余：单页修正 ≤3 分钟（需真人三人中位数）、真实吉他扫描页逐音真值、Android 真机平板计时、权重/训练数据对外分发法务确认。 2026-12-15 晚（Mac 签名路径）：拿到 Team H2W6D9SVD3 与 Apple Development 证书后 ios/run_on_mac.sh 构建、包装、open 均通过，但 macOS Gatekeeper 提示「GuitarScore 仅供个人测试」需用户在系统设置→隐私与安全性→仍要打开 放行（docs/handoff/device-signing.md §8）。 2026-12-15 晚（真机签名进展）：找到 Xcode 默认里的 Personal Team H2W6D9SVD3 并写入 ~/.config/guitar-score/team_id，xcodebuild 自动生成 Apple Development 证书；GuitarScore Release 真机包已签名并安装到 iPad（UDID 2A9CF620-B744-51CE-B6E8-9AC5F1700109），首次启动被 iOS 以「profile has not been explicitly trusted」拦截，待用户在 iPad 上信任开发者证书后进入听音自检取 T-0007 数据（docs/handoff/device-signing.md §7）。 2026-12-15（T-0507 第 42 批）：符头连续位置只对取整边界附近（|continuous−position|≥0.35 半线距）的符头接受 ±1 位置匹配（HomrNote.continuousPosition / positionAmbiguous、HomrStaffPoint.findContinuousPositionInUnitSizes、HomrNoteheadAlignment.acceptsPosition 三处统一），GAPS 20 页 U 挂接 1692→1707、挂对 1650→1677、误挂 208→206、条件召回 86.5%→87.9%、总体召回 85.8%→87.2%（升 8 页/降 3 页/平 9 页）；阈值 0.25→1671、0.35→1677、0.45→1671；测试 :core:omr:jvmTest 245→248、G0 A6 通过。见 docs/handoff/omr-fingering.md §6.23、ADR-028。 2026-12-15（T-0507 第 41 批）：真实出版谱 138 页指法四通道候选抽样重跑并固化脚本 tools/omr-corpus/fingering_survey.py——圈号 1–4 268→266（−2：版面修复后两页大圆开始受直径线距≤2.8 校验）、圈内弦号 5–6 90→91、右手 p/i/m/a 1204→797（第 34 批紧邻字形过滤生效；抽查被删候选为 misterioso／a tempo／Fine／pp 等文字）、未圈 0–4 2858→3331（第 33 批字号门限 0.8）；检测中位 97.5／312.5／197.5 ms 每页。试过的两条同度改动（符头复用容差 1.5、同 onset 同音高不拆列）在 GAPS 上挂对 1650→1649／1643，已撤回。见 docs/handoff/omr-fingering.md §6.22。 2026-12-15（T-0507 第 40 批）：符头位置校正加 attention 偏移上限 8 线距（HomrNoteheadAlignment），禁止抓跨小节/跨系统符头，超限退回解码器坐标；GAPS 20 页 U 挂对 1536→1650（+114）、误挂 243→208、条件召回 80.5%→86.5%、附加精度 84.9%→88.1%，右手 R 挂对 67→68；测试 :core:omr:jvmTest 245、:tools:omr-corpus:test 19、:ios:app:jvmTest 103、Android assembleDebug 全绿（docs/handoff/omr-fingering.md §6.21、ADR-027）。 2026-12-15（T-0507 第 39 批）：GAPS 20 页未圈左手数字挂接改为在 (part, 小节, start) 组内按检测符头 x 拆音符列（只拆不并，容差为整页系统中位线距×0.75，L/S/R/U 共用）；挂对 1524→1536、误挂 267→243、条件召回 79.9%→80.5%、附加精度 83.1%→84.9%，右手 R 挂对 66→67；gaps_fingering.py 页面 glob 改为只收 gNN，避开 teaser 预览（docs/handoff/omr-fingering.md §6.20、ADR-026）。 2026-12-15 晚（T-0601 鸿蒙兼容层测试，代理环境）：Android 10/API 29 AOSP 模拟器跑通安装→冷启动→曲库→看谱→系统文件选择器→OMR 64 音/0 错→保存并再次打开；顺带修复 Android 误随包 fp16 segnet 的回归（识别时直接报 FLOAT16 的根因）；真华为设备仍缺，T-0601 阻塞，需一台打开 USB 调试的 HarmonyOS 2–4.x 真机（docs/handoff/harmony-compat.md）。 2026-12-15 晚（Mac 运行路径）：Xcode 有 `My Mac (Designed for iPad)` 目标，未签名 iphoneos 包构建成功；但 macOS 只启动带 Team 描述文件（且本机 Mac 已注册）的签名包——直接 open 报 incorrect executable format，按 Wrapper/WrappedBundle 结构 ad-hoc 签名后报 -10673；本机仍 0 个签名身份、Xcode 未登录 Apple ID。新增 `ios/run_on_mac.sh`（登录后自动构建/包装/open，成功路径待实跑）；iPad 模拟器可看界面/抓图但无麦克风；T-0007 正式数据仍待 iPad（docs/handoff/device-signing.md §6）。 2026-12-15 晚（安卓踏板/埋点）：安卓演奏模式已接踏板/外接键盘（`AndroidPedalBridge`：`KeyEvent.keyCode`→USB HID usage，`MainActivity.dispatchKeyEvent` 仅在演奏会话注册时消费、忽略长按重复），Pixel Tablet 模拟器实测 PageDown 前进一行并暂停、触屏后首击与锁定防误触时仍有效（根部 focusRequester+focusable+onPreviewKeyEvent 修掉 Compose 吞首个导航键 DOWN 的问题，Activity.dispatchKeyEvent 兜底）、无会话时按键交回系统；安卓埋点落盘复核（`files/Telemetry/events.jsonl`，31 行含 score_open/fingering_solve）；鸿蒙踏板仍未接（docs/handoff/android-shell.md、performance-shell.md、telemetry.md）。 2026-12-15 安卓校准模式复核：Pixel Tablet 模拟器（-allow-host-audio）实测「校准」→「开始听音」→ RECORD_AUDIO 系统弹窗 →「听音中」显示 Android AudioRecord 与结构延迟 31.6 ms →「结束并查看报告」，无崩溃；未喂真实琴声，真机输入输出与判定仍未测（docs/handoff/android-shell.md、docs/handoff/assets/android-calibration-mode.png、android-calibration-report.png）。2026-12-15 晚（真机准备）：Xcode 签名工程（ios/xcode/GuitarScore.xcodeproj）与 sign_and_install.sh 就绪，xcodebuild 未签名真机构建通过；iOS 采集加实测埋点（when.hostTime→回调），听音自检页显示「实测采集→回调」；T-0007 取数与真机签名安装待 iPad 连接和 Xcode 登录 Apple ID（docs/handoff/device-signing.md）。平台矩阵 iPad 首发 + 安卓 + 鸿蒙 NEXT，技术栈 KMP+CMP，许可证 Apache-2.0；按作者 2026-12-14 新版《详细方案 v1.3》《开发手册 v1.2》对齐后共 41 张卡（删除 T-0507B，Tab 不识别不采用，六线谱只由算法生成）：完成 37 张、进行中 2 张（T-0303 客户端外壳、T-0507 识别通道）、待开工 1 张（T-0007 真机音频延迟）、阻塞 1 张（T-0601 鸿蒙兼容层测试）。W0 收口 7/8：黄金集五首通过 A0 验收（专家复核为外部依赖），ADR-011 裁决 OMR 路线，唯一待真机的是 T-0007；T-0008 的 20 页准确率初值已交付（10 页清晰 + 10 页真实老扫描）。T-0507 已落 13 批：版面切分、视图合成、oemer 输入预处理；会话注入与重叠窗口合并；连通域与符头归属；小节划分与音高换算；去倾斜与取消/超时；符头空心/实心、符干配对与时值；GSVM RBF-SVC 符号分类（4 个真实模型 256 例与 sklearn 一致）；休止符两阶段分类；附点与全/二分休止符；调号与临时记号落位；临时记号作用域；整页管线 OmrPageRecognizer；真实 ONNX 端到端（JVM 适配器 OnnxRuntimeOmrSession，与 Python onnxruntime 参考逐值一致；lagrima-p1 1240x1754 用时 114156 ms、4 个五线谱系统、75 个音符候选（74 个定位）、20 小节；sor-op60-real 用时 107587 ms、3 个五线谱系统、147 个音符候选（141 个定位）、21 小节、休止符 3 个）。真实页质量缺口已记录：sor 谱号被判成 F_CLEF（应为 G 谱号低八度）、微小连通域被当成符头（147 个候选里含大量 1-3 像素碎片）、时值大量 UNKNOWN、lagrima 未识别出谱号；尚未建 20 页准确率集。按新路线：TAB 识别已从任务卡删除，core/omr 的 TAB 识别与交叉校验代码已移除；T-0507 第 14 批已落圈号指法识别第一版（OmrFingeringDetector：环状连通域 + 空洞内数字模板，接入 OmrPageRecognizer 可选指纹，合成 4 测试通过；真实 4 页 0 候选仅证明不误报）；剩余范围含平台适配器仅 JVM（iOS/Android 未接）、三关未满足。其余：W5 听音链路收官；导入→指法→排版→播放/光标、演奏模式、手写批注与指法编辑已端到端跑通；T-0508 校准集成已落地（PracticeSession + 校准模式侧栏 + 合成测试集端到端：检出 10/10、正确音误报 0/12、起音→判定最大 0.1124 s、均值 0.1064 s；缺口：真机录音与 T-0007 声学延迟未测、10 分钟真实音频未跑、鸿蒙无校准模式；安卓校准模式 2026-12-15 已在 Pixel Tablet 模拟器复核通过（权限弹窗→听音中/Android AudioRecord/结构延迟 31.6 ms→结束并查看报告，未喂真实琴声，见 docs/handoff/android-shell.md））；CI 骨架收口（ADR-010）。见 docs/handoff/omr-onnx.md、docs/handoff/route-alignment.md、docs/handoff/calibration-integration.md。T-0602 最小可用崩溃与关键埋点已落地（六事件埋点表、500 条本地队列、可关开关、崩溃符号 exception/unclean_exit、指标聚合），模拟器实测落盘；剩余网络传输未接与安卓/鸿蒙外壳复用。T-0603 试用包与回滚演练已落地（模拟器 release zip + 真机 arm64 未签名 IPA；manifest 记录提交/双包 sha256/架构/平台/无非系统动态库/未签名；clean 树 6a70277 打包，模拟器实际演练 基线179bd5a→候选6a70277→回滚基线 三步二进制哈希一致且进程存活；试用组织与签名路径见 docs/handoff/trial.md）。未完成的外部依赖：本机无 Apple 开发者证书，真机 IPA 未签名、未做 Xcode 工程/TestFlight 归档，免费证书路径需 Sideloadly/AltStore 重签；真实试用者招募未开始。 2026-12-15 晚 iOS P3 闭环：iOS ONNX Runtime 1.20.0 cinterop 适配器与 homr 模型随包构建；App 内新增「识别导入」（图片/PDF、PDF 页翻页、后台进度/60 秒超时/取消）、校对页（原图 bbox 双向定位、乐理问题列表、SLUR_PITCH_SAME 转延音线、确认保留、未处理 ERROR 阻止保存）、保存到曲库并打开、关于与许可页。模拟器实测清晰 2203x949 页 6.6 s、真实扫描页 15.6 s；:core:omr:jvmTest、:ios:app:jvmTest、:tools:omr-corpus:test 全绿，iosArm64 框架链接通过。2026-12-15 安卓 P3 闭环：ONNX Runtime Android 1.20.0（Java 绑定）+ AndroidHomrOnnxSession + 6 个 homr 模型随包；Pixel Tablet（Android 16/API 36）实测清晰 PNG 9.256 s、64 音、0 个乐理问题并成功保存曲库（mx-ad9c3d692f6e345a58f284a5a79c824f.musicxml）；84 页 PDF 第 1/84 页判封面无谱，第 9 页 19.498 s、5 个 MEASURE_DURATION_MISMATCH（与 iOS 一致）。首次失败两点已修：6 模型一次读入堆导致 decoder 处 OOM → 逐个读资产建会话；默认 Java 堆 192 MB 在 transformer 解码 OOM → Manifest largeHeap。Android 平台适配已接。剩余：真机、鸿蒙、识别准确率/三关、逐音音高/时值编辑、iOS 真机签名。详见 docs/handoff/android-shell.md、omr-homr-p3.md §4。 2026-12-15 安卓首版（T-0303/T-0507）：AGP 9.1.1 + Android-KMP 目标，共享 :ui 渲染层与 :ios:app 外壳出 Android 产物，:android:androidApp 打包 debug APK；Pixel Tablet 模拟器验证曲库、整页看谱、MusicXML 导入、听音自检 Android AudioRecord、系统返回键回曲库；ONNX Runtime Android 1.20.0 + 6 个 homr 模型随包，图像 9.256 s/64 音/0 问题、84 页 PDF 第 9 页 19.498 s/5 错误，保存曲库成功（详见 docs/handoff/android-shell.md）。 2026-12-15 19:46（T-0007 真机复测）：iOS 采集从 installTapOnBus 换成 inputNode→AVAudioSinkNode（tap 文档 bufferSize 只支持 100–400 ms，真机请求 512 帧实际 4800 帧=100 ms）；真机每块 256 帧（6817 块）、采集→回调平均 7.8 ms（7.7–7.9）、丢样本 0，N-14 采集 20 ms 预算达标；自检页把「内部重分块 512」与「平台回调块（实测）」分开显示；本轮环境安静未拨弦，真实琴声复验、声学回环/回放/蓝牙仍待测，T-0007 仍 doing（docs/handoff/device-signing.md §10）。 2026-12-16（F-02 旋律优先初版，部分对齐）：A1 新增 MelodyLine.kt（MelodyLinePlanner：声部顺序/每事件最高音/退化不确定、乐句内前后向 DP 候选集合与首选档、4b 破坏分），FingeringProblem.FingeringNote 带 voiceIndex/staffIndex；BeamFingeringSolver 把旋律 4b 破坏分×权重 0.005 计入契约 melody（和声侧自由枚举），useVoiceContext 默认关闭；FingeringDiagnostics 新增旋律来源/不确定/放宽步/破坏分，声部角色不再全 unknown（五首 276/50/43/0）；ALGO_VERSION fingering-beam/1.3.0→1.4.0。A8 route-metrics 新增 --no-melody-first/--melody-weight/--voice-context 开关，诊断行追加旋律来源/不确定/放宽步/破坏分。实测五首 top-1 72.4%（单 89.1/复音 63.5）、弦品 99.7%、前三 96.7%、换把 0.49、旋律换弦 8.37/10（基线 72.1/99.5/96.7/0.50/8.41）；十段与基线逐项一致；硬优先与声部语境默认未启（对照见 route-melody.md §3）。测试 :core:fingering:jvmTest 251→265、:tools:score-lint:test 12、:ios:app:jvmTest 171、:ui:jvmTest 77 全绿。见 docs/handoff/route-melody.md、ADR-034。 2026-12-16（F-05 候选）：A1 候选组装先保留三个目标的代表，再从三目标束的最终叶按总代价升序补不同解，最终按总代价重排 rank（label 仍记来源目标）；rank 1 是推荐、不是正确性判断；物理上只有 1–2 个不同解时如实输出、不 padding，编辑面板显示实际条数与「推荐非正确」。ALGO_VERSION fingering-beam/1.4.0→1.5.0。测试 :core:fingering:jvmTest 267、:ui:jvmTest 78、:ios:app:jvmTest 171、:tools:score-lint:test 12 全绿；route-metrics 五首/十段逐项不变（72.4/99.7/96.7/0.49，68.0/91.8/95.1/0.46，H 0/0）；iOS/Android 编译通过。见 docs/handoff/route-candidates.md、ADR-036。 2026-12-16（F-04 束宽自动加宽，机制可选）：A1 给 BeamFingeringSolver 增加 useAdaptiveBeamWidth（默认关），诊断报告 beamExhausted 时按 64→128→256 重跑；判定只看结构诊断、不看耗时，多次尝试共享同一 timeBudgetMs。FingeringDiagnostics 新增 beamWidthInitial/beamWidthsTried，beamWidth 改记最终宽度、截断步只记最终尝试；FingeringSolverSettings 透传；ALGO_VERSION fingering-beam/1.5.0→1.6.0。A8 route-metrics 新增 --beam-width/--adaptive-beam/--adaptive-beam-max，诊断行显示“64→128（加宽 N 次）”。合成用例证明束宽 1 的假无解可经 1→2→…→64 恢复；真实语料 --beam-width 8 --adaptive-beam 五首/十段全部加宽，指标逐项不变（五首 72.4/99.7/96.7/0.49，十段 68.0/91.8/95.1/0.46，H 0/0），默认 64 无截断、不会触发加宽。测试 :core:fingering:jvmTest 267→269、:tools:score-lint:test 12→13。限制：初始 8 未采用（F-09 仍冻结 64），“全部路径代价高于阈值”触发未实现（改用束宽耗尽），默认关闭、App/UI 未使用，F-04 记部分对齐；见 docs/handoff/route-beam-widening.md、ADR-037。 2026-12-16（H-15 揉弦不得空弦，引擎侧）：FingeringNote 新增 vibrato 旗标（默认 false），FingeringSolverImpl 从 LinearEvent.source_event.techniques.vibrato 带入；BeamFingeringSolver 与 MelodyLinePlanner 的候选生成都过滤品位 0，过滤后无候选按物理无解报告、不退回空弦；旋律首选档也同步过滤。新增 VibratoConstraintTest 4 例（含纯延音终点揉弦回填源音），:core:fingering:jvmTest 269→273 全绿；route-metrics 五首/十段逐项不变（语料无 vibrato）。契约、ALGO_VERSION、诊断结构未改。限制：MusicXML parser 尚未把 <wavy-line> 写入 vibrato（仅泛音），真实导入暂不触发；H-16 泛音与 §6.4 空弦软权重仍后续。见 docs/handoff/route-vibrato.md。 2026-12-16（H-15 MusicXML 入口）：A2 让 MusicXmlImporter 从 <ornaments><wavy-line> 读取揉弦——无 trill-mark 的 wavy-line 按跨度写 Event.techniques.vibrato，同音 trill-mark 按颤音不写；和弦只标承载音符，0.0/0.0 表示 MusicXML 未携带 depth/rate；MusicXmlExporter 按 (part,voice) 连续段在首末音重建 wavy-line start/stop；新增 MusicXmlVibratoTest 7 例，:core:musicxml:jvmTest 60→67、全仓 jvmTest 1186 全绿，iOS arm64 与 Android compileAndroidMain 通过；route-metrics 五首/十段逐项不变（72.4/99.7/96.7/0.49，68.0/91.8/95.1/0.46，H 0/0）；G0 A2 通过。trill 导出仍不带 wavy-line type、depth/rate 非零值不保留；见 docs/handoff/route-vibrato.md、ADR-038。 2026-12-16（T-0301 标注层级平台接入 / 路线 L-D5）：产品默认切到 PERFORMANCE——ScoreDocumentBuilder.build/buildEditHost/rebuildDocument 增 annotation 参数（DEFAULT_ANNOTATION_LEVEL=PERFORMANCE，引擎默认仍 FULL），ScoreEditHost.setAnnotationLevel 用同一份指法重排整页+演奏模式（播放表/行时间/音符数不变），改指法与 reSolveAll 沿用层级；App 偏好 ScoreAnnotationSettings（iOS NSUserDefaults / Android SharedPreferences / JVM 内存，未设置或未知值退回 PERFORMANCE）、设置页四档卡片、看谱工具栏「标注·X」循环切换、编辑模式强制 FULL、启动参数 --annotation-level；新增 ScoreAnnotationPreferenceTest 8 例，:ios:app:jvmTest 171→179 全绿，iOS arm64 与 Android assembleDebug 通过；release 模拟器四档/设置页/NSUserDefaults 读取截图（assets/ios-annotation-*-2026-12-16.png）。限制：把位号 L-D9 未落导致 PERFORMANCE 无把位可推导、NONE 不重排页、iOS 点击切换与 Android 点击未验。见 docs/handoff/route-annotation.md §7、ADR-044 补记。2026-12-16（T-0301 L-D2 最小宽度）：A3 新增 MinWidthModel（width5=符头宽+临时记号宽（按 accidental_display 预留，L-D6 才发射字形）+与加线宽 1.7 取大；widthT=max(品位数字位数×0.62、圈号字高 1.3、pima 字高×0.8)，按 L-D8 三区取 max 而非求和；minWidth=max(width5,widthT,minimum_event_width_spaces=1.5)）；SpacingModel.gaps 取 max(最小间距+弹性项, (minWidth[i]+minWidth[i+1])/2)，最后一项仍为最小间距；GlyphFactory pima 宽改用 LayoutRules.pima_width_font_heights；LayoutRules 1.5.0（新增 minimum_event_width_spaces=1.5、accidental_width_spaces=1.0、pima_width_font_heights=0.8）、ENGINE_VERSION 0.8.0、layout_id 加间距/宽度字段；MinWidthTest 11 例，core:layout 102→113、全仓 jvmTest 全绿，iOS arm64 / Android assembleDebug 编译通过；视觉回归 10/10 0 px（基线未重出）；G0 A3 通过（89d5571 / 16a7aeb）。限制：附点（契约无字段）、符干/符尾/符杠/装饰音（L-D6）未做，临时记号按对称包络预留；默认 2.0 space 仍主导常规谱面，相邻两列均带临时记号时宽度和 2.18 才接管；widthT 字符宽为估算。见 docs/handoff/route-min-width.md、ADR-047。
>
> 更新：2026-12-16 · 逐卡明细见 [docs/PROGRESS.md](docs/PROGRESS.md)
<!-- PROGRESS:END -->

进度只维护一处输入：[`agents/status.yaml`](agents/status.yaml)。改完 `python3 bin/progress.py`，README 这块和 `docs/PROGRESS.md` 一起刷新（推送前会自动刷一次并提交）。

---

## 文档

五份定稿各管一段：方案回答「做什么、为什么这么做、做到什么标准」；可行性与两条技术路线回答「怎么走、难在哪」；开发手册回答「谁在什么时候改哪个目录、怎么合」。

| 文档 | 在线 | 原件 | 什么时候读 |
|---|---|---|---|
| 详细方案（定稿版）v1.3 | [PDF](docs/spec/古典吉他智能谱务系统-详细方案%28定稿版%29-v1.3.pdf) | [docx](docs/spec/古典吉他智能谱务系统-详细方案%28定稿版%29-v1.3.docx) | 技术结论、数据模型、算法、验收指标的唯一来源 |
| 技术路线与可行性论证 v1.3 | [PDF](docs/spec/古典吉他智能谱务系统-技术路线与可行性论证-v1.3.pdf) | [pptx](docs/spec/古典吉他智能谱务系统-技术路线与可行性论证-v1.3.pptx) | 对外讲清楚做什么、怎么走、分几步（23 页） |
| 开发手册 v1.2 | [PDF](docs/spec/古典吉他智能谱务系统-开发手册-v1.2.pdf) | [docx](docs/spec/古典吉他智能谱务系统-开发手册-v1.2.docx) | 开工施工图：冻结项、契约、分工、边界、合并、门禁、41 张卡 |
| 五线谱转六线谱技术路线 v1.0 | [PDF](docs/spec/古典吉他智能谱务系统-五线谱转六线谱技术路线-v1.0.pdf) | [docx](docs/spec/古典吉他智能谱务系统-五线谱转六线谱技术路线-v1.0.docx) | 指法算法规格：手型搜索、硬约束 H-01..H-32、代价与回归集 |
| 双谱表排版技术路线 v1.0 | [PDF](docs/spec/古典吉他智能谱务系统-双谱表排版技术路线-v1.0.pdf) | [docx](docs/spec/古典吉他智能谱务系统-双谱表排版技术路线-v1.0.docx) | 双谱表统一横坐标、标注四档、按 system 取子集、坐标同步 |

按读者分流的摘要页（都在网页里能直接看，不用下载）：

- [产品：是什么、给谁、做到什么算成](docs/product.md) —— 三大功能、能力分级、发版门槛矩阵
- [技术：路线、架构与选型](docs/architecture.md) —— 数据流、七层、算法要点、性能预算、技术选型与待验证项
- [计划：阶段、波次、41 张卡与风险](docs/plan.md) —— 七阶段、七波次、41 张卡全表、10 条风险与降级
- [协作：分工、边界、契约、门禁](docs/process.md) —— 九角色、目录所有权、九个核心接口、五道门
- [进度：逐卡状态](docs/PROGRESS.md) —— 每个波次每张卡现在到哪了
- [决策记录 ADR](docs/adr/README.md) —— 开工前必须落定的选型与冻结项
- [依赖与许可登记表](docs/deps.md) —— 哪个库能直接搬、哪个别碰，以及模型权重能不能进 App

冲突时的裁决顺序固定：**验收断言与契约签名 > 方案正文的技术结论 > 手册的作业规则 > 代码注释与提交信息**。能跑出红绿的，永远压过形容词。

---

## 目录结构就是边界

```
contracts/    契约（IDL + schema + 错误码）        只 A0 写，CI 哈希锁
core/         纯逻辑，零平台依赖                    A1/A2/A3/A5 分区写
core-test/    黄金集与回归                          只 A7 写
android/      安卓端                                  只 A4 写
ios/          iPad / iOS 端（首发）                    只 A4 写
ohos/         鸿蒙 NEXT 端（ArkTS 壳 + Kotlin/Native）  只 A4 写
rules/        版本化知识库（YAML + Schema）         A0 定稿、A2 维护
tools/        score-lint / golden-build / lint-deps A8
docs/spec/    三份定稿（pdf + 原件）                —
docs/adr/     决策记录                              A0
docs/handoff/ 交接单归档                            A7
agents/       角色包（生成物）+ roster/cards/status  A0
_ci/          G0 提交门与写权边界检查                A0/A8
bin/          派卡之外的运维脚本（同步、进度）        A8
```

## 本地跑起来

```bash
cd guitar-score

python3 agents/gen.py --check      # 角色包与 roster.yaml 是否一致（CI 用）
python3 agents/dispatch.py --list  # 看 41 张卡按波次的分布
python3 agents/dispatch.py T-0104  # 给一张卡开独立工作位（git worktree）

ROLE=A1 bash _ci/g0.sh             # 提交前跑 G0：边界、契约快照、提交信息、平台依赖
python3 bin/progress.py            # 刷新进度页
bin/sync.sh --status               # 与 Gitee 差几个提交
```

一切只用标准库和 git，不需要装任何依赖。每次提交后的钩子会在后台自动推送 Gitee（失败只写 `.git/gitee-sync.log`，不阻塞提交）；同步与回溯说明见 [看谱软件-Gitee同步说明](https://gitee.com/pcmsc/guitar-score)。

## 许可与合规

**Apache License 2.0**（见 [LICENSE](LICENSE)，2026-12-14 定稿）。

**必须说清的一件事**：Apache-2.0 强制要求保留版权声明、许可证与 NOTICE——「不许改我的版权信息」这条它已经替你写死了。但它同样**允许**别人拿去闭源、拿去卖。这不是疏漏，是「开放协议」的固有含义：能禁止商用的只有非商业许可，而一旦采用就不再是开源项目。我们的判断是——本项目免费分发，转售没有实际空间，不值得为它牺牲自由度。**协议随时可改**：真被卡住当场换，一天就能走完 RFC-2 流程。

**识别引擎已定为 homr（ADR-030），仓库因此是混合许可**：主体（含 `LICENSE`）仍是 Apache-2.0；从 homr 拷贝、翻译或改写的文件（集中在 `core/omr/.../homr/`）继续按 **AGPL-3.0-or-later + homr app permission** 发布，随仓库提供对应源码；随包的 6 个官方 ONNX 权重按 **CC BY-SA 4.0** 使用并署名。App 的「关于与许可」页与 [LICENSE-HOMR.md](core/omr/LICENSE-HOMR.md) 是许可声明的权威位置；对外分发前还要过训练数据条款与 App Store / TestFlight 的源码提供方式两道法务确认（T-0507 外部项）。

为什么换：2026-12-14 的 P0 同台评测里，homr 1.0.0 在修正后的清晰印刷谱 10 页音符级 F1 1.000、小节级 1.000，退化老教材 10 页 F1 0.995，20 页合计 **F1 0.998**、小节级 **0.993**；原 Kotlin 简化后处理同图基线只有 **F1 0.018**。oemer 的教训也保留在案：端到端 125 秒/页、`unet_big` 权重训练数据来自 CVC-MUSCIMA（非商用仅研究）、输出钢琴大谱表。oemer 现在只作参照实现，见 [ADR-030](docs/adr/README.md)。

**Audiveris 已经出局，原因不在许可证，在 iPad。** 它本体是 Java + JavaFX，安卓能跑（ART 执行 Java 字节码，剥掉 JavaFX 走 headless），但 **iPad 上没有 JVM，这条路在 iOS 上是死的**。iPad 是首发平台，所以 Java 系引擎一个都进不来——这是 App Store 规则加上没有 JIT 决定的，不是选型偏好。

| 引擎 | 许可 | iPad | 安卓 | 鸿蒙 | 拍照谱 | 结论 |
|---|---|---|---|---|---|---|
| **homr 1.0.0** | 代码 AGPL-3.0 附 app permission / 权重 CC BY-SA 4.0 | ✅ ONNX Runtime + Kotlin 移植 | ✅ ONNX Runtime | ⬜ 未验（v1 走兼容层，T-0601） | 强 | **已采用（ADR-030）** |
| oemer | 代码 MIT / **权重受限** | ✅ onnxruntime + CoreML | ✅ onnxruntime | ✅ `@ohos/onnxruntime` | 专为拍照设计 | 参照实现（125 s/页） |
| Audiveris | AGPL-3.0 | ❌ 无 JVM | ✅ | ❌ | 印刷谱好、拍照差 | 出局 |
| 商业 OMR SDK | 付费 | 少数支持 | 一般 | 一般 | 强 | 兜底 |

**代价说清楚**：homr 的完整管线按原实现移植为 Kotlin，派生文件此后按 AGPL-3.0 + app permission 走；6 个 ONNX 权重随包（CC BY-SA 4.0，不修改），训练数据许可与分发渠道在对外发布前要请法务确认。详见 [homr 许可核查](docs/handoff/omr-homr-license.md)。

另外五条与许可证绑定的规矩：

- 内置曲库只收公有领域作品（1929 年前出版，或作者逝世逾 70 年，逐曲核对）；扫描件强制本地处理，不做云端乐谱共享。
- 引入任何第三方依赖，必须先查 [依赖与许可登记表](docs/deps.md) 并登记许可证、版本与来源——这是 G0 提交门的第 8 条红线。**绝大多数常用开源库（MIT / BSD / Apache）可以直接复制进来用**，被限制的只有 GPL / AGPL 那一小撮（homr 已按 ADR-030 单独落成许可例外，见 [LICENSE-HOMR.md](core/omr/LICENSE-HOMR.md)）。
- **借鉴 ≠ 复制**。读别人的代码、学它的算法、照论文或公开规格自己实现，**不需要任何许可**，法律上完全自由；只有把对方的代码行搬进本仓库，才需要看许可证。所以选 Apache-2.0 不会限制我们「借鉴」。
- **模型权重有自己的许可证**，「免费下载」不等于「可以打包分发」或「可以商用」。优先选 Apache-2.0 / MIT 的权重；AGPL 系（如 YOLO）与非商业许可系（部分扩散模型、若干 LLM）一律按 ADR-003 的边界规则处理，或直接不用；homr 权重是 CC BY-SA 4.0，按 ADR-030 署名并同样许可共享修改版。每个权重与依赖同等对待：登记来源、版本、许可证。
- 对外文案不把「自动识别」写成「无需校对」；降级必须在界面上明示。
