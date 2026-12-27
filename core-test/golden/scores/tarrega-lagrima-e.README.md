# Lágrima (Preludio) — 教学改编

| 项 | 内容 |
|---|---|
| 作曲家 | Francisco Tárrega（1852–1909） |
| 公有领域依据 | 作者逝世 1909 年，逾 70 年；作品本身为公有领域 |
| 原曲调性 / 拍号 | 3/4；A 段 E 大调，B 段 e 小调（公开资料一致） |
| 本文件调性 / 拍号 | 3/4；第 1–8 小节 E 大调，第 9–16 小节 e 小调 |
| 小节 | 16 |
| 标注音 | 69 |
| 速度标记 | Andante（♩=60） |
| 定弦 | Standard E（capo 0） |

## 文件

- `tarrega-lagrima-e.musicxml`
- `tarrega-lagrima-e.annotation.json`
- 本 README

## 来源与转录

- 原作品：Tárrega《Lágrima》（Preludio），3/4、16 小节、A–B–A 单三部；
  A 段 E 大调，B 段 e 小调。本文件保留这个调性布局与「高把位下行旋律 +
  空弦伴奏」的语汇。
- 本文件：**手工教学改编（didactic arrangement）**。旋律与伴奏是改写过的，
  **不是原谱复刻**；`transcription.status = not_collated_with_primary_source`。
- 第 7 小节低音 F#、第 13 小节 A 小调 5 品全横按、第 10 小节 D5→C5 滑音、
  第 15 小节 G4→F#4 勾弦，都是标注者的编辑选择。

## 技术点

| 技术点 | 是否覆盖 |
|---|---|
| 高把位 | ✓ 1 弦 12/11/10/9/8/7 品；`position` 到 12 |
| 全横按 | ✓ LagB5：1 指 5 品，跨 1–6 弦 |
| 换把 | ✓ `move_count=11`，多处 |Δ|≥2 |
| 空弦 | ✓ E2/B3/E4 伴奏 |
| 勾弦（pull-off） | ✓ 第 15 小节 G4→F#4（2 指→1 指，同弦同把位） |
| 滑音（slide） | ✓ 第 10 小节 D5→C5（1 指，同弦） |
| 延音 | ✓ 第 13 小节低音 A2 跨拍延音（起点 is_hold） |
| 和弦 | ✓ 第 13 小节 3–4 音 |
| 右手 p/i/m/a | ✓ |

## 标注统计

- assignment：69（另有 1 个纯延音终点，无 assignment）
- `move_count`：11，`max_span`：2，`barre_count`：1
- 连音：2（slide、pull_off）；延音起点：1；休止：0
- 覆盖标签：`open_strings`, `full_barre`, `position_shift`, `high_position`,
  `pull_off`, `slide`, `tie`, `chord`, `right_hand_pima`

## 校验

```bash
python3 core-test/golden/check_golden.py --piece tarrega-lagrima-e
```

结果：通过（69/69 音高一致；横按/滑音/勾弦/延音一致；同弦冲突 0）。

## 已知不确定（本批最没把握的一首）

- **最高疑点**：旋律/伴奏是按原曲调性与织体重写的教学版，不是原谱逐音；
  需要演奏者对照原版确认「这还算不算 Lágrima」。若否，标题应改为
  `Estudio en Mi (after Tárrega)` 或换曲。
- 第 7 小节低音 F# 是否应该保留？它让左手在低把位与高把位之间多一次移动。
- 第 13 小节 A 小调 5 品全横按：是否有更省力的 2 品/7 品替代？
- 第 10 小节 D5→C5 滑音与第 15 小节 G4→F#4 勾弦是编辑性连音；原版是否如此未核。
- 高把位旋律用 1 指按 12/11/10/9/8/7 品是标注者选择；演奏者可能用 2/3/4 指。

## 许可

原作品为公有领域。本 MusicXML 改编与标注 JSON 为项目原创，随仓库以
Apache-2.0 发布。未使用任何现代校订版的排版或指法。
