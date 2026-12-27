# scores/ —— 首批五首索引

> 每首一个目录项：MusicXML（输入）+ 标注 JSON（答案）+ README（来源/许可/技术点）。
> 标注协议见 [`../ANNOTATION.md`](../ANNOTATION.md)；校验器见 [`../check_golden.py`](../check_golden.py)。

## 五首

| # | slug | 作品 | 作曲家 | 生卒 | 调性/拍号 | 小节 | 标注音 | 技术点侧重 |
|---|---|---|---|---|---|---|---|---|
| 1 | `sor-op60-no1-c-major` | Estudio en Do mayor (Op. 60 No. 1) | Fernando Sor | 1778–1839 | C / 4/4 | 16 | 64 | 开放把位、空弦、pima |
| 2 | `giuliani-op1-no1-c-major` | Estudio de arpegios (Op. 1, Parte I, No. 1) | Mauro Giuliani | 1781–1829 | C / 4/4 | 16 | 64 | 右手琶音组合、2 弦小横按 |
| 3 | `tarrega-lagrima-e` | Lágrima (Preludio) — 教学改编 | Francisco Tárrega | 1852–1909 | E / 3/4 | 16 | 69 | 高把位、5 品全横按、滑音、勾弦、延音 |
| 4 | `tarrega-adelita-e-minor` | Adelita (Mazurca) — 教学改编 | Francisco Tárrega | 1852–1909 | e / 3/4 | 16 | 84 | 全/部分横按、高把位、换把、滑音、和弦 |
| 5 | `sor-b-minor-study` | Estudio en Si menor (after Sor) — 教学改编 | Fernando Sor | 1778–1839 | b / 4/4 | 16 | 88 | 5/6 弦全横按、7 把旋律、击弦、延音、休止 |

合计 **80 小节 / 369 个标注音**。

## 公有领域

五首的作曲家均逝世逾 70 年（1839 / 1829 / 1909），作品本身为公有领域。
MusicXML 转录与标注 JSON 是项目原创，随仓库以 Apache-2.0 发布。
每首 README 写明「手工转录/教学改编」的具体范围；**没有一首声称是校勘版**。

## 覆盖矩阵

| 标签 | 1 | 2 | 3 | 4 | 5 |
|---|---|---|---|---|---|
| 空弦 `open_strings` | ✓ | ✓ | ✓ | ✓ | ✓ |
| 全横按 `full_barre` | — | — | ✓ | ✓ | ✓ |
| 部分横按 `partial_barre` | — | ✓ | — | ✓ | — |
| 换把（≥2 品）`position_shift` | — | —* | ✓ | ✓ | ✓ |
| 高把位（≥5 把）`high_position` | — | — | ✓ | ✓ | ✓ |
| 击弦 `hammer_on` | — | — | — | — | ✓ |
| 勾弦 `pull_off` | — | — | ✓ | — | — |
| 滑音 `slide` | — | — | ✓ | ✓ | — |
| 延音 `tie` | — | — | ✓ | — | ✓ |
| 和弦 `chord` | — | — | ✓ | ✓ | ✓ |
| p/i/m/a `right_hand_pima` | ✓ | ✓ | ✓ | ✓ | ✓ |

\* 第 2 首有小横按造成的 0↔1 把位变化（`move_count=2`），但 |Δ|=1 是枢轴，
不计入「换把 ≥2 品」覆盖标签。

## 已知共同限制（下一批再补）

- 全部 16 小节，没有 32 小节的长曲；
- 无反复/一二房（避免 `linear_index` 二义性）；
- 无多声部（首批均单声部 + 和弦）；
- 无装饰音、无特殊定弦/capo、无 5–6 音扫弦；
- 均为手工转录/教学改编，未与初版逐音校勘；
- 尚无演奏者双人复核（全部 `pending_expert_review`）。

## 每首的 README

- [sor-op60-no1-c-major.README.md](sor-op60-no1-c-major.README.md)
- [giuliani-op1-no1-c-major.README.md](giuliani-op1-no1-c-major.README.md)
- [tarrega-lagrima-e.README.md](tarrega-lagrima-e.README.md)
- [tarrega-adelita-e-minor.README.md](tarrega-adelita-e-minor.README.md)
- [sor-b-minor-study.README.md](sor-b-minor-study.README.md)
