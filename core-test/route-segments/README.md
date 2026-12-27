# 技术路线 §8.1 十段固定回归集

> 日期：2026-12-14。对应《五线谱转六线谱技术路线 v1.0》§8.1；
> 与 `core-test/golden/scores` 的黄金集五首**分开存放**，避免改动黄金集统计基线。
> 本目录是**回归集**，不是对外宣称的「专家确认黄金集」：十段全部 `pending_expert_review`。

## 1. 十段

| # | slug | 类别 | 来源 | 小节 | 标注音 |
|---|---|---|---|---:|---:|
| 1 | `01-single-line-scale` | 单声部音阶（含 0→5 把位换把） | 本项目原创练习 | 2 | 8 |
| 2 | `02-alberti-arpeggio` | 分解和弦（阿尔贝蒂低音型） | 本项目原创练习 | 2 | 8 |
| 3 | `03-dense-four-note-chords` | 四音和弦（密集排列，相邻四弦） | 本项目原创练习 | 2 | 16 |
| 4 | `04-open-four-note-chords` | 四音和弦（开放排列，跨 6–1 弦） | 本项目原创练习 | 2 | 16 |
| 5 | `05-melody-and-bass` | 旋律加低音 | 黄金集 Sor B 小调教学改编第 3–4 小节 | 2 | 10 |
| 6 | `06-cross-measure-tie` | 保留音跨小节 | 本项目原创练习 | 2 | 5 |
| 7 | `07-partial-barre` | 横按段落（含 3 弦部分横按） | 黄金集 Adelita 教学改编第 10–11 小节 | 2 | 10 |
| 8 | `08-high-position` | 高把位段落（1 弦 7–12 品为主） | 黄金集 Lágrima 教学改编第 1–4 小节 | 4 | 16 |
| 9 | `09-slide-and-ornament` | 含滑音与装饰音 | Lágrima 第 10、15 小节拼接（滑音 + 勾弦） | 2 | 10 |
| 10 | `10-real-excerpt` | 曲目片段 | 黄金集 Sor B 小调教学改编第 13–16 小节 | 4 | 23 |

合计 **24 小节 / 122 个标注音**。

## 2. 文件与生成方式

- `scores/<slug>.musicxml`：谱面输入；
- `scores/<slug>.annotation.json`：标注（外层仍用黄金集协议 v1.0.0，内嵌 `FingeringResult`）；
- `tools/build_segments.py`：生成器。1–4、6 段是项目原创技术练习；5、7、8、9、10 段复用现有黄金集
  的「弦+品+手指」表，经 `core-test/golden/tools/build_golden.py` 的生成器重放成独立片段。
  9 段因滑音与勾弦在原曲中不相邻，是第 10/15 小节的**拼接段**，已标注在标题与说明中。

```bash
python3 core-test/route-segments/tools/build_segments.py
python3 core-test/golden/check_golden.py --golden-dir core-test/route-segments
```

- 原创练习的 `piece.composer` 为 `Anonymous`、生卒年 1800/1900，只是满足现行黄金集格式
  （「作者逝世 +70 ≤ 当前年」）的匿名占位，不主张任何历史作者；每段 `piece.uncertainty`
  已写明这是工程练习。
- 10 段全部是 `annotation.status = pending_expert_review`；标注者 A7（agent），没有伪造双人复核。

## 3. 覆盖

十段并集覆盖协议要求的 11 个标签：空弦、部分横按、全横按、换把（≥2 品）、高把位（≥5 把）、
击弦、勾弦、滑音、延音、和弦、p/i/m/a。另有 1 处休止（第 10 段）。

## 4. 当前基线（本机实测，2026-12-14）

```bash
export JAVA_HOME=$(bash _ci/jdk-home.sh)
./gradlew :tools:score-lint:run --args="golden --dir core-test/route-segments/scores"
./gradlew :tools:score-lint:run --args="route-metrics --dir core-test/route-segments/scores -v"
```

`check_golden.py --golden-dir core-test/route-segments`：**通过（10 首 / 122 音 / 0 错误）**。

`score-lint route-metrics` 合计：

| 指标 | 当前值 |
|---|---:|
| 小计 / 标注音 | 24 小节 / 122 音 |
| 首选一致率（对机器标注） | 66.4% |
| 弦品一致率 | 92.6% |
| 前三覆盖（逐音 / 逐曲） | 75.4% / 3 首 |
| H1–H5（独立复检） | 0 |
| H10/H11（连音语义） | 3 |
| 换把频次 | 0.79 次/小节 |
| 旋律换弦率（最高音代理，仅参考） | 5.27 次/10 音 |
| 求解耗时合计 | 233.87 ms（本机） |

分织体：单声部 71.4%（21 音，低于 75% 门槛）、复音 65.3%（101 音，高于 55% 门槛）。
其中最差的是 `01-single-line-scale`（首选 37.5%、弦品 50.0%）与 `10-real-excerpt`
（首选 30.4%、弦品 78.3%）；`09-slide-and-ornament` 的 2 条 H10/H11、`10-real-excerpt`
的 1 条 H10/H11 就是求解器当前不区分连音种类的已知问题。

注意：这里的所有一致率都只是对照 A7 的机器标注，**不是与专家一致**；旋律列仍是
「每个 onset 最高音」代理，未标旋律声部，不参与门槛结论。硬约束只复检 H1–H5 与 H10/H11，
H-06..H-09、H-12..H-32 尚未纳入。十段还需要人工旋律声部标注、专家复核和一次独立的重跑核对。
