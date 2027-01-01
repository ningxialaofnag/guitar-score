# homr 派生文件的许可与声明（T-0008 P2）

本仓库主体（包括 `core/omr` 中未标明 homr 派生来源的文件）按根目录 `LICENSE` 的 CC BY-NC 4.0（禁止商业用途）发布。

从 [homr](https://github.com/liebharc/homr)（AGPL-3.0，附 **homr app permission**）拷贝、翻译或
改写出来的文件，仍属于 homr 定义的 "homr Library"，**不按 CC BY-NC 4.0 发布**，而按
AGPL-3.0 + homr app permission 发布：

- AGPL-3.0 全文：[`LICENSE-AGPL-3.0.txt`](LICENSE-AGPL-3.0.txt)（或上游
  <https://github.com/liebharc/homr/blob/main/LICENSE>）；
- app permission 全文：见 `docs/handoff/omr-homr-license.md`，上游为
  <https://github.com/liebharc/homr/blob/main/LICENSE_EXCEPTION.md>。

这些派生文件在源码中用以下头标识：

```
SPDX-License-Identifier: AGPL-3.0-or-later
Additional permission: homr app permission (this directory's LICENSE-HOMR.md)
```

## 对应源码与声明义务（P2 实装时必须一起落地）

1. 凡从 homr 派生/翻译的文件及其修改，继续按 AGPL-3.0 + app permission 公开对应源码；
2. App 的 About/许可页必须展示：
   - `Uses homr (https://github.com/liebharc/homr), licensed under AGPL-3.0`
   - 模型权重（未修改的官方 ONNX，CC BY-SA 4.0）署名：
     `homr model weights by the homr contributors, https://github.com/liebharc/homr, licensed under CC BY-SA 4.0`
3. 训练代码（`training/`）不在 app permission 范围内，本仓不搬、不包含；
4. 作者 2026-12-15 已接受「主体 Apache-2.0 + 从 homr 移植的部分保持 AGPL-3.0 并写声明」的方案，
   记录见 `docs/handoff/omr-homr-license.md` §4；2027-01-01 主体许可已改为
   CC BY-NC 4.0（禁止商业用途），homr 派生部分仍保持 AGPL-3.0 + app permission。

## 当前已落地的派生文件

- `src/commonMain/kotlin/com/guitarscore/core/omr/homr/`：homr 1.0.0 的 Kotlin 移植（进行中）。
  首个文件 `HomrVocabulary.kt` 翻译自 `homr/transformer/vocabulary.py` 的词表构造部分。
- 模型权重不放 git；分发时随包或首次启动下载，文件名与 SHA-256 见
  `docs/handoff/omr-engine-benchmark.md` §1.1。

> 本文件是工程记录，不是法律意见；对外商用前仍需法务确认训练数据条款。
