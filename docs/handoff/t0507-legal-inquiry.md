# T-0507 法务咨询：homr 许可与对外分发

日期：2026-12-16　｜　项目：古典吉他智能谱务系统（guitar-score）
仓库：<https://gitee.com/pcmsc/guitar-score>（公开；GitHub 镜像：<https://github.com/ningxialaofnag/guitar-score>）

> 这是一份请法务/知识产权律师确认事实与义务的说明，**不是法律意见**。
> 可以直接把本文件作为邮件附件；需要时也可以只发正文里的两个问题。

## 给法务的两个问题

1. **训练数据条款的传导风险**：homr 代码许可为 AGPL-3.0，模型权重为 CC BY-SA 4.0，
   但权重训练数据包含 ImageNet 预训练骨干、DeepScoresV2、OpenScore、GrandStaff、PDMX、
   照片数据等（详见 §3）。权重许可不能授予超过训练数据许可的权利。
   在免费正式分发、以及将来可能收费/商业化的两种场景下，**我们能否随 App 分发这 6 个未修改的
   ONNX 权重？** 是否存在必须提前处理的额外义务或无法消除的风险？如果需要替换权重或增加声明，
   请给出最低必要动作。
2. **分发渠道对 AGPL 源码提供方式的要求**：App 通过 Apple App Store / TestFlight
   （以及后续 Android 应用商店）分发，内部含从 homr 翻译/拷贝的 Kotlin 代码，并按 AGPL-3.0 +
   homr app permission 发布。我们目前的做法是：公开仓库提供对应源码、文件带 AGPL 许可头、
   App 的「关于与许可」页展示指定声明（见 §2）。**这样是否已满足 AGPL-3.0 第 6 条及
   homr app permission 的要求？** 在 App Store / TestFlight 等渠道，是否还需要在 App 内、
   商店描述、安装包或更新页提供源码链接/源码包/书面提供承诺？另外，识别完全在设备本地离线运行，
   用户不通过网络与 homr 代码交互；如果以后增加云端识别，第 13 条的义务会如何变化？
   **请一并确认 Apple 商店/TestFlight 的分发条款与 DRM（如 FairPlay）是否与 AGPL-3.0
   及其 app permission 兼容；如果不兼容，存在哪些可行的分发路径（例如仅 TestFlight、官网直装、
   或取得额外许可）。** 同样，CC BY-SA 4.0 对权重禁止附加技术措施，商店 DRM 是否会被视为
   此类措施，也请明确。

请对每一项给出「可以」「不可以」或「需要采取以下动作」的明确结论，邮件回复即可。

## 1. 项目与使用方式

- 产品是 iOS/iPadOS 与 Android 的 Paper-to-score 应用：用户导入乐谱图片/PDF，本机做光学乐谱识别
  （OMR），生成 MusicXML，供校对、看谱和指法使用。
- 识别引擎为 **homr 1.0.0**（<https://github.com/liebharc/homr>，作者 liebharc；本项目未修改上游代码）。
- 实现方式：
  - 把 homr 1.0.0 的 `homr/` 管线按 Python 参考实现移植为 Kotlin。派生文件集中在
    `core/omr/src/*/kotlin/com/guitarscore/core/omr/homr/`，共 33 个主源文件；每个文件带
    `SPDX-License-Identifier: AGPL-3.0-or-later` 和 homr app permission 声明。
  - 随 App 分发 **6 个官方、未修改的 ONNX 权重**：`segnet.onnx`、`encoder.onnx`、`decoder.onnx`、
    `staff_relations.onnx`、`staff_pieces.onnx`、`numbers.onnx`（不是从上游下载而是打包进安装包；
    本机/CI 只做拷贝，不做微调或再训练）。
  - 没有搬运 homr 的 `training/` 训练代码；没有微调或再训练权重。
  - 仓库根许可是 Apache-2.0；homr 派生文件按 AGPL-3.0 + homr app permission 单独成目录并声明；
    仓库附 AGPL-3.0 全文、homr app permission 全文与权重声明（`core/omr/LICENSE-HOMR.md`）。
- 分发计划：先在内部试用；正式阶段计划**免费**对外分发，通过 TestFlight / App Store 发 iOS 版，
  Android 版通过应用商店或直接 APK 分发；不排除未来商业化。请分别就免费正式分发与商业化两种场景
  给出结论；如果两种场景风险不同，请分开写。
- 当前版本已经在 App「设置 → 关于与许可」页展示：
  - `Uses homr (https://github.com/liebharc/homr), licensed under AGPL-3.0`
  - `homr model weights by the homr contributors, https://github.com/liebharc/homr, licensed under CC BY-SA 4.0`
  - AGPL 例外与权重许可的关键说明、本机模型清单。

## 2. 已落实的源码与声明安排

| 事项 | 当前做法 |
|---|---|
| 派生源码 | 33 个 Kotlin 主文件 + 测试集中在 `core/omr/.../homr/`，均有 AGPL-3.0-or-later + app permission 许可头 |
| 对应源码 | 公开仓库 <https://gitee.com/pcmsc/guitar-score>（GitHub 镜像同源）包含构建脚本、许可文本、说明与全部源码；发布包为对应提交 |
| 许可文本 | `LICENSE`（Apache-2.0）、`core/omr/LICENSE-HOMR.md`（AGPL 例外、权重声明、映射说明）、`core/omr/LICENSE-AGPL-3.0.txt` |
| App 声明 | 「关于与许可」页展示 §1 的两条指定署名与关键说明 |
| 对上游作者的说明 | 2026-12-15 作者明确接受「主体 Apache-2.0 + 从 homr 移植的部分保持 AGPL 并写声明」的安排，并同意开始移植 |
| 上游训练代码 | 未拷贝、不随包、不参与构建 |
| 权重 | 6 个官方 ONNX，未修改；按 CC BY-SA 4.0 署名；不进入 git，只在发布/构建产物中 |

## 3. 训练数据（据 homr `LICENSE_FAQ.md`，2026-12-16 复核）

| 组件 | 训练数据 | 来源声明的许可 |
|---|---|---|
| 分割模型（`segnet_*`） | DeepScoresV2 | CC BY 4.0 |
| Transformer（`encoder` / `decoder`） | OpenScore Lieder / OpenScore StringQuartets（合入 Lieder） | CC0 |
| 同上 | GrandStaff（grfia 下载；Hugging Face 副本标 MIT） | 下载源未声明；HF 元数据标 MIT |
| 同上 | PDMX `no_license_conflict` 子集 | 数据集 CC BY 4.0；子集为 MuseScore 元数据一致标为公版的乐谱 |
| 同上 | homr-photo-pages 的手机照片（印刷音乐被擦除替换为 Lieder 曲目；用 MIT 的 UVDoc 构建） | CC BY-SA 4.0 |
| 预训练起点 | ImageNet 骨干：`convnext_tiny`（timm）与 `resnet18`（segmentation_models.pytorch） | ImageNet 条款允许非商业研究使用；是否传导到由其训练的权重「尚无定论」 |

上游 FAQ 原文（节选）：权重为 CC BY-SA 4.0，可以随闭源应用分发未修改权重并署名，
但「许可不能授予超过训练数据所允许的权利。数据集许可是否会传导到在其上训练的权重，
是一个开放的法律问题。」（<https://github.com/liebharc/homr/blob/main/LICENSE_FAQ.md>）

我们已做的与训练数据相关的处理：
- 未微调、未再训练，使用官方未修改权重；按 CC BY-SA 4.0 署名；
- 不复制、不分发训练数据；不包含 homr 的 `training/` 代码；
- 项目主体代码 Apache-2.0，homr 派生代码按 AGPL-3.0 + app permission 公开；
- 不添加阻止用户行使 CC BY-SA 权利的技术措施。

## 4. 希望得到的结论格式

1. 问题 1：对 6 个权重「可分发 / 不可分发 / 需采取哪些动作」；
   对「免费正式分发」与「商业化」分别说明；若存在不可消除的风险，请说明风险等级与建议。
2. 问题 2：对 App Store / TestFlight（及 Android 应用商店）渠道，当前「公开仓库 + App 声明」
   是否满足 AGPL 源码义务；如不满足，请列出需要补充的具体位置和形式（App 内源码入口、
   商店元数据、安装包内声明、书面提供承诺等），以及离线/联网两种运行方式下第 13 条的处理；
   并说明商店条款/DRM 与 AGPL、CC BY-SA 的兼容性及替代分发路径。
3. 对 §2 混合许可安排是否有额外修改要求；如需修改许可声明/文件，请给出建议文本。

## 5. 现有材料

- `docs/handoff/omr-homr-license.md`：上游许可原文摘录、逐项结论与执行口径。
- `core/omr/LICENSE-HOMR.md`：本项目对 homr 派生文件的许可说明与映射。
- `tools/omr-corpus/fetch_homr_models.py`：6 个 Official ONNX 权重及校验信息。
- `docs/handoff/omr-homr-plan.md`：选型与移植计划。
- App「设置 → 关于与许可」页：当前实际展示给用户的声明。
