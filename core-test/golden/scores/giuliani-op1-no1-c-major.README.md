# Estudio de arpegios en Do mayor (Op. 1, Parte I, No. 1)

| 项 | 内容 |
|---|---|
| 作曲家 | Mauro Giuliani（1781–1829） |
| 公有领域依据 | 作者逝世 1829 年，逾 70 年；作品本身为公有领域 |
| 调性 / 拍号 | C 大调 / 4/4 |
| 小节 | 16 |
| 标注音 | 64 |
| 速度标记 | Allegretto（♩=88） |
| 定弦 | Standard E（capo 0） |

## 文件

- `giuliani-op1-no1-c-major.musicxml`
- `giuliani-op1-no1-c-major.annotation.json`
- 本 README

## 来源与转录

- 原作品：Giuliani Op. 1 第一部分「120 条右手琶音练习」。公开资料一致记载其
  固定 I–V7–I 和声（C 大调），用来训练右手组合。
- 本文件：**手工转录（教学简化版）**。取 C 大调、16 小节，用 C/G7/Am/F/Dm
  与四条 p/i/m/a 琶音组合重写；**不是 120 条中某一条的逐音复制**。
- F 和弦用 1 品 2 弦小横按（部分横按），是本项目的教学选择。
- `transcription.status = not_collated_with_primary_source`。

## 技术点

| 技术点 | 是否覆盖 |
|---|---|
| 空弦 | ✓ |
| 部分横按 | ✓（F1p：1 指 1 品，跨 1–2 弦） |
| 右手 p/i/m/a 组合 | ✓（p-i-m-a、p-m-i-a、p-a-m-i、p-i-a-m 等） |
| 换把 | |Δ|=1 的枢轴，不计入「换把 ≥2 品」标签；`move_count=2` |
| 全横按 / 高把位 | — |
| 击勾弦 / 滑音 / 延音 | — |

## 标注统计

- assignment：64
- `move_count`：2（小横按与开放把位之间的 0↔1），`max_span`：0，`barre_count`：1
- 连音：0；延音：0；休止：0
- 覆盖标签：`open_strings`, `partial_barre`, `right_hand_pima`

## 校验

```bash
python3 core-test/golden/check_golden.py --piece giuliani-op1-no1-c-major
```

结果：通过（64/64 音高一致；横按组 F1p 一致；同弦冲突 0）。

## 已知不确定

- 原书 120 条练习的具体音型未逐条核对；本文件是按同一和声骨架编写的教学练习。
- F 小横按的 `position` 记 1（把位上的手型）而不是 0（开放把位）。若专家认为
  1 品小横按仍属开放把位，`move_count` 应改为 0；这是 §9.3 的第 3 个问题。
- 右手默认分工 S5 把 4 弦归 p；有些学派 4 弦用 i。

## 许可

原作品为公有领域。本 MusicXML 转录与标注 JSON 为项目原创，随仓库以
Apache-2.0 发布。未使用任何现代校订版的排版或指法。
