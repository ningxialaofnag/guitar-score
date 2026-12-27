# D-053 留出集锁定（HELD-OUT LOCK）
- **锁定时间**：2026-12-27 10:50 +0800（主项目线 lead 建立）
- **状态**：`LOCKED`（不可改；见下「变更政策」）
- **规则**：对 63 个系统 `app_system_id` 计算 `sha256('D053-HELDOUT-v1|' + app_system_id)`，升序取前 10 个。
  - 种子 `D053-HELDOUT-v1` 在任何评分/训练之前写定；规则可复现（脚本随附）。
- **机器可读**：`HELDOUT-LOCK-D053.json`（含每个系统 hash、页码、事件数、标记数、split）
- **内容**：63 系统中锁 10 个 held-out，永不参与训练、永不用于调参；其余 53 个为 train。
- **覆盖**：10 个系统分布在 9 页（p000, p002, p004, p005, p006, p007, p008, p010, p011）；事件真值 493 条、标记真值 125 条。
- **train 侧**：事件真值 2863 条、标记真值 811 条。

## 留出集 10 个系统
| # | app_system_id | 页(p 从1起) | 事件真值 | 标记真值 | hash 前缀 |
|---|---|---|---|---|---|
| 1 | `p011-s03` | 12 | 60 | 9 | `055db24a8950…` |
| 2 | `p008-s04` | 9 | 40 | 18 | `06f760bd203e…` |
| 3 | `p004-s02` | 5 | 99 | 19 | `0edd4db0095c…` |
| 4 | `p005-s02` | 6 | 32 | 10 | `1033819dca3b…` |
| 5 | `p007-s04` | 8 | 29 | 4 | `119371a48c4c…` |
| 6 | `p000-s03` | 1 | 48 | 17 | `148203bddc4e…` |
| 7 | `p006-s03` | 7 | 44 | 5 | `193af9e7373e…` |
| 8 | `p007-s02` | 8 | 33 | 12 | `1d8f70b09330…` |
| 9 | `p010-s05` | 11 | 32 | 14 | `1e069438f27e…` |
| 10 | `p002-s04` | 3 | 76 | 17 | `1fc5bd566682…` |

## 约束（谁都必须遵守）
1. 这 10 个系统不得进入训练样本、不得用于任何阈值/权重/规则/参数调优、不得作为「改到通过为止」的评测量尺。
2. 它们只能作为最终考试（final exam）用：全量复评时单独报数，且**不驱动修改**；若发现缺陷，只登记 `DEFECTS.md`，不得据其调参。
3. 数据线导出训练样本时必须按本 lock 的 split 落盘：train 53 个系统 + held-out 10 个系统分目录，held-out 目录只读、单独标记 `HELDOUT-ONLY-NO-TRAIN`。
4. 任何人改 `HELDOUT-LOCK-D053.json` 的 held-out 名单都越界；变更须用户明确批准并新建 v2 锁（旧锁留档）。

## 诚实声明（必须一起读）
- 本锁自 2026-12-27 起生效。此前 D-053 精修（至 slice186）一直使用全部 936 条标记真值和 63 系统事件真值做迭代，「用真值驱动修 bug」已经发生过。
- 所以这 10 个系统对**过去**的迭代不再干净：留出集只能约束**从现在起**不再用于训练/调参。它给出的数字是「最终考试」读数，不是无偏泛化估计。

## 溯源
- `artifacts/final-acceptance-r203/aggregate-63-systems-visible-fields-r203.json` sha256 `3701f480cc6ff4891ae85397886bc4f1f85dfca8257256d3e21bc1bf90fb2292`
- `artifacts/after-slice168/all-pages-marking-truth-summary.json` sha256 `6c350e93ec09e8fb33aa5baa8e2e5d02333f2fc09aa89356fdfbe96429624305`
- 构建脚本：`artifacts/heldout-lock-2026-12-27/build_holdout_lock.py`

## 变更政策

Immutable. No lane may add/remove/replace held-out systems. Any change requires explicit user approval and a new lock version (v2) with an audit record.

（本文件由主项目线建立并持有；文档线/数据线/QA 线均只读。）
