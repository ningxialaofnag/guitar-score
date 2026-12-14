# Adelita (Mazurca) — 教学改编

| 项 | 内容 |
|---|---|
| 作曲家 | Francisco Tárrega（1852–1909） |
| 公有领域依据 | 作者逝世 1909 年，逾 70 年；作品本身为公有领域 |
| 原曲调性 / 拍号 | 3/4 玛祖卡；A 段 e 小调，B 段 E 大调（公开资料一致） |
| 本文件调性 / 拍号 | 3/4；第 1–8 小节 e 小调，第 9–16 小节 E 大调 |
| 小节 | 16 |
| 标注音 | 84 |
| 速度标记 | Mazurka（♩=75） |
| 定弦 | Standard E（capo 0） |

## 文件

- `tarrega-adelita-e-minor.musicxml`
- `tarrega-adelita-e-minor.annotation.json`
- 本 README

## 来源与转录

- 原作品：Tárrega《Adelita》（Mazurca），3/4，A 段 e 小调、B 段 E 大调。
  公开分析给出的 A 段和声骨架是 `Em–Am–B–B7–Am–B7–Em–B7`（每小节一个和弦），
  本文件保留这个骨架与「每小节低音 + 和弦 + 高声部旋律」的织体。
- 本文件：**手工教学改编**。旋律与低音是改写的，**不是原谱复刻**；
  原曲的 AABBA 反复结构在本文件里简化为 A+B 各 8 小节（首批五首不含反复）。
- `transcription.status = not_collated_with_primary_source`。
- 第 3 小节 B 大调 5 弦横按、第 10/14 小节 A 大调 3 弦小横按、第 13 小节
  F#4→G#4 滑音，都是标注者的编辑选择。

## 技术点

| 技术点 | 是否覆盖 |
|---|---|
| 空弦 | ✓ |
| 全横按 | ✓ AdB2：1 指 2 品，跨 1–5 弦（B 大调） |
| 部分横按 | ✓ AdA2：1 指 2 品，跨 2–4 弦（A 大调） |
| 换把 | ✓ `move_count=16`，多处 |Δ|≥2 |
| 高把位 | ✓ B4 在 1 弦 7 品（`position=7`）、A4 在 5 品 |
| 滑音（slide） | ✓ 第 13 小节 F#4→G#4（1 指，同弦） |
| 和弦 | ✓ 每小节 3–4 音 |
| 右手 p/i/m/a | ✓ |
| 击勾弦 / 延音 | —（其他曲目覆盖） |

## 标注统计

- assignment：84
- `move_count`：16，`max_span`：2，`barre_count`：2
- 连音：1（slide）；延音：0；休止：0
- 覆盖标签：`open_strings`, `partial_barre`, `full_barre`, `position_shift`,
  `high_position`, `slide`, `chord`, `right_hand_pima`

## 校验

```bash
python3 core-test/golden/check_golden.py --piece tarrega-adelita-e-minor
```

结果：通过（84/84 音高一致；横按/滑音一致；同弦冲突 0）。

## 已知不确定

- A 段和声骨架来自公开分析，但具体声部/旋律走向未与原版校勘。
- 第 3 小节 B 大调 5 弦横按与第 10/14 小节 A 大调 3 弦小横按是标注者选择；
  也可以不用横按（用 2/3/4 指按同品），需要专家决定推荐哪条。
- 第 13 小节 F#4→G#4 滑音是编辑性连音；原版是否如此未核。
- 本文件把原曲 AABBA 简化为 A+B，不含反复；这是首批五首的共同限制。

## 许可

原作品为公有领域。本 MusicXML 改编与标注 JSON 为项目原创，随仓库以
Apache-2.0 发布。未使用任何现代校订版的排版或指法。
