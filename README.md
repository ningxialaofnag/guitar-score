# 古典吉他智能谱务系统

**让古典吉他手手上的谱，看得清、拿得来、弹得对。**

一份乐谱从「发黄模糊的一张纸」到「弹对的那一遍」，中间只有三件事：**看谱**、**识谱与制谱**、**实时校准**。这个项目把这三件事做成一条链，共用同一份标准乐谱数据。

| 项 | 现状 |
|---|---|
| 阶段 | 任务卡 41 张：完成 39、进行中 2（T-0507、T-0601）、阻塞 0 |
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
| 许可证 | **主体 Apache-2.0**；homr 派生文件 **AGPL-3.0 + app permission**；权重 **CC BY-SA 4.0** | ✅ 已接受（ADR-003 / ADR-030）。AGPL-3.0 + app permission 与 CC BY-SA 4.0 条款即许可；About/许可页署名、LICENSE-HOMR.md 与 AGPL 全文随仓库/应用包，按条款执行即合规 |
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
**总进度 39 / 41 张卡（95%）**　当前波次 **W6**　进行中 2 张

| 波次 | 周次 | 卡数 | 完成 | 进行中 | 进度 |
|---|---|---|---|---|---|
| W0 | 0–4 | 8 | 8 | 0 | `██████████` 100% |
| W1 | 4–9 | 5 | 5 | 0 | `██████████` 100% |
| W2 | 9–14 | 7 | 7 | 0 | `██████████` 100% |
| W3 | 14–18 | 6 | 6 | 0 | `██████████` 100% |
| W4 | 18–22 | 4 | 4 | 0 | `██████████` 100% |
| W5 | 22–28 | 6 | 6 | 0 | `██████████` 100% |
| **W6** | 28–32 | 4 | 3 | 1 | `████████░░` 75% |
| W4–W6 | 18–32 | 1 | 0 | 1 | `░░░░░░░░░░` 0% |
| **合计** | 0–32 | **41** | **39** | **2** | `██████████` 95% |

> 2026-12-16（T-0301 L-D6c 补记二 多弧错层）：`ArcModel` 新增 `ArcDraft`/`staggerArcDrafts`/`stackLiftNeeded`——同一 system 内同侧（同为上拱或同为下拱）、横向相交的 `tie`/`slur` 弧按跨度从短到长处理，后来（通常更长）的弧只增大拱高，在 17 个内部采样点（跳过任一弧两端 5%）上向拱向让出净空；端点 `fromY/toY` 不变，仍贴符头；异侧/不相交/纵向已分开的弧不参与；嵌套短先放、长在外。新增 `LayoutRules.arc_stack_gap_spaces=0.35`、`arc_stack_max_shift_spaces=4.0`（进 `layout_id`），规则 1.17.0→1.18.0（演奏预设同步 1.18.0-space2.88mm）、`ENGINE_VERSION` 0.28.0→0.29.0；契约/schema/MusicXML/`RenderRules` 未改。`ArcStackTest` 4 例（同端点弧错层且端点贴符头、嵌套长外短内、不同音高延音不抬升、负参数校验），`:core:layout:jvmTest` 265→269、全仓 `jvmTest` 1466→1470 全绿；视觉新增 29-arc-stack（2 小节/8 事件/54 字形/4 条 slur：嵌套 2 + 同端点 2），旧 28 张逐文件未变、29/29 0 px、基线 28→29 张 629466→646926 字节（约 631 KB）；iOS arm64、ui arm64、ios:app 与 Android assembleDebug 编译通过。限制：只处理同 system 同侧相交弧、按跨度而非音乐层级排内外、只为 17 个内点负责（端点 5% 不参与）、达到 4.0 space 最大抬升后保留重叠、端点不动导致较外同端点弧更深；弧仍不入 `VerticalAvoidance`，真实出版谱未逐页复核。见 docs/handoff/route-arc-stack.md、ADR-068。 2026-12-16（T-0301 L-D6c 补记 弧参与纵向实测）：`ScoreLayoutEngine` 3a 先以 `staff_top=0` 预生成延音线/连音线弧（锚点 x 跟二度符头错位/同向声部右移、方向取本声部、系统边界同 3b），`SystemVerticalExtents.measure` 把 `tie`/`slur` 纳入五线谱侧并按横向覆盖归列（弧容差=符头半宽+0.05 space，中间行 `event_linear_index=null` 也计），弧盒越界撑高上/下留白与逐列 staff↔tab gap、只增不减并参与分页；无弧谱面走 `hasArcLinks` 快速路径不复制字形表；弧几何/渲染/契约/schema/MusicXML/RenderRules 未改；`ENGINE_VERSION` 0.27.0→0.28.0，规则版本 1.17.0 不变。新增 `ArcExtentsTest` 4 例（C3 下拱延音弧撑 gap 5.365→6.47 space、E6 上拱延音弧撑上留白 3.0→4.58 space、跨 3 行连音线三行实测、NONE 下 C3 下拱延音弧撑大下留白而内容高仍 4 space）并更新 `LayoutContractEdgeTest` 版本断言；`:core:layout:jvmTest` 261→265、全仓 `jvmTest` 1462→1466 全绿；视觉 07-cross-bar-tie/08-slurs/13-slur-across-systems 三张按新几何重出、其余 25 张逐文件未变、28/28 0 px、基线字节 629449→629466（约 614 KB）；iOS arm64、ui arm64、ios:app 与 Android assembleDebug 通过。限制：弧盒含二次曲线控制点，比实际曲线外扩一个拱高（保守，笔宽 0.05 space 在盒内）；向下弧按整段水平覆盖归列，不按曲线逐列高度插值；仍不做多弧错层、弧与把位号的行内碰撞、`VerticalAvoidance` 弧障碍与真实谱逐页复核。见 docs/handoff/route-arc-extents.md、ADR-067。 2026-12-16（T-0301 L-D4 纯五线谱重排）：`LayoutRules.contentHeightSpaces/Px(annotation)` 让 `AnnotationLevel.NONE` 只取五线谱 4 space（不含 gap 与六线谱 10 space）；`ScoreLayoutEngine` 3a 测量改按层级（NONE 用 NONE 字形、其余仍 FULL）、`SystemVerticalExtents.measure` 增 `contentHeightPx` 参数、NONE 跳过 L-D8 tab gap 自适应，pitch 与 `y_bottom` 按纯谱内容高，横向 `breakSystems`/`positionColumns` 不改（system 数/`measure_span`/`event_x` 四档一致，NONE 页数更少）；纯谱力度改排在五线谱下方并在最低五线谱侧字形之下；`ENGINE_VERSION` 0.26.0→0.27.0，规则/RenderRules/契约未改。新增 `PureStaffReflowTest` 4 例并更新 `AnnotationLevelTest`/`VerticalExtentsTest`/`PositionLabelTest`/`LayoutContractEdgeTest` 与 App `ScoreAnnotationPreferenceTest`；core:layout 257→261、ios:app 179、全仓 jvmTest 1458→1462 全绿；新增视觉 28-pure-staff（20 小节×8 八分、7 行、544 字形、NONE），旧 27 张逐文件未变、28/28 0 px、基线 27→28 张 526→614 KB；iOS arm64、ui arm64、ios:app 与 Android assembleDebug 通过。限制：FULL/PERFORMANCE/MINIMAL 分页不变、NONE 与其他三档页码/竖坐标不再相同（切回时页码重算，event_x 不变）；NONE 隐藏把位号与全部指法提示；路线 §4.4 其余溢出步骤（弹性空隙显式压缩、字号下限缩小、编辑态横向滚动）未做；真实谱未逐页复核。见 docs/handoff/route-pure-staff.md、ADR-066。 2026-12-16（T-0301 L-D6m 128–1024 分时值）：`NoteValue` 新增 `HUNDRED_TWENTY_EIGHTH`(5 层符尾)/`TWO_HUNDRED_FIFTY_SIXTH`(6)/`FIVE_HUNDRED_TWELFTH`(7)/`THOUSAND_TWENTY_FOURTH`(8)，`Rhythm.valueOf` 兜底从 64 分改为 1024 分；普通音符复用 `Smufl.flag` 已有映射得到 5–8 层符尾；`Smufl.rest` 新增 E4EA–E4ED 与 `hundred_twenty_eighth`/`two_hundred_fifty_sixth`/`five_hundred_twelfth`/`thousand_twenty_fourth` 映射（与 Bravura cmap 核对），null/未知仍退回四分；无契约/schema/MusicXML 改动；`RestGlyphTest`（layout）+1 例（TPQ 3840 四种短休止符 token/原点中线/无符干符尾）、`RhythmGlyphTest` +2 例（120/60/30/15/1 tick 枚举；音符 5–8 层符尾 token）、ui `RestGlyphTest` 断言扩到 11 token；core:layout 254→257、ui 102、全仓 jvmTest 1455→1458 全绿；规则 1.16.0→1.17.0（演奏预设 1.17.0-space2.88mm）、引擎 0.25.0→0.26.0、RenderRules 不变；新增视觉 27-short-rests（1 小节 13 事件 64 字形、flag=5、rest=5、stem=8、TPQ 3840），旧 26 张逐文件未变、27/27 0 px、基线 26→27 张 504→526 KB；iOS arm64、ui arm64、ios:app 与 Android assembleDebug 通过。限制：TPQ 需为 256 整数倍才能精确表示 1024 分；普通音符 `<type>` 不落库；8 层符杠可读性未复核；无音乐字体降级不区分时值；真实谱未逐页复核。L-D6 全部项（L-D6a..L-D6m）已对齐。见 docs/handoff/route-short-rests.md、ADR-065。 2026-12-16（T-0301 L-D6l 装饰音类型/符尾）：契约 1.2.0（RFC-2026-005）新增可选 `Event.grace_type`（MusicXML `<type>` 14 值）/`Event.grace_slash`（`<grace slash>`；缺省按规范 false；非装饰音 null），五 schema/文档/快照同步；MusicXML 解析/导出保真（未知值进 unparsed、装饰音 `<dot>` 写回、未解析 grace 不重复生成），`MusicXmlGraceTest` 5 例、core:musicxml 79→84；`Rhythm.graceShapeOf`/`drawsGraceSlash`/`dotAdvanceSpaces(scale)`，`GlyphFactory.emitGraceRhythmGlyphs` 按 type 发 1–8 层缩放符尾（`flag` token `grace:750:<wire>_<dir>`）、`grace_slash=false` 不画斜杠、装饰音 dots 按 0.75 缩放（自缩小符头右缘起算），`MinWidthModel` 组级同步符尾/斜杠/附点包络；`Smufl.flag` 增 256th–1024th 映射、`SystemPainter.drawFlag` 解析 `grace:<千分比>:` 前缀；`GraceTypeGlyphTest` 12 例、`RendererContractTest` +1，core:layout 242→254、ui 101→102、全仓 jvmTest 1437→1455 全绿；规则 1.15.0→1.16.0（演奏预设同步 1.16.0-space2.88mm）、引擎 0.24.0→0.25.0、RenderRules 不变；新增视觉 26-grace-types（3 小节 22 事件 141 字形、flag=10、grace_slash=6、dot=2），旧 25 张逐文件未变、26/26 0 px、基线 25→26 张 476→504 KB；iOS arm64、ui arm64、ios:app 与 Android assembleDebug 通过。限制：斜杠仍穿过小符头；quarter+ 装饰音仍小黑符头/符干；装饰音仍不连杠；新导入缺省 slash 的装饰音不再画斜杠（旧数据 null 保持旧行为）；临时记号/加线不缩放；真实谱未逐页复核。L-D6 仅剩 128 分及更短休止。见 docs/handoff/route-grace-types.md、ADR-064。 2026-12-16（T-0301 L-D6k 符杠短桩缺口）：`GlyphFactory.emitBeamGlyphs` 的次层 run 改为保留组内下标，单列短桩按方向（组首右指下一列、组尾/孤立左指前一列）与相邻符干留缺口；`LayoutRules` 新增 `beam_stub_gap_spaces=0.50`（缺口优先于长度，可用宽 ≤0 时省略短桩），规则 1.14.0→1.15.0 并顺带把演奏预设从滞后的 1.13.0-space2.88mm 对齐为 1.15.0-space2.88mm；引擎 0.23.0→0.24.0，`layout_id` 追加符杠厚度/层间距/短桩长度/缺口四个字段；契约/schema/MusicXML/RenderRules 未改；`RhythmGlyphTest` 26→32 例（新增 6），core:layout 236→242、全仓 jvmTest 1431→1437 全绿；新增视觉 25-beam-stubs（22 事件 99 字形、13 条符杠含 4 根短桩、2 个符尾），旧 24 张逐文件未变、25/25 0 px、基线 24→25 张 455→476 KB；iOS arm64、ui arm64、ios:app 与 Android assembleDebug 通过。限制：缺口只约束同组相邻符干，不参与横向间距（窄间距缩短、极端省略），孤立短桩仍一律向左，其它声部/装饰音列符干不计，真实谱未逐页复核。见 docs/handoff/route-beam-gap.md、ADR-063。 2026-12-16（T-0301 L-D6j 调号/拍号）：新增 `SignatureModel.kt`（生效调号/拍号、调号每行重复、拍号曲首与变化处、变到 0 时按旧线位画还原号、宽度函数）；`LayoutRules` 增 8 个签名字段（调号符号宽/间隙、谱号后/调拍间/到首列/小节线后间隙、拍号数字宽/高，进 `layout_id`），规则 1.13.0→1.14.0、引擎 0.22.0→0.23.0；`ScoreLayoutEngine` 行首按全曲最大签名做断行预算、按本行实际签名取缩进，小节中途变化把该边界间距下限抬到 2×(首列左包络+签名组宽+两侧间隙)；`GlyphFactory` 发开放 kind `key_signature`（sharp/flat/natural，高音谱号线位）与 `time_signature`（上下两个数字字形，支持 12/8），不派生自 `event_x`、四档层级都发射；`ui/Smufl.timeSignatureDigit` 映射 U+E080–E089，`SystemPainter.drawTimeSignature` 按整组墨迹居中/无音乐字体退回正文，调号复用临时记号渲染；`SignatureGlyphTest` 10 例（layout）+ 7 例（ui），core:layout 226→236、ui 94→101、全仓 jvmTest 1414→1431 全绿；新增视觉 24-key-time-signature（7 事件 57 字形、4 调号符号、4 拍号数字），旧 23 张因曲首 4/4 全部重出、24/24 0 px、基线 23→24 张 414→455 KB；iOS arm64、ui arm64、ios:app 与 Android assembleDebug 通过。限制：拍号不逐行重复；调号非零→非零只画新调号；只按高音谱号线位、只画数字拍号（无 C/¢）；断行按全曲最大签名保守；首列无临时记号时距拍号偏紧（沿用既有口径）；无编辑入口；真实谱未逐页复核。见 docs/handoff/route-key-time-signatures.md、ADR-062。 2026-12-16（T-0301 L-D6i 力度记号）：`Event.dynamics` 由 `GlyphFactory` 发射开放 kind `dynamic`（契约原值），同列同值去重、不同值各发；在 `VerticalAvoidance` 落位后按整行最低 pima 统一定位到下方，不进避让/不改 `event_x`，由 L-D6h 实测下留白撑高行距；`LayoutRules` 增 `dynamic_height_spaces=2.4`、`dynamic_width_per_char_spaces=1.4`、`dynamic_gap_below_markers_spaces=0.5`（进 `layout_id`），规则 1.12.0→1.13.0、引擎 0.21.0→0.22.0，契约/schema/MusicXML/RenderRules 未改；`ui/Smufl.dynamic` 映射 SMuFL Dynamics 区 30 值、`SystemPainter.drawDynamic` 未知文本/无音乐字体退回正文字体；`DynamicsGlyphTest` 8 例、`DynamicGlyphTest` 4 例，core:layout 218→226、ui 90→94、全仓 jvmTest 1402→1414 全绿；新增视觉 23-dynamics（9 事件 57 字形 4 力度），23/23 0 px、旧 22 张逐文件未变、基线 22→23 张 397→414 KB；iOS arm64、ui arm64 与 Android assembleDebug 通过。限制：不参与横向间距/避让（长力度可能压邻列）；`cresc./dim.` 发夹线与速度文字未做；`MINIMAL/NONE` 隐藏 pima 时力度上移到保留 pima 行（行高不变）；同列不同值各发不叠层；无编辑入口；真实谱未逐页复核。见 docs/handoff/route-dynamics.md、ADR-061。 2026-12-16（T-0301 L-D13 装饰音多声部符干与带符杠和弦全组方向）：`columnStemGroups` 的装饰音分支按 `voice_index` 拆组，每组方向取本组显式/默认；同向多组复用 `MultiVoiceDisplacement` 但步长改为 `grace_notehead_width_spaces`；`GlyphFactory` 逐组发符干/斜杠并跟随 `xOffsetSpaces`；`MinWidthModel` 装饰音包络计入位移；`RhythmPlan.beamGroups` 方向改用本声部在符杠组各列的全部非休止非装饰音，不再只看带 `beam_group_id` 的音；引擎 0.20.0→0.21.0，规则/RenderRules/契约未改。`MultiVoiceStemTest` 12→13、`GraceGlyphTest` 9→11 例；core:layout 215→218、全仓 jvmTest 1399→1402 全绿；新增视觉 22-grace-beamed-chords（77 字形），22/22 0 px、基线 21→22 张 378→397 KB；iOS arm64、ui arm64 与 Android assembleDebug 通过。限制：共享同一装饰音列才拆；装饰音仍无时值/符尾/符杠；同一 beam_group_id 跨多声部仍只按第一个声部；跨列 voice lane、TAB 跟随未做；真实谱未逐页复核。见 docs/handoff/route-grace-chord-beams.md、ADR-060。 2026-12-16（T-0301 L-D12 同向声部符头/符干错位）：新增 `MultiVoiceDisplacement`（按符干方向分组、按平均线位排序，同向声部从第 0 位起依次右移 0/1/2 个符头宽），`StemGroupInfo.xOffsetSpaces` 驱动符头/加线/附点/临时记号/符干/符尾/符杠/弧端点，`SecondNoteheadDisplacement` 跳过已声部移开的音避免二度规则叠加，`MinWidthModel` 同步左右包络，TAB 标记不跟随；引擎 0.19.0→0.20.0，规则/RenderRules/契约未改。`MultiVoiceStemTest` 6→12 例、`Ld10ScenarioTest` 更新；core:layout 209→215、全仓 jvmTest 1393→1399 全绿；新增视觉 21-three-voice-offset（43 字形），21/21 0 px、基线 20→21 张 366→378 KB；iOS arm64、ui arm64 与 Android assembleDebug 通过。限制：每列独立偏移、跨列 voice lane 未做；三路以上线性增长；装饰音和弦仍共用符干；带符杠和弦组方向仍只看 beam_group_id 的音；TAB 不跟随；真实谱未逐页复核。见 docs/handoff/route-voice-offset.md、ADR-059。 2026-12-16（T-0301 L-D11 同 onset 多声部独立符干/符尾）：`RhythmPlan.columnStemGroups` 按 `voice_index` 分组发符干（`StemGroupInfo`：组内时值/方向/符杠），`BeamGroupPlan.voiceIndex` 让符杠的符干长度/层数只看本声部，`MinWidthModel` 传入同一 plan 按声部计符尾右包络，弧方向取本声部符干；引擎 0.18.0→0.19.0，规则/RenderRules/契约未改。新增 `MultiVoiceStemTest` 6 例；core:layout 203→209、全仓 jvmTest 1387→1393 全绿；视觉 18-three-voices 重出（158→166 字形、拍点 16→24 符干、8 符尾不变），其余 19 张未变、20/20 0 px；iOS arm64 与 Android assembleDebug 通过。限制：三声部仍只有左右两个符干位置、装饰音和弦仍共用符干、带符杠和弦组方向仍只看带 beam_group_id 的音、真实谱未逐页复核。见 docs/handoff/route-multivoice.md、ADR-058。 2026-12-16 校对页按小节选择：新增 `ProofreadingEdits.measureChoices(score)`（返回 `ProofreadingMeasureChoice`：显示号、事件数、最早 onset 的首事件 id，空小节首事件为 null）与右栏小节导航（第 N/M 小节、显示号、事件数、上一/下一小节、横向小节号按钮；空小节标 `·空` 并在导航行给「加第一个音」）。点有事件的小节选中其最早 onset/最小声部的首事件；点空小节只定位、不选事件，调号/拍号编辑器以该小节为目标，因此空小节也能改调号/拍号；改调号、撤销后空小节选择保持；加首音自动选中新音并清除空标记。单音编辑/删音/拆分/合并仍走选中事件。`ProofreadingFlowTest` 41→42（`measureChoicesGiveDisplayNumberAndFirstEventForEmptyMeasures`：插入空小节后显示号 1/2/2a/3、事件数 4/4/0/4、首事件 n1-0-1/n1-1-1/null/n1-2-1，加首音后事件 1 且首事件=新 note_id）；全仓 `jvmTest` 1505→1506、`:ios:app:jvmTest` 213→214、三个工具模块 35 全绿；iOS arm64 与 Android debug 编译通过；代码提交 d946907 的 G0 A4（视觉 29/29 0 px）与测试提交 c4bcb27 的 G0 A4（VISUAL_SKIP=1）通过。Android Pixel Tablet API 36 模拟器真实点击 n24-app-p01（64 音/0 错）：点小节号 2 → 选中 n1-1-1（G3/G2）、导航行 第 2/16 小节·显示号 2·事件 4；插入空小节后点 `2a·空` → 第 3/17 小节·显示号 2a·事件 0·空小节、无选中事件；空小节点 G/Em → 调号行 G 大调、0 错；撤销回 C 大调且空小节仍选中；点导航行「加第一个音」→ 选中 n1-2-5（记谱 F5/实音 F4）、65 音 0 错、事件 1；保存 mx-cd91957e7a20891a60383eb86ce38526，MusicXML 15230 字节/17 小节/65 音/小节号 1/2/2a/3…/16/调号 fifths=0，score-lint check 0 问题。限制：无小节号输入框、芯片不自动滚到当前、空小节仍不能直接删除/拆分/合并、首音仍只写第一个声部、调号拍号与校验仍用内部 1 起序号（导航行并显显示号）；iPad 未重装点验、手机窄屏未走查、真实老扫描未逐页核对。见 docs/handoff/omr-measure-navigation.md。 2026-12-16 校对页删除空小节：右栏空小节卡新增「删除空小节」+两步确认（确认删除/取消），复用 deleteMeasure；删除当前定位的空小节后定位到后一小节（末小节则前移），删除在其之前时导航随前移；保存 16 小节/64 音/小节号 1..16，撤销恢复 17 小节与 2a 空小节并保持定位，重做再次删除。ProofreadingFlowTest 42→43；全仓 jvmTest 1506→1507、:ios:app:jvmTest 214→215、工具 35 全绿；iOS arm64 与 Android debug 编译通过；代码提交 183b0d7 的 G0 A4（视觉 29/29 0 px）与测试提交 a2ee476 的 G0 A4（VISUAL_SKIP=1）通过。限制：仅右栏空小节区可删、不自动选相邻音、空小节仍不能拆分/合并、首音仍只写第一个声部、iPad/手机窄屏未重验、真实老扫描未逐页核对。见 docs/handoff/omr-empty-measure-delete.md。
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

**识别引擎已定为 homr（ADR-030），仓库因此是混合许可**：主体（含 `LICENSE`）仍是 Apache-2.0；从 homr 拷贝、翻译或改写的文件（集中在 `core/omr/.../homr/`）继续按 **AGPL-3.0-or-later + homr app permission** 发布，随仓库提供对应源码；随包的 6 个官方 ONNX 权重按 **CC BY-SA 4.0** 使用并署名。App 的「关于与许可」页、[LICENSE-HOMR.md](core/omr/LICENSE-HOMR.md) 与 [LICENSE-AGPL-3.0.txt](core/omr/LICENSE-AGPL-3.0.txt) 是许可声明的权威位置；应用包 `Licenses/` 目录随附 homr 声明与 AGPL-3.0 全文。AGPL-3.0（含 homr app permission）与 CC BY-SA 4.0 的条款本身就是许可，按条款公开对应源码、署名、注明修改即合规，不另设外部法务书面确认。

为什么换：2026-12-14 的 P0 同台评测里，homr 1.0.0 在修正后的清晰印刷谱 10 页音符级 F1 1.000、小节级 1.000，退化老教材 10 页 F1 0.995，20 页合计 **F1 0.998**、小节级 **0.993**；原 Kotlin 简化后处理同图基线只有 **F1 0.018**。oemer 的教训也保留在案：端到端 125 秒/页、`unet_big` 权重训练数据来自 CVC-MUSCIMA（非商用仅研究）、输出钢琴大谱表。oemer 现在只作参照实现，见 [ADR-030](docs/adr/README.md)。

**Audiveris 已经出局，原因不在许可证，在 iPad。** 它本体是 Java + JavaFX，安卓能跑（ART 执行 Java 字节码，剥掉 JavaFX 走 headless），但 **iPad 上没有 JVM，这条路在 iOS 上是死的**。iPad 是首发平台，所以 Java 系引擎一个都进不来——这是 App Store 规则加上没有 JIT 决定的，不是选型偏好。

| 引擎 | 许可 | iPad | 安卓 | 鸿蒙 | 拍照谱 | 结论 |
|---|---|---|---|---|---|---|
| **homr 1.0.0** | 代码 AGPL-3.0 附 app permission / 权重 CC BY-SA 4.0 | ✅ ONNX Runtime + Kotlin 移植 | ✅ ONNX Runtime | ⬜ 未验（v1 走兼容层，T-0601） | 强 | **已采用（ADR-030）** |
| oemer | 代码 MIT / **权重受限** | ✅ onnxruntime + CoreML | ✅ onnxruntime | ✅ `@ohos/onnxruntime` | 专为拍照设计 | 参照实现（125 s/页） |
| Audiveris | AGPL-3.0 | ❌ 无 JVM | ✅ | ❌ | 印刷谱好、拍照差 | 出局 |
| 商业 OMR SDK | 付费 | 少数支持 | 一般 | 一般 | 强 | 兜底 |

**代价说清楚**：homr 的完整管线按原实现移植为 Kotlin，派生文件此后按 AGPL-3.0 + app permission 走；6 个 ONNX 权重随包（CC BY-SA 4.0，不修改）。训练数据清单与分发渠道按已确认的许可条款自查执行（见 [homr 许可核查](docs/handoff/omr-homr-license.md)），不设外部法务确认阻塞。

另外五条与许可证绑定的规矩：

- 内置曲库只收公有领域作品（1929 年前出版，或作者逝世逾 70 年，逐曲核对）；扫描件强制本地处理，不做云端乐谱共享。
- 引入任何第三方依赖，必须先查 [依赖与许可登记表](docs/deps.md) 并登记许可证、版本与来源——这是 G0 提交门的第 8 条红线。**绝大多数常用开源库（MIT / BSD / Apache）可以直接复制进来用**，被限制的只有 GPL / AGPL 那一小撮（homr 已按 ADR-030 单独落成许可例外，见 [LICENSE-HOMR.md](core/omr/LICENSE-HOMR.md)）。
- **借鉴 ≠ 复制**。读别人的代码、学它的算法、照论文或公开规格自己实现，**不需要任何许可**，法律上完全自由；只有把对方的代码行搬进本仓库，才需要看许可证。所以选 Apache-2.0 不会限制我们「借鉴」。
- **模型权重有自己的许可证**，「免费下载」不等于「可以打包分发」或「可以商用」。优先选 Apache-2.0 / MIT 的权重；AGPL 系（如 YOLO）与非商业许可系（部分扩散模型、若干 LLM）一律按 ADR-003 的边界规则处理，或直接不用；homr 权重是 CC BY-SA 4.0，按 ADR-030 署名并同样许可共享修改版。每个权重与依赖同等对待：登记来源、版本、许可证。
- 对外文案不把「自动识别」写成「无需校对」；降级必须在界面上明示。
