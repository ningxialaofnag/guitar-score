# homr 许可核查（T-0008 / P0，2026-12-14）

> 来源（2026-12-14 取自 `liebharc/homr` 默认分支 `main`）：
> - <https://github.com/liebharc/homr/blob/main/LICENSE>（AGPL-3.0 全文）
> - <https://github.com/liebharc/homr/blob/main/LICENSE_EXCEPTION.md>（app permission 原文，见下）
> - <https://github.com/liebharc/homr/blob/main/LICENSE_WEIGHTS.md>（模型权重许可）
> - <https://github.com/liebharc/homr/blob/main/LICENSE_FAQ.md>（FAQ，含训练数据清单）
>
> 本文件是工程侧记录；许可义务按 AGPL-3.0 + app permission 与 CC BY-SA 4.0 条款执行，
> 不另设外部法务书面确认（2026-12-16 用户决定）。

## 1. 结论（先说人话）

- **不需要把整个项目改成 AGPL。** homr 的 `homr/` 代码在 AGPL-3.0 之外附了 §7 additional permission
  （homr app permission）：可以让我们的 Apache-2.0 代码（"Independent Modules"）与 homr Library
  组合分发，条件只有两条：
  1. **从 `homr/` 拷贝或修改的代码**（包括 Kotlin 移植里逐段翻译自它的部分）继续按
     AGPL-3.0 + 本例外 发布，并提供对应源码；
  2. 产品在显著法律声明位置（About/credits 页）展示
     `Uses homr (https://github.com/liebharc/homr), licensed under AGPL-3.0`。
- 但注意第 2 条对「Independent Module」的定义：**代码只要从 `homr/` 搬出或改写，就仍算
  homr Library 的一部分**（"Code that is moved or copied out of the homr Library remains part of
  the homr Library"）。也就是说：如果把 homr 的推理代码搬进我们新增的模块或 Kotlin 类，
  **那些文件**必须保留 AGPL-3.0 + app permission，不能按 Apache-2.0 发布；只是整个 App
  的其余部分可以继续 Apache-2.0。作者 2026-12-15 已确认接受「仓库里 Apache-2.0 主体 +
  AGPL-3.0 的 homr 派生文件」并批准开始 P2（原话与执行记录见 §4）。
- **训练代码 `training/` 不在 app permission 范围内**，只有 AGPL-3.0；我们不需要搬训练代码，
  不微调权重就不碰。
- **模型权重是 CC BY-SA 4.0**（不是 AGPL）：未修改权重可直接随闭源/开源应用分发，需署名
  `homr model weights by the homr contributors, https://github.com/liebharc/homr, licensed under CC BY-SA 4.0`；
  允许转格式；微调/再分发衍生权重须同许可公开；不得加阻止用户按许可使用权重的技术措施。
- **训练数据许可**（FAQ）：DeepScoresV2 CC BY 4.0；OpenScore Lieder CC0；GrandStaff 在 HF 标 MIT；
  PDMX `no_license_conflict` 子集；照片数据 CC BY-SA 4.0；ImageNet 预训练骨干条款未定。
  FAQ 明确说模型许可不能赋予超过训练数据许可的权利，商用前需自行评估。**列为对外发布前确认项**。
- P0/P1 阶段只是本地评测与外部 CLI 调用，没有把 homr 代码并进业务模块；P2 已开始按上面的
  两条落实（许可头、声明、源码义务），当前已落的派生文件见 `core/omr/LICENSE-HOMR.md`。

## 2. `LICENSE_EXCEPTION.md` 原文（逐字）

来源：<https://raw.githubusercontent.com/liebharc/homr/main/LICENSE_EXCEPTION.md>

```markdown
# homr app permission

Additional permission under section 7 of the GNU Affero General Public License,
version 3 ("AGPL").

The copyright holders of homr grant the following permission in addition to the
AGPL.

## Scope

This permission applies only to the source code in the `homr/` directory, called
the "homr Library" below.

It does not apply to:

- the training code in `training/` and all other files outside `homr/`, which are
  licensed under the AGPL only;
- the model weights, which are licensed under CC BY-SA 4.0, see
  [LICENSE_WEIGHTS.md](LICENSE_WEIGHTS.md);
- code in `homr/` that comes from third parties under other licenses, as marked in
  its files. It keeps its own license.

## 1. Permission

You may combine the homr Library with Independent Modules and convey the
combination. You may license the Independent Modules under terms of your
choice, provided that:

a. The homr Library, including all your changes to it, remains licensed under
   the AGPL with this permission, and you provide its Corresponding Source as
   AGPL section 6 requires.
b. The combination shows "Uses homr (https://github.com/liebharc/homr),
   licensed under AGPL-3.0" in its Appropriate Legal Notices, for example on an
   About or credits screen. If the combination has no user interface, the
   notice goes into its documentation.

## 2. Independent Module

An Independent Module is code that contains no part of the homr Library, copied
or changed, and that uses the homr Library only by calling it. Code that is
moved or copied out of the homr Library remains part of the homr Library.

## 3. Network use

AGPL section 13 still applies to the homr Library. If you change it and users
interact with it over a network, you must offer them the Corresponding Source of
your changed homr Library. That Corresponding Source does not include the
Independent Modules.

## 4. Removing this permission

As AGPL section 7 allows, you may remove this permission from your copies. Those
copies are then licensed under the AGPL only.
```

## 3. `LICENSE_WEIGHTS.md` 原文（逐字）

来源：<https://raw.githubusercontent.com/liebharc/homr/main/LICENSE_WEIGHTS.md>

```markdown
# Model weights license

The homr model weights are licensed under the
[Creative Commons Attribution-ShareAlike 4.0 International License](https://creativecommons.org/licenses/by-sa/4.0/legalcode)
(CC BY-SA 4.0).

This covers the weight files that `homr --init` downloads, in every format we
publish (PyTorch, ONNX, fp16).

## Attribution

Credit the weights as:

> homr model weights by the homr contributors, https://github.com/liebharc/homr,
> licensed under CC BY-SA 4.0

## Our intent

This section explains how we read the license. It adds no terms to it.

- Fine-tuned weights, and other weights based on ours, are adapted material. If
  you share them, share them under CC BY-SA 4.0.
- Shipping the unchanged weights inside an app doesn't make the app adapted
  material. The app may keep its own license.
- Converting the weights to another format is allowed.
- CC BY-SA 4.0 forbids technical measures, such as encryption, that keep
  recipients from using the weights as the license allows.

## Training data

The license can't grant more rights than the training data allows. The training
datasets and their licenses are listed in [LICENSE_FAQ.md](LICENSE_FAQ.md#model-weights).

## Earlier releases

Weights released before this license change were published under the AGPL-3.0.
They are now also available under CC BY-SA 4.0.
```

## 4. 我们这边的执行口径（作者 2026-12-15 已确认）

> 作者 2026-12-15 原话：「许可混排我接受：主体 Apache-2.0 + 从 homr 移植的部分保持 AGPL 并写声明。P2 可以开始。」
> 因此下面第 1、2 条的「独立模块」按实际落地调整：允许把 AGPL-3.0 派生的 Kotlin 文件放进仓库，
> 但每个文件必须有 AGPL 许可头/归属，并单独成目录（与 Apache-2.0 文件可区分）。

1. **不搬任何 homr 代码进 `core/omr` 等业务模块**；如 P1 验证通过、决定采用，则所有从 homr
   拷贝/翻译得到的代码集中放进新模块（建议 `tools/omr-homr` 或后续独立的
   `omr-engine-homr` 模块），每个文件保留 AGPL-3.0 + app permission 许可头，并在仓库
   附带本例外全文与对应源码。
2. **独立模块（Apache-2.0 代码）只通过调用接口使用它**，不把 homr 代码内联进去；
   仓库根 `LICENSE`（Apache-2.0）对 homr 派生文件作显著例外说明，避免许可混淆。
3. App 内 About/许可页加两条声明：
   - `Uses homr (https://github.com/liebharc/homr), licensed under AGPL-3.0`
   - 权重 CC BY-SA 4.0 署名（以 `LICENSE_WEIGHTS.md` 指定文字为准）。
4. 模型：分发官方未修改 ONNX（可转格式），按 CC BY-SA 署名；微调后的权重按 CC BY-SA 公开。
   权重文件不进 git，随构建/发布产物或首次启动下载（与现有模型分发策略一致）。
5. 许可执行（2026-12-16 用户决定：不设外部法务书面确认阻塞）：
   - 「Apache-2.0 主体 + 少数 AGPL-3.0 派生文件」的混合仓库分发方式：作者 2026-12-15 已确认接受；
   - AGPL-3.0（含 homr app permission）与 CC BY-SA 4.0 的条款本身就是许可，照做即合规：
     About/许可页写清 Uses homr（带仓库链接）、许可名称、我们的修改；仓库保留
     `core/omr/LICENSE-HOMR.md` 与 `core/omr/LICENSE-AGPL-3.0.txt`；应用包 `Licenses/`
     随附两份原文；移植代码与修改按 AGPL-3.0-or-later 公开源码；
   - 训练数据条款（ImageNet 预训练骨干、GrandStaff 来源）与 App Store/TestFlight 的
     源码提供方式按上述条款自查执行，不再等待外部法律意见。
