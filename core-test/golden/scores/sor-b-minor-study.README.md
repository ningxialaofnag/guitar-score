# Estudio en Si menor (after Sor) — 教学改编

| 项 | 内容 |
|---|---|
| 作曲家 | Fernando Sor（1778–1839） |
| 公有领域依据 | 作者逝世 1839 年，逾 70 年；作品本身为公有领域 |
| 调性 / 拍号 | B 小调 / 4/4 |
| 小节 | 16 |
| 标注音 | 88 |
| 速度标记 | Andante（♩=72） |
| 定弦 | Standard E（capo 0） |

## 文件

- `sor-b-minor-study.musicxml`
- `sor-b-minor-study.annotation.json`
- 本 README

## 来源与转录

- 本文件：**手工教学改编（didactic arrangement，after Sor）**，不冒充某个具体
  Op. 编号。严格说，这是一首按 Sor 语汇写的**原创教学练习（style study）**，
  不是任何一首已知 Sor 作品的转录；`composer` 写 Fernando Sor 表示风格来源。和声骨架 `Bm–G–D–A–Em–F#–Bm`（第 7 小节旋律 E 构成 F#7）；用 5 弦横按、开放把位与一次
  七品高把位旋律组成 16 小节练习。
- `transcription.status = not_collated_with_primary_source`：音高走向为项目原创，
  不是任何一首 Sor 练习曲的逐音复制。
- 第 5 小节 B2 跨拍延音、第 15 小节 F#4→G4 击弦是编辑性写法。

## 技术点

| 技术点 | 是否覆盖 |
|---|---|
| 空弦 | ✓ |
| 全横按 | ✓ S5Bm：1 指 2 品，跨 1–5 弦（Bm）；S5F7：1 指 2 品，跨 1–6 弦（F# 大三和弦；第 7 小节旋律 E 构成 F#7） |
| 换把 | ✓ `move_count=14`，含 2→7 把的大跳 |
| 高把位 | ✓ B4 在 1 弦 7 品；`position` 到 7 |
| 击弦（hammer-on） | ✓ 第 15 小节 F#4→G4（1 指→2 指，同弦同把位） |
| 延音 | ✓ 第 5 小节 B2 跨拍延音（起点 is_hold） |
| 休止 | ✓ 第 15 小节末拍 |
| 和弦 | ✓ 3–4 音 |
| 右手 p/i/m/a | ✓ |

## 标注统计

- assignment：88（另有 1 个纯延音终点 + 1 个休止，无 assignment）
- `move_count`：14，`max_span`：2，`barre_count`：2
- 连音：1（hammer_on）；延音起点：1；休止：1
- 覆盖标签：`open_strings`, `full_barre`, `position_shift`, `high_position`,
  `hammer_on`, `tie`, `rest`, `chord`, `right_hand_pima`

## 校验

```bash
python3 core-test/golden/check_golden.py --piece sor-b-minor-study
```

结果：通过（88/88 音高一致；横按/击弦/延音一致；同弦冲突 0）。

## 已知不确定

- 标题只写「Estudio en Si menor (after Sor)」，不冒充具体 Op. 编号；音高走向为项目原创。
- 第 2/8/13 小节 B4（1 弦 7 品）用 4 指、把位记 4；也可以用 1 指记 7 品。
  这是 §9.3 的第 6 个问题，应作为第 2 候选补入。
- 第 5 小节 B2 延音与第 15 小节 F#4→G4 击弦是编辑性写法。
- 第 15 小节末拍休止是刻意加入的，用来验证「休止无 assignment」；原曲不一定如此。

## 许可

原作品为公有领域。本 MusicXML 改编与标注 JSON 为项目原创，随仓库以
Apache-2.0 发布。未使用任何现代校订版的排版或指法。
