# core-test/golden —— 黄金集（T-0003）

> 角色 **A7 测试与数据** · 标注协议 **[ANNOTATION.md](ANNOTATION.md)** v1.0.0
>
> 黄金集是全项目**唯一客观的质量标尺**：A1 的指法好不好，由这里的人工标注说了算。
> 所以它不是「随便找几首」，是**人工确认过的正确答案**的候选集合。

---

## 快速开始

```bash
# 全量校验（只用 Python 标准库，不需要 JDK/Gradle）
python3 core-test/golden/check_golden.py

# 单首 / 详细
python3 core-test/golden/check_golden.py --piece sor-b-minor-study
python3 core-test/golden/check_golden.py --verbose

# 重新生成五首（注意：会覆盖标注 JSON；复核后不要再跑）
python3 core-test/golden/tools/build_golden.py
```

当前结果（2026-12-14）：**5 首全过，80 小节 / 369 个标注音，硬约束 0 违反。**

## 目录

```
core-test/golden/
├── ANNOTATION.md                  # 协议：标什么、什么算正确、流程、数据格式、覆盖度
├── README.md                      # 本页
├── check_golden.py                # 校验器（stdlib）
├── schema/
│   └── golden-annotation.schema.json   # wrapper schema（内嵌契约 FingeringResult）
├── scores/
│   ├── README.md                  # 五首索引 + 覆盖矩阵 + 共同限制
│   ├── <slug>.musicxml            # 谱面输入（不含指法）
│   ├── <slug>.annotation.json     # 黄金集标注
│   └── <slug>.README.md           # 来源/许可/技术点/不确定性
└── tools/
    └── build_golden.py            # 五首的构建工具（紧凑数据 → MusicXML + 标注）
```

## 五首一览

| # | 曲目 | 作曲家 | 调性/拍号 | 小节 | 标注音 | 技术点 |
|---|---|---|---|---|---|---|
| 1 | Estudio en Do mayor, Op. 60 No. 1 | Fernando Sor (1778–1839) | C / 4/4 | 16 | 64 | 开放把位、空弦、pima |
| 2 | Estudio de arpegios, Op. 1 Parte I No. 1 | Mauro Giuliani (1781–1829) | C / 4/4 | 16 | 64 | 右手琶音、2 弦小横按 |
| 3 | Lágrima (Preludio) — 教学改编 | Francisco Tárrega (1852–1909) | E / 3/4 | 16 | 69 | 高把位、全横按、滑音、勾弦、延音 |
| 4 | Adelita (Mazurca) — 教学改编 | Francisco Tárrega (1852–1909) | e / 3/4 | 16 | 84 | 全/部分横按、换把、高把位、滑音、和弦 |
| 5 | Estudio en Si menor (after Sor) — 教学改编 | Fernando Sor (1778–1839) | b / 4/4 | 16 | 88 | 5/6 弦全横按、7 把、击弦、延音、休止 |

覆盖度矩阵与每首的技术点见 [scores/README.md](scores/README.md)。

## 校验器查了什么（摘要）

1. **指板表 120 位**：独立重算 6×20，与 `core/theory` 的
   `FretboardTableTest.kt` 手写期望表逐点比对；运行时还会读取该 `.kt` 源码里的
   120 条 `Expected(...)` 再逐条核对，防止两边漂移；锚点 1 弦空弦 E4、6 弦空弦 E2。
2. **JSON 结构**：wrapper 字段齐全；`fingering_result` 的 required 列表
   **直接从 `contracts/schema/fingering-result.schema.json` 读取**（契约改了会红）；
   枚举/范围/`candidate_count`/`rule_violations`/`user_modified`。
3. **MusicXML 独立解析**：小节数、divisions、ticks_per_quarter、拍号、谱号八度、
   小节内容时值、延音/连音配对、和弦组。
4. **事件对应**：`note_id`/`linear_index` 与独立解析一致；每个发声事件恰好一条
   assignment；休止与纯延音终点没有。
5. **音高**：`OPEN_MIDI[string] + fret` 必须等于谱面发声音高。
6. **冲突**：同一 onset 同弦 = 0；同一弦时间重叠（含延音延长）= 0；左手 ≤4；
   同指不同品 = 0。
7. **把位/手型**：position 规则、跨度 ≤4 品、横按组一致性、`move_count`/
   `max_span`/`barre_count` 独立重算。
8. **延音/连音**：起点 `is_hold`，终点无 assignment；击/勾/滑的方向、同弦、
   右手为空、击勾两端同把位、滑音两端 `is_slide`。
9. **覆盖度**：每首 `coverage_claim` ⊆ 实际；五首并集必须含 §6.1 的全部标签。

完整规则（H1–H14 硬约束、S1–S6 风格规则、判定口径、流程、待专家确认）见
[ANNOTATION.md](ANNOTATION.md)。

## 三个关键设计决定

### 1. 多个可接受答案 + 一条推荐答案（不是唯一答案）

同一句通常有 2–4 种正确指法。黄金集存 1–3 条候选，`candidate_rank=1` 是推荐，
其余是可接受。求解器给出、满足硬约束、但不在候选里的指法算「未验证」，不算错；
复核后可增补为候选。详见 ANNOTATION.md §3.3。

首批五首目前各只有 **1 条**候选（单标注者、待复核）；多候选机制已在 wrapper/
契约 schema 中支持，下一批会补至少两首双候选。

### 2. 代价字段是占位符

`total_cost` / `cost_breakdown` 本批全 0。黄金集只负责「指法对不对」，不负责
「代价函数长什么样」；填一套自造代价会误导 A1 的权重标定。详见 §4.4。

### 3. wrapper + 内嵌 FingeringResult

契约 `fingering-result.schema.json` 是 `additionalProperties=false`，不能塞曲名/
来源/许可。所以外层用 wrapper 放元数据，内嵌 `fingering_result` **逐字**对齐契约。
读指法的工具只读 `fingering_result`。

## 来源与许可

- 五首作曲家均逝世逾 70 年（1839 / 1829 / 1909），作品本身**公有领域**；
- MusicXML 转录与标注 JSON 是项目原创，随仓库以 **Apache-2.0** 发布；
- 五首均为**手工转录/教学改编**，未与初版逐音校勘；每首 README 明确写了范围；
- 没有使用任何现代校订版的排版、指法或注释。

## 现在的诚实状态（必读）

- **尚无演奏者双人复核**：五首全部 `annotation.status = pending_expert_review`；
- **不能对外声称**「与专家首选一致率 ≥60%」——分母还不是专家确认过的；
- 最没把握的是 **Tárrega Lágrima**：旋律/伴奏是按原曲调性与织体重写的教学版，
  不是原谱逐音；需要演奏者确认「这还算不算 Lágrima」；
- 具体待确认清单（8 个问题）见 [ANNOTATION.md §9](ANNOTATION.md#9-待专家确认当前-5-首的真实不确定性)。

## 与 G0 的关系

`check_golden.py` 是黄金集自己的门禁；G0 的边界检查会确认只有 A7 改了
`core-test/golden/`。提交前：

```bash
git add core-test/golden/
ROLE=A7 bash _ci/g0.sh
```

## 下一批（12 首目标的剩余 7 首）要补

- 至少 1 首 32 小节、含反复/一二房（验证展开后的 `linear_index`）；
- 至少 1 首双声部（验证 voice 排序）；
- 至少 1 首含装饰音（验证 grace 的 assignment 规则）；
- 至少 1 首特殊定弦或 capo（验证定弦快照）；
- 至少 2 首带双候选（A/B 指法都合法）；
- 全部完成演奏者双人复核，把 `pending_expert_review` 改为 `reviewed`。

## A0 验收结论（2026-12-14，T-0003 评审）

**结论：验收通过（工程态）。「演奏者双人复核」是外部依赖，不计入本卡验收项，但阻断任何对外数字。**

- 交付物齐：`ANNOTATION.md`（协议 v1.0.0，含多解判定与代价占位规则）、5 首（MusicXML + annotation.json + 首尾 README）、校验器、schema。`python3 core-test/golden/check_golden.py` → 5 首全过，80 小节 / 369 个标注音，硬约束 0 违反。
- 协议自身已写明边界：五首全部 `pending_expert_review`，无演奏者复核；`cost` 字段为占位 0（禁止自造权重）；「与专家首选一致率」只在 `reviewed` 曲目上统计，不得对外。
- 裁决：
  1. 这 5 首作为**内部工程标尺**接受（T-0203 已在用，369 音可复现）；不得对外宣称「专家确认的黄金集」。
  2. 专家双人复核记为**外部依赖**：需要 2 名演奏者逐句弹并给「推荐/可接受/不可接受」三档。触发点＝任何对外发布数字之前（≥2 首转 `reviewed`）；M2 内部试用前再补到 5 首。
  3. 代价字段保持未标定，不填自造值（权重标定走 ADR-007 的独立卡）。
- 未完成项：无（本卡范围已闭环）；风险：对外口径受限，见上条 2。
