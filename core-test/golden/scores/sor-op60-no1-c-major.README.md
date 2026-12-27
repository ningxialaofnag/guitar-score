# Estudio en Do mayor (Op. 60 No. 1)

| 项 | 内容 |
|---|---|
| 作曲家 | Fernando Sor（1778–1839） |
| 公有领域依据 | 作者逝世 1839 年，逾 70 年；作品本身为公有领域 |
| 调性 / 拍号 | C 大调 / 4/4 |
| 小节 | 16 |
| 标注音 | 64 |
| 速度标记 | Moderato（♩=76） |
| 定弦 | Standard E（capo 0） |

## 文件

- `sor-op60-no1-c-major.musicxml` —— 谱面输入，不含指法
- `sor-op60-no1-c-major.annotation.json` —— 黄金集标注
- 本 README —— 来源、许可、覆盖点、不确定性

## 来源与转录

- 原作品：Sor《25 Leçons progressives》Op. 60 No. 1。公开资料一致记载为
  C 大调、4/4、16 小节、单一旋律线、无横按。
- 本文件：**手工转录（教学简化版，didactic transcription）**。用开放把位的
  分解和弦重写，保留原曲的调性、拍号、小节数与「无横按」的特征，
  **不是原版逐音复制**。
- `transcription.status = not_collated_with_primary_source`：未与初版校勘。
- 第 4/9/14 小节的 F 和弦去掉了高音 F4，以避免引入横按（原曲标注为无横按）。

## 技术点

| 技术点 | 是否覆盖 |
|---|---|
| 空弦 | ✓（E4/B3/G3/D3/A2/E2 全部出现） |
| 开放把位分解和弦 | ✓ |
| 右手 p/i/m/a | ✓ |
| 横按 / 换把 / 高把位 | —（留给其他四首） |
| 击勾弦 / 滑音 / 延音 | — |

## 标注统计

- assignment：64
- `move_count`：0，`max_span`：0，`barre_count`：0
- 连音：0；延音：0；休止：0
- 覆盖标签：`open_strings`, `right_hand_pima`

## 校验

```bash
python3 core-test/golden/check_golden.py --piece sor-op60-no1-c-major
```

结果：通过（64/64 音高一致；同弦冲突 0；左手 ≤4 指）。

## 已知不确定

- 原曲具体音高走向未与初版校勘；本文件是教学化改写，**不能作为演奏版**。
- F 和弦省略高音 F4 是教学选择，原版可能不是这个 voicing。
- 若复核者要求「逐音还原 Op. 60 No. 1」，本文件需要重写；当前定位是
  「同调性/同规模的开放把位练习」。

## 许可

原作品为公有领域。本 MusicXML 转录与标注 JSON 为项目原创，随仓库以
Apache-2.0 发布。未使用任何现代校订版的排版或指法。
