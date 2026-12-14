# 黄金集标注协议 v1.0.0

> 任务卡 **T-0003** · 角色 **A7 测试与数据** · 目录 `core-test/golden/`
>
> 一句话：黄金集不是「随便找几首曲子」，是**人工确认过的正确答案**。
> 本协议定义：标什么、什么算「正确」、谁标、谁复核、冲突怎么裁决、数据长什么样、
> 必须覆盖哪些技法、校验器到底查了什么、以及**现在还有哪些没把握**。

---

## 0. 先读这一段：当前状态（诚实声明）

| 项 | 当前值 |
|---|---|
| 曲目 | 5 首（16 小节/首，共 80 小节） |
| 标注音 | **369 个** assignment |
| 标注者 | 1 人（A7，agent 辅助） |
| 复核 | **尚无演奏者双人复核**；5 首全部 `status = pending_expert_review` |
| 转录 | 5 首均为**手工转录/教学改编**，未与初版逐音校勘 |
| 校验 | `python3 core-test/golden/check_golden.py` 全过；硬约束 0 违反 |
| MusicXML | 5 首均已用仓库里真实的 `core/musicxml` 导入器解析过（见 §7.3） |

**这不是「专家已确认」的黄金集，而是「可供专家复核的候选黄金集」。**
在双人复核完成之前：

- 可以用它跑硬约束回归（物理合法性、弦品/音高、冲突、横按/连音一致性）；
- **不可以**对外声称「与专家首选一致率 ≥60%」——分母还不是专家确认过的；
- 任何指法争议都写进 §9，不要为了让测试变绿而改期望值（A7 禁止项）。

---

## 1. 术语与坐标

| 术语 | 规定 |
|---|---|
| 定弦 | 标准定弦 **E2–A2–D3–G3–B3–E4**（MIDI 40/45/50/55/59/64），1 弦最细（高音 E），6 弦最粗（低音 E）。 |
| 品位 | 0 = 空弦；1..19。0 品不能记横按。 |
| 发声音高 | 标注/校验一律用**实际发声音高**（MIDI）。古典吉他 MusicXML 书写音高比实音高一个八度（`clef-octave-change = -1`）。 |
| `note_id` | `n1-{measure_index}-{seq}`：`measure_index` 从 0 起；`seq` 是该小节内第几个 `<note>` 元素（1 起，**和弦音、休止、延音终点都占号**）。与 `core/musicxml` 的生成规则一致。 |
| `linear_index` | 演奏顺序展开后的全曲事件序号，0 起连续。**休止和纯延音终点也占 linear_index**；它们只是没有 assignment。首批五首无反复，展开序 = 谱面序。 |
| 发声事件 | 非休止、且不是「纯延音终点」的事件。每个发声事件在每条候选里**恰好一条** assignment。 |
| 纯延音终点 | `tie stop && !tie start` 的事件；不产生 assignment，由延音起点的 `is_hold=true` 承担。 |
| 左手手指 | 1=食指、2=中指、3=无名指、4=小指；空弦为 `null`。 |
| 右手手指 | `p` 拇指、`i` 食指、`m` 中指、`a` 无名指；只有连音目标（击/勾/滑）允许 `null`。 |
| 把位 `position` | 0 = 开放把位（所有按弦音在 0–4 品，且没有横按）；p ≥ 1 = 食指在 p 品。详见 §3.1 H7。 |
| 横按 | 一根手指（本项目只允许 1 指）同时压住 ≥2 根弦的同一品。**全横按** = 跨 ≥4 根弦；**部分横按** = 跨 2–3 根弦（本项目的约定，见 §6.2）。 |
| 换把 | 相邻两个「含按弦音的手型」把位差 **|Δ| ≥ 2** 记为换把；差 1 品是枢轴，不计入覆盖度标签，但会计入 `move_count`。 |

### 1.1 派生统计量（必须按这个公式算）

| 字段 | 公式 | 说明 |
|---|---|---|
| `move_count` | 按时间顺序取「含至少一个按弦音」的 onset 组，比较相邻组的 `position`，**不同即 +1** | 全空弦组不参与；滑音造成的把位变化也参与（滑音就是移动）。 |
| `max_span` | 每个 onset 组内 `max(fret) - min(fret)`（只看按弦音），再取全曲最大 | 单音组 = 0；横按组把横按品算进 min。 |
| `barre_count` | 实际用到（至少一条 assignment 挂了它）的 `barre_group_id` 去重数 | 定义了但没用的横按组算错误。 |
| `hold_break_count` | 黄金集固定 0 | 若延音保持期间同弦被另一个音占用，H5 会红。 |

> 「全空弦组」的 `position` 不是 0，而是**沿用**：曲首取后面第一个含按弦音的组的把位，
> 中间取前一个含按弦音的组的把位；全曲没有按弦音时取 0。它不参与 `move_count`。
> 这样低音空弦不会被误算成一次换把。首批 Lágrima 第 1 小节低音 E2 的 `position=12`
> 就是这个约定（旋律在 12 品）。

---

## 2. 一首曲子要标什么

每首曲子是三个文件：

```
scores/<slug>.musicxml           # 谱面输入（不含指法）
scores/<slug>.annotation.json    # 标注（黄金集本体）
scores/<slug>.README.md          # 来源、许可、不确定性
```

### 2.1 每个发声音要标的字段

`fingering_result` 里每条 assignment 的字段**逐字对齐**
[`contracts/schema/fingering-result.schema.json`](../../contracts/schema/fingering-result.schema.json)，
不另造名字。逐个音至少要有：

| 字段 | 含义 | 规则 |
|---|---|---|
| `string_id` | 弦号 1..6 | 1 最细，6 最粗 |
| `fret` | 品位 0..19 | 0 = 空弦 |
| `left_finger` | 左手 1..4 / null | 空弦必须 null；按弦必须 1..4 |
| `right_finger` | p/i/m/a / null | 非连音目标必须非 null；连音目标必须 null |
| `position` | 把位 0..19 | 见 §3.1 H7 |
| `barre_group_id` | 横按组 id / null | 同一横按的音共享；与 `barres[]` 对应 |
| `hand_shape_id` | 手型 id | 同一 onset 的音共享（本项目用 `hs-m{小节}-t{tick}`） |
| `chord_id` | 和弦组 id / null | 单音 null；和弦取组内**第一个音的 `note_id`**（即使第一个音是延音终点，也取它）。同一和弦的其余 assignment 都填这个 id。 |
| `is_hold` | 是否延音起点 | 只有 `tie start && !tie stop` 为 true |
| `is_slide` | 是否滑音端点 | 滑音的**两端**都 true；其他 false |
| `note_id` / `linear_index` | 定位 | 必须与 MusicXML 独立解析结果一致 |
| `candidate_rank` | 候选编号 | 1..3；黄金集默认 1 = 推荐 |
| `cost_breakdown` | 七项代价 | 字段齐全、非负；**本批全 0，见 §4.4** |
| `rule_violations` | 规则违反 | 硬约束必须为空 |
| `user_modified` | 用户改过 | 黄金集必须 false |
| `algo_version` | 版本 | 与结果根对象一致 |

### 2.2 曲子级要标的元数据（wrapper）

`annotation.json` 是「golden wrapper + 内嵌 FingeringResult」：

| 字段 | 内容 |
|---|---|
| `piece` | 曲名、作曲家、生卒年、公有领域依据、调性、拍号、速度、小节数、定弦、capo、转录说明、来源、**不确定性列表** |
| `musicxml` | 相对路径、SHA-256、小节数、divisions、ticks_per_quarter |
| `tuning` | 6 根弦的定弦快照（内嵌，离线可复现） |
| `barres` | 横按组：手指、品、起止弦、是否部分横按 |
| `coverage_claim` | 本曲声称覆盖的技法标签；校验器会独立重算并核对 |
| `annotation` | 标注状态、标注者、复核者、规则版本、备注、争议列表 |
| `fingering_result` | **就是**契约 schema 的 FingeringResult；`additionalProperties=false` |

`barres[]` 的 `from_string ≤ to_string`，弦号 1..6；`is_partial` 必须与弦跨度一致
（跨 2–3 弦 = 部分横按，跨 ≥4 弦 = 全横按）。

### 2.3 什么不需要标

- 休止：没有 assignment（但有 linear_index）。
- 纯延音终点：没有 assignment；起点 `is_hold=true`。
- 装饰音：首批五首**刻意不含**装饰音（见 §3.1 H14），下一批再引入。
- 反复/一二房：首批五首**刻意不含**反复（无 `linear_index` 二义性）；展开器另有测试。
- 多声部：首批五首均为单声部（含和弦）；多声部留给后续批次。
- 变调夹/特殊定弦：首批只做 standard + capo 0。
- **延音 `continue`**：首批不支持「一个音既是终点又是起点」的写法；遇到就拆成两条
  独立延音链，或拒绝该曲。校验器按「纯终点无 assignment」处理；`continue` 不在首批范围。

---

## 3. 什么算「正确」

### 3.1 硬约束（违反 = 错误，校验器直接红）

| 编号 | 约束 | 说明 |
|---|---|---|
| **H1** | 音高一致 | `OPEN_MIDI[string_id] + fret == 该事件的发声音高`。指板表与 `core/theory` 的 120 位期望表逐点交叉验证。 |
| **H2** | 范围 | 弦 1..6；品 0..19；左手 1..4；右手 p/i/m/a；`position` 0..19。 |
| **H3** | 一一对应 | 每个发声事件在每条候选里恰好一条 assignment；休止、纯延音终点没有。 |
| **H4** | 同时同弦不冲突 | 同一 onset 内同一根弦只能有一个音。 |
| **H5** | 同弦时间不重叠 | 同一根弦上两个发声区间不得重叠（延音起点按整条延音链延长）。 |
| **H6** | 左手手指 | 同一 onset 最多 4 个按弦手指；同一手指不得同时按两个不同品。横按是唯一例外：同一手指在同一品跨多弦。 |
| **H7** | 把位/手型 | `position=0`：所有按弦音 ≤4 品，且没有横按。`position=p≥1`：所有按弦音在 `[p, p+4]`；若用到 1 指，1 指必须在 p 品。任何 onset 的按弦跨度 ≤4 品。横按音的 `position` 必须等于横按品。**推荐值的算法**：有横按 → 横按品；否则若所有按弦音 ≤4 品 → 0（开放把位）；否则若用到 1 指 → 该品；否则 `max(1, min(fret) - (min(left_finger) - 1))`。全空弦组见 §1.1。允许标注者在该组内做合理覆盖，但必须满足上述区间/1 指/跨度检查。 |
| **H8** | 横按一致 | 同一 `barre_group_id` 的音：同品、同手指、弦在 `[from,to]` 内、`position` = 横按品；横按组至少覆盖 2 根弦；同一 onset 内，落在横按弦范围内、品也相同的音必须挂该组。 |
| **H9** | 延音 | `tie start && !tie stop` 的 assignment `is_hold=true`；纯延音终点没有 assignment；两端音高相同。首批不支持 `continue`（见 §2.3）。 |
| **H10** | 击弦/勾弦 | 两端同弦；目标音 `right_finger=null`；两端 `position` 相同（手不移动）；击弦目标品更高，勾弦目标品更低。 |
| **H11** | 滑音 | 两端同弦；两端 `is_slide=true`；目标音 `right_finger=null`；两端品不同；源音必须由右手拨响。 |
| **H12** | 右手 | 非连音目标必须非 null；同一和弦内 `i/m/a` 不得重复；`p` 可重复（拇指跨弦/扫弦）。默认分工 S5：6/5/4 弦 → p，3 弦 → i，2 弦 → m，1 弦 → a。例：`[B2(5), F#3(4), B3(3), F#4(1)]` → `p,p,i,a`；`[E3(4), A3(3), C#4(2)]` → `p,i,m`。 |
| **H13** | 和弦规模 | 首批每 onset 最多 4 个音；5–6 音扫弦/轮扫暂不收录（右手只有 4 个手指，且需要额外的扫弦语义）。 |
| **H14** | 装饰音 | 首批不含装饰音；遇到必须显式拒绝，不得当作普通音标。 |

> H4/H5 的区别：H4 查「同一时刻」，H5 查「同一根弦上前后重叠」。两者都查，因为
> 低音持续音与后来的旋律撞弦，往往不是同一 onset，却是真正弹不出来的。

### 3.2 风格规则（软规则：违反不红，但要写理由）

这些规则用来在多个合法指法里挑「推荐」的那一个。它们**不参与硬约束校验**，
但复核者应据此判断推荐是否合理：

| 编号 | 规则 |
|---|---|
| **S1** | 旋律优先在高音弦；伴奏/低音优先低音弦。 |
| **S2** | 能不移就不移：相邻乐句优先保持把位；换把要有音乐理由（音区、音色、空弦）。 |
| **S3** | 空弦用得其所：空弦能避免大跳、保留低音、或产生需要的音色时使用；不是「能空就空」。 |
| **S4** | 横按是手段不是目的：能用小横按/开放和弦就不上全横按；横按只在该和声确实需要时使用。 |
| **S5** | 右手默认按弦分工：6/5/4 弦 → p，3 弦 → i，2 弦 → m，1 弦 → a；需要交替或音色变化时明确写出。 |
| **S6** | 教学曲目优先低把位；高把位只在音区/音色需要时使用。 |

### 3.3 判定方式：**多个可接受答案 + 一条推荐答案**（不是唯一答案）

**结论：黄金集采用「多解可接受 + 一条推荐」模型，明确拒绝「唯一答案」。**

定义：

- **正确（correct）**：一条完整指法满足 H1–H14，并且确实实现了谱面上的
  延音/连音/横按意图。正确 ≠ 唯一；同一句通常有 2–4 种正确指法。
- **可接受（acceptable）**：满足 H1–H14 的任意一条完整指法。黄金集文件可以存
  1–3 条（`candidate_count` 1..3），按 `candidate_rank` 升序。
- **推荐（recommended）**：`candidate_rank = 1`，在可接受集合里按 S1–S6 最优的一条。
  求解器的「首选」指标只对这条算。
- **未验证（unverified）**：求解器给出、满足 H1–H14、但不在黄金集候选里的指法。
  **不能判错**；进入复核。若复核认为同样合理，按 §5.3 增补为候选。

评分口径（写死，避免以后各说各话）：

| 指标 | 口径 |
|---|---|
| 硬约束通过率 | 求解器输出中 H1–H14 违反数必须为 **0**；否则该项失败，不进入下面两项。 |
| 首选一致率 | 逐音比较：求解器 rank 1 的 `(string_id, fret, left_finger)` 与黄金集 rank 1 完全相同的音数 / 总发声音数。右手单独统计，不混入左手一致率。 |
| 前三覆盖率 | 求解器 top-3 候选中，**存在**一条与黄金集任一可接受候选逐音 `(string_id, fret, left_finger)` 完全相同的候选；按「曲」和「音」两个口径都报。 |
| 「与专家首选一致 ≥60%」 | 只在双人复核完成、`status=reviewed` 的曲目上统计；`pending_expert_review` 的曲目不计入对外指标。 |

#### 推荐候选的选择顺序（S1–S6 的落地顺序）

同一句有多条可接受指法时，按下面顺序选 rank 1（前面的优先；前一条能区分就不用看后面）：

1. **不违反硬约束**（H1–H14）——这是门槛，不是加分项；
2. **物理省力**：手型跨度小、少用横按、少大跳（对应 S4/S2）；
3. **旋律在高音弦**，低音/伴奏在低音弦（S1）；
4. **保持把位**：相邻乐句不必要不换把（S2）；
5. **空弦用得其所**：能保留低音/避免大跳/需要空弦音色时用（S3）；
6. **常用把位**：教学曲目优先低把位（S6）；
7. **右手自然**：默认分工能弹就不换指（S5）。

如果两条在第 2–7 条上各有胜负、无法排序，**两条都作为可接受候选**，rank 1 取
「与前后句衔接更顺」的那条，并在 `annotation.note` 写明理由。不要为了凑一条而
编造「唯一正确」。

#### 多候选示例（示意，不是本批数据）

同一句 `B3 → E4` 可以：

```jsonc
// 候选 1（推荐）：B3 用 2 弦空弦，E4 用 1 弦空弦
{ "candidate_rank": 1, "label": "least_effort",
  "assignments": [
    { "note_id": "n1-0-1", "string_id": 2, "fret": 0, "left_finger": null, "right_finger": "m", ... },
    { "note_id": "n1-1-1", "string_id": 1, "fret": 0, "left_finger": null, "right_finger": "a", ... }
  ] }

// 候选 2（可接受）：整体上移到第 8 把，B3 用 4 弦 9 品、E4 用 3 弦 9 品
{ "candidate_rank": 2, "label": "classic_positions",
  "assignments": [
    { "note_id": "n1-0-1", "string_id": 4, "fret": 9, "left_finger": 2, "right_finger": "p", ... },
    { "note_id": "n1-1-1", "string_id": 3, "fret": 9, "left_finger": 3, "right_finger": "i", ... }
  ] }
```

两条都必须独立通过 H1–H14；`candidate_count=2`，`selected_candidate_rank=1`。
本批五首目前各只有 1 条候选；下一批会把至少两首补成双候选（见 README 的「下一批」）。

为什么不是唯一答案：

1. 同一个音高在吉他上常有 2–4 个位置（例：B3 = 2 弦空弦 = 3 弦 4 品 = 4 弦 9 品）；
2. 同一句可以整体换把（开放把位 vs 第 2/5 把位），都合法；
3. 右手可以轮指、交替、靠弦/不靠弦，音色取向不同；
4. 强行规定唯一答案会把「算法和标注者习惯不同」误判成「算法错」。

### 3.4 候选之间必须真的不同

同一候选 rank 不允许重复；两条候选如果逐音完全相同，视为重复，校验器应报错
（后续批次加这条检查；本批只有一条候选，暂不触发）。

---

## 4. 数据格式

### 4.1 文件结构

```jsonc
{
  "schema": "golden-annotation/1.0.0",
  "piece": { /* 曲子元数据，见 §2.2 */ },
  "musicxml": { "path": "scores/xxx.musicxml", "sha256": "...", "measures": 16,
                "divisions": 4, "ticks_per_quarter": 480 },
  "tuning": { "id": "standard", "name": "...", "strings": [ /* 6 根 */ ] },
  "barres": [ { "barre_group_id": "B1", "finger": 1, "fret": 2,
                "from_string": 1, "to_string": 5, "is_partial": false } ],
  "coverage_claim": ["open_strings", "full_barre", "..."],
  "annotation": { "status": "pending_expert_review", "annotator": "A7 (agent)",
                  "reviewer": null, "reviewed_at": null, "rules_version": "1.0.0",
                  "note": "...", "disputes": [] },
  "fingering_result": { /* 逐字对齐 contracts/schema/fingering-result.schema.json */ }
}
```

- wrapper 的 schema 在 [`schema/golden-annotation.schema.json`](schema/golden-annotation.schema.json)；
- 内嵌 `fingering_result` 的权威 schema 在
  [`contracts/schema/fingering-result.schema.json`](../../contracts/schema/fingering-result.schema.json)；
- `schema` 字段是 wrapper 版本；`fingering_result.version` 是数据模型版本；两者不同。

### 4.2 为什么 wrapper 不直接就是 FingeringResult

契约 schema 是 `additionalProperties=false`，不能塞曲名/来源/许可/覆盖度。
所以用 wrapper：**内嵌对象逐字对齐契约，外层只放黄金集元数据**。任何工具读指法时
只读 `fingering_result`，不会被外层字段污染。

### 4.3 路径与哈希

- `musicxml.path` 相对 **`core-test/golden/`**，必须 `scores/` 开头；
- `musicxml.sha256` 是 MusicXML 文件的 SHA-256；改谱必须同步改哈希；
- 校验器会拒绝越出 golden 目录的路径。

### 4.4 代价字段是占位符（重要）

本批 `fingering_result` 的 `total_cost` / `cost_breakdown` 全部为 **0**，`details`
为空数组。原因：

- 黄金集只负责「指法对不对」，不负责「算法代价函数长什么样」；
- 如果这里填一套自造的代价，A1 会误以为它是专家标定的权重；
- 契约 schema 要求这些字段存在，所以保留字段、显式置 0。

**不要把本批的代价字段用于权重标定。** 后续批次若要标代价，必须单独写协议、
单独复核，并在 `annotation.note` 里注明。

### 4.5 状态机

```
pending_expert_review ──复核通过──> reviewed
        │                              │
        └────发现分歧──> disputed <───┘
```

- `reviewed` 必须有 `reviewer`（姓名/角色）与 `reviewed_at`；没有就是伪造，校验器红。
- `pending_expert_review` 不得填 `reviewer`。
- `disputed` 必须至少有一条 `disputes` 记录。

---

## 5. 标注流程

### 5.1 谁标、谁复核

| 角色 | 职责 |
|---|---|
| **标注者（A7）** | 选曲、转录、初标、跑校验器、维护黄金集 |
| **复核者（演奏者，外部）** | 逐句弹一遍；确认物理可行、音乐合理；给出「推荐/可接受/不可接受」三档 |
| **仲裁者（A0 或指定专家）** | 标注者与复核者意见冲突时的第三人；只对「争议」裁决，不改考卷本身 |
| **算法角色（A1 等）** | 只读；发现疑似标注错误 → 提「标注争议」，**不得直接改黄金集** |

### 5.2 步骤

1. **选曲**：作者逝世 >70 年；16–32 小节；能覆盖 §6 的至少一项技法；优先能拿到
   可靠来源的曲子。找不到可靠 MusicXML 时手工转录，并在 README 注明。
2. **转录**：写成 `core/musicxml` 能解析的 MusicXML；不写指法（`<technical><string/fret/finger>`
   一律不写，否则等于把答案泄给求解器）；延音/连音/滑音要写。
3. **初标**：填 wrapper + 至少一条完整候选；`annotation.status=pending_expert_review`。
4. **自检**：`python3 core-test/golden/check_golden.py --piece <slug>` 必须全过；
   再用真实导入器解析一次（§7.3）。
5. **复核**：演奏者逐句弹；在 `annotation.note` 写复核意见；通过则 `reviewed`。
6. **仲裁**：有分歧 → §5.3；没有分歧 → 合入。
7. **变更**：任何改动都要重跑校验器；**不要**在复核后重跑 `tools/build_golden.py`
   （它会覆盖 JSON，把复核意见抹掉）。

### 5.3 冲突裁决

1. 先判断争议属于哪一类：
   - **物理不可行**（H1–H14 违反）：直接判标注错，标注者改，不需要仲裁；
   - **物理可行但音乐取向不同**：进入仲裁；
   - **来源/转录疑点**（音高本身可能错）：先核对来源，再谈指法。
2. 仲裁只回答两个问题：
   - 这条指法是否满足 H1–H14？（否 → 不可接受）
   - 它是否满足 S1–S6 到「可以作为推荐」的程度？（否 → 可作为第 2/3 候选，不作推荐）
3. 两种都合理 → **增补候选**，不删原候选；`candidate_rank` 按推荐度排序。
4. 无法达成一致 → 保持 `disputed`，把问题写进 §9「待专家确认」；**不要编一个共识**。
5. 所有裁决记录进 `annotation.disputes`：

```json
{ "id": "D-001", "note_id": "n1-4-2", "question": "B3 用 2 弦空弦还是 3 弦 4 品？",
  "positions": [{"by": "annotator", "choice": "2 弦空弦"}, {"by": "reviewer", "choice": "3 弦 4 品"}],
  "decision": "两者都可接受；2 弦空弦为推荐", "decided_by": "adjudicator", "date": "2026-12-14" }
```

### 5.4 「换个人来标能标出一样的结果」靠什么保证

- 字段、范围、判定全部写死在本协议；校验器可执行；
- 同一句多解时，候选按推荐度排序，而不是只留一条；
- 来源/转录不确定性单独列，不与指法争议混在一起；
- 新增曲目必须同时加：MusicXML + 标注 + README + 校验器通过 + 覆盖度标签。

---

## 6. 覆盖度要求

### 6.1 五首并集必须出现的技法

| 标签 | 定义 | 本批覆盖 |
|---|---|---|
| `open_strings` | 至少一个 `fret=0` 的空弦音 | 五首全部 |
| `full_barre` | 跨 ≥4 根弦的横按 | Lágrima（5 品全横按）、Adelita（2 品全横按）、Sor B 小调（2 品 5 弦/6 弦横按，F# 大三和弦） |
| `partial_barre` | 跨 2–3 根弦的横按 | Giuliani（1 品 2 弦小横按）、Adelita（2 品 3 弦小横按） |
| `position_shift` | 相邻按弦手型 `|Δposition| ≥ 2` | Lágrima、Adelita、Sor B 小调 |
| `high_position` | 至少一个 assignment 的 `position ≥ 5` | Lágrima（12/11/10/9/8/7/5）、Adelita（7/5）、Sor B 小调（5/7） |
| `hammer_on` | 击弦（右手指向目标为空、目标品更高、同弦、同把位） | Sor B 小调 m15 |
| `pull_off` | 勾弦（右手指向目标为空、目标品更低、同弦、同把位） | Lágrima m15 |
| `slide` | 滑音（两端同弦、都 `is_slide`、目标右手为空） | Lágrima m10、Adelita m13 |
| `tie` | 延音（起点 `is_hold=true`，终点无 assignment） | Lágrima m13、Sor B 小调 m5 |
| `chord` | 同一 onset ≥3 个音 | Lágrima、Adelita、Sor B 小调 |
| `right_hand_pima` | p/i/m/a 四种右手分工都出现 | 五首全部 |

### 6.2 全横按 vs 部分横按的判定（需要专家确认的约定）

本项目采用：

- **部分横按**：1 指跨 **2–3** 根弦（小横按）；
- **全横按**：1 指跨 **≥4** 根弦（包括「5 弦横按」——只压 5 根弦但仍是横按手型）。

这是工程约定，不是唯一学派定义。若复核者认为「5 弦横按应算部分横按」，改
`is_partial` 的判定表即可，但必须同步改校验器与所有标注，并记录争议。

### 6.3 每首的覆盖矩阵

| 曲目 | 小节 | 标注音 | 空弦 | 全横按 | 部分横按 | 换把 | 高把位 | 击弦 | 勾弦 | 滑音 | 延音 | 和弦 | pima |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| Sor Op.60 No.1 | 16 | 64 | ✓ | — | — | — | — | — | — | — | — | — | ✓ |
| Giuliani Op.1 No.1 | 16 | 64 | ✓ | — | ✓ | —* | — | — | — | — | — | — | ✓ |
| Tárrega Lágrima | 16 | 69 | ✓ | ✓ | — | ✓ | ✓ | — | ✓ | ✓ | ✓ | ✓ | ✓ |
| Tárrega Adelita | 16 | 84 | ✓ | ✓ | ✓ | ✓ | ✓ | — | — | ✓ | — | ✓ | ✓ |
| Sor B 小调 | 16 | 88 | ✓ | ✓ | — | ✓ | ✓ | ✓ | — | — | ✓ | ✓ | ✓ |
| **合计** | **80** | **369** | | | | | | | | | | | |

\* Giuliani 的 `move_count` 是 2（小横按 1 品与开放把位之间的 0↔1），但 |Δ|=1，
按 §1 的约定不计入「换把 ≥2 品」覆盖标签。

---

## 7. 校验器

### 7.1 运行

```bash
# 全量（必须全过）
python3 core-test/golden/check_golden.py

# 单首
python3 core-test/golden/check_golden.py --piece sor-b-minor-study

# 详细
python3 core-test/golden/check_golden.py --verbose
```

退出码：0 = 全过；1 = 有错误。只用 Python 标准库。

### 7.2 它到底查了什么

1. **指板表 120 位**：独立重算 6×20，与嵌入的 `FretboardTableTest.kt` 期望表逐点比对；
   运行时还会读取该 `.kt` 源码里的 120 条 `Expected(...)` 再逐条核对，防止两边悄悄漂移；
   锚点 1 弦空弦 E4(64)、6 弦空弦 E2(40)。
2. **JSON 结构**：wrapper 字段齐全；`fingering_result` 的 required 列表
   **直接从 contracts schema 读**（契约改了，校验器会红）；枚举/范围/非负；
   `candidate_count`、rank、`rule_violations`、`user_modified`。
3. **MusicXML 独立解析**：小节数、divisions、ticks_per_quarter、拍号、谱号八度、
   小节内容时值、延音/连音配对、和弦组。
4. **事件对应**：`note_id`/`linear_index` 与独立解析一致；每个发声事件恰好一条
   assignment；休止与纯延音终点没有。
5. **音高**：`OPEN_MIDI[string]+fret` 必须等于谱面发声音高；逐音报 `x/y`。
6. **冲突**：同一 onset 同弦 = 0；同一弦时间重叠（含延音延长）= 0；左手 ≤4；
   同指不同品 = 0。
7. **把位/手型**：position 规则、跨度 ≤4、横按组一致性、`move_count`/`max_span`/
   `barre_count` 的独立重算。
8. **延音**：起点 `is_hold=true`，终点无 assignment，两端音高一致。
9. **连音**：击/勾/滑的方向、同弦、右手为空、击勾两端同把位、滑音两端 `is_slide`。
10. **覆盖度**：本曲 `coverage_claim` 必须是实际覆盖的子集；五首并集必须含 §6.1
    的全部标签。

### 7.3 与真实导入器的交叉验证

除 Python 独立解析外，本批五首 MusicXML 已用仓库里真实的
`core/musicxml` `MusicXmlScoreParser` 解析过一次（JDK 21，2026-12-14）：

| 曲目 | 小节 | 事件 | 休止 | 延音事件 | 连音 | tpq | 定弦 |
|---|---|---|---|---|---|---|---|
| Sor Op.60 No.1 | 16 | 64 | 0 | 0 | 0 | 480 | standard |
| Giuliani Op.1 No.1 | 16 | 64 | 0 | 0 | 0 | 480 | standard |
| Tárrega Lágrima | 16 | 70 | 0 | 2 | 2（slide/pull-off） | 480 | standard |
| Tárrega Adelita | 16 | 84 | 0 | 0 | 1（slide） | 480 | standard |
| Sor B 小调 | 16 | 90 | 1 | 2 | 1（hammer-on） | 480 | standard |

> 复现方式：以 `core/musicxml` 的 jvm 主类路径 + `kotlin-stdlib` 为 classpath，
> 调 `MusicXmlScoreParser().parse(bytes, ScoreFormat.MUSICXML)`。这不是
> `check_golden.py` 的必需步骤（避免 CI 依赖 JVM），但合入前应做一次。

### 7.4 它**不**查什么（必须明说）

- **音乐品味**：推荐指法是否「好听」只能由人判断；
- **来源忠实度**：转录是否与原版逐音一致，校验器不知道；
- **右手技法细节**：只查 null/枚举/同和弦 i/m/a 不重复，不判轮指/靠弦；
- **代价数值**：本批全 0 占位，校验器只查非负/字段齐全；
- **反复/一二房/多声部/装饰音/特殊定弦/capo**：首批刻意不收录；
- **跨曲目的风格一致性**：不做。

### 7.5 新增一首的步骤

1. 在 `scores/` 加 `<slug>.musicxml`（不写指法）；
2. 用 `tools/build_golden.py` 或手工生成 `<slug>.annotation.json`；
3. 加 `<slug>.README.md`（来源/许可/覆盖/不确定性）；
4. 跑 `check_golden.py --piece <slug>`；
5. 跑真实导入器一次；
6. 更新 `README.md` 的覆盖矩阵与 `scores/README.md` 的索引；
7. 若新增技法，更新 §6.1 与 `REQUIRED_GLOBAL_COVERAGE`（校验器里）。

---

## 8. 来源与许可规则

- **只收公有领域作品**：作者逝世逾 70 年（本项目 2026 年，即 1956 年前逝世）。
- **不接受受版权保护的校订版/排版版**：可以使用作品的初版/公有领域影印本来
  核对音高，但**不得复制**现代校订版的指法、排版、注释。手工转录是本项目原创。
- 每首 README 必须写：作曲家、生卒年、公有领域依据、转录方式
  （`hand_transcription` / `didactic arrangement` / `not_collated_with_primary_source`）。
- MusicXML 与标注 JSON 是项目原创，随仓库以 Apache-2.0 发布；原作品仍是公有领域。
- 不把「教学改编」写成「原谱复刻」。**宁可不完美，不要假称校勘版。**

---

## 9. 待专家确认（当前 5 首的真实不确定性）

> 这一节是**协议的一部分**，不是附录。新发现问题就往这里加，不要私下改掉。

### 9.1 整体

| 编号 | 问题 | 影响 | 当前处理 |
|---|---|---|---|
| Q1 | 5 首均为手工转录/教学改编，未与初版逐音校勘 | 音高本身可能有出入；指法再对也没意义 | 每首 `transcription.status = not_collated_with_primary_source`；README 明说 |
| Q2 | 尚无演奏者双人复核 | 「与专家一致率」不可对外 | 全部 `pending_expert_review` |
| Q3 | 全横按/部分横按的 4 弦/3 弦分界是工程约定 | 覆盖度标签可能被复核者重定义 | §6.2 写死约定；改则同步改校验器 |
| Q4 | 首批无反复/多声部/装饰音/特殊定弦 | 覆盖面还不够 | 明确列为下一批，不假装已覆盖 |
| Q5 | 代价字段全 0 | 不能用于权重标定 | §4.4 写死「占位符」 |

### 9.2 每首的具体疑点

| 曲目 | 把握 | 具体疑点 |
|---|---|---|
| **Tárrega Lágrima** | **最低** | 旋律/伴奏是按原曲调性与「高把位下行 + 空弦伴奏」语汇重写的，**不是原谱逐音**；第 7 小节低音 F#、第 13 小节 A 小调 5 品全横按、第 10 小节 D5→C5 滑音、第 15 小节 G4→F#4 勾弦都是标注者选择。需要演奏者对照原版确认「这还算不算 Lágrima」。 |
| Tárrega Adelita | 中低 | A 段和声骨架来自公开分析（Em–Am–B–B7–Am–B7–Em–B7），但具体声部/旋律是改写的；第 3 小节 B 大调 5 弦横按、第 10/14 小节 A 大调 3 弦小横按、第 13 小节 F#4→G#4 滑音是标注者选择。 |
| Sor Op.60 No.1 | 中 | 原曲 C 大调/4/4/16 小节/单一旋律线/无横按；本文件用开放把位分解和弦重写。第 4/9/14 小节 F 和弦去掉了高音 F4 以避免横按。 |
| Giuliani Op.1 No.1 | 中 | Op.1 第一部分是 120 条右手琶音、固定 I–V7–I；本文件是 16 小节教学练习，**不是 120 条中某一条的逐音复制**。F 和弦用 1 品 2 弦小横按是教学选择。 |
| Sor B 小调 | 中 | 标题只写「Estudio en Si menor (after Sor)」，不冒充具体 Op. 编号；音高走向为项目原创。第 2/8/13 小节 B4 用 4 指、把位记 4；也可用 1 指记 7 品，属可接受替代（应作为第 2 候选补入）。第 5 小节 B2 延音、第 15 小节 F#4→G4 击弦是编辑性写法。 |

### 9.3 具体要给专家的决策单

1. Lágrima 的改编是否保留原曲可辨识度？若否，改标题为「Estudio en Mi（after Tárrega）」
   或换一首更可靠的曲子。
2. 5 弦横按算全横按还是部分横按？
3. F 大调 1 品 2 弦小横按，`position` 记 0（开放）还是 1？本批记 1，导致 Giuliani
   `move_count=2`；若记 0，`move_count=0`，覆盖标签也会变。
4. B3 等「同一音高多位置」的推荐，是否按 S1–S6 一致？（本批按旋律/把位就近选。）
5. 右手默认分工 S5 是否接受「4 弦用 p」？有些学派 4 弦用 i。
6. 高把位 B4（1 弦 7 品）用 1 指/7 把还是 4 指/4 把？本批两种都出现过（Lágrima 用 1 指，
   Sor B 用 4 指），需要在下一批统一或明确允许两解。
7. 是否允许「滑音终点也标 `is_slide=true`」？本批是；若契约只要求目标，需改协议。
8. 首批的 `move_count` 是否应排除滑音造成的把位变化？本批不排除（滑音就是移动）。

---

## 10. 变更记录

| 版本 | 日期 | 变更 |
|---|---|---|
| 1.0.0 | 2026-12-14 | 首版：五首、wrapper + 内嵌 FingeringResult、H1–H14、S1–S6、多解判定、校验器、待专家确认清单。 |
