# 模型权重不进仓库

本目录下的 ONNX 权重与 SVM 权重**不提交到 git**。原因很简单：单页 OMR 的两个 UNet 权重合计 **109,216,219 B（104.2 MiB）**，加上 4 个 SVM 分类器共 **144,113,376 B（137.4 MiB）**。放进仓库会把 clone 体积直接撑到 130MB+，而且这些文件可以由下面的命令可重复地取回。

目录布局（`core/omr/models/`）：

```text
models/
├── FETCH.md                 # 本文件
├── .gitignore               # 忽略 *.onnx / *.model
├── unet_big/
│   ├── model.onnx           # 70,767,752 B  来自 1st_model.onnx
│   ├── arch.json            # 85,942 B      Keras 结构（训练/溯源用，推理不需要）
│   └── metadata.pkl         # 100 B         旧版 shape 元数据（推理不需要）
├── seg_net/
│   ├── model.onnx           # 38,448,467 B  来自 2nd_model.onnx
│   ├── arch.json            # 69,254 B
│   └── metadata.pkl         # 99 B
└── sklearn_models/
    ├── clef.model           # 2,445,079 B
    ├── rests.model          # 6,391,054 B
    ├── rests_above8.model   # 17,383,144 B
    └── sfn.model            # 8,677,880 B
```

## 1. 取两个 ONNX 模型

来源：<https://github.com/BreezeWhite/oemer/releases/tag/checkpoints>（发布日 2021-11-25，oemer 0.1.8 使用的就是这两个文件）。

```bash
cd core/omr/models
mkdir -p unet_big seg_net

curl -L --fail -o unet_big/model.onnx \
  https://github.com/BreezeWhite/oemer/releases/download/checkpoints/1st_model.onnx
curl -L --fail -o seg_net/model.onnx \
  https://github.com/BreezeWhite/oemer/releases/download/checkpoints/2nd_model.onnx
```

如果网络对 GitHub Release 的大文件不稳定（本机实测过 45KB/s 和 3MB/s 两种状态），可以按 4MB 分片下载后 `cat` 合并，或重试。文件大小必须精确等于上表，否则不要使用。

> Release 里还有 `1st_weights.h5`（70,977,288 B）和 `2nd_weights.h5`（38,570,576 B）。本目录**不下载**：onnxruntime 只用 `model.onnx`；`.h5` 只在 oemer 的 `--use-tf` TensorFlow 路径需要，移动端不用。

## 2. 取 arch.json / metadata.pkl / SVM 模型

这三个小文件和 4 个 SVM 都在 PyPI 的 `oemer==0.1.8` wheel 里：

```bash
TMP=$(mktemp -d)
python3 -m pip install --no-deps --target "$TMP" oemer==0.1.8
cp "$TMP"/oemer/checkpoints/unet_big/arch.json     core/omr/models/unet_big/
cp "$TMP"/oemer/checkpoints/unet_big/metadata.pkl  core/omr/models/unet_big/
cp "$TMP"/oemer/checkpoints/seg_net/arch.json      core/omr/models/seg_net/
cp "$TMP"/oemer/checkpoints/seg_net/metadata.pkl   core/omr/models/seg_net/
mkdir -p core/omr/models/sklearn_models
cp "$TMP"/oemer/sklearn_models/*.model             core/omr/models/sklearn_models/
rm -rf "$TMP"
```

`--no-deps` 很重要：oemer 的 `install_requires` 里写的是 `onnxruntime-gpu`，在 macOS 上装不上，而且我们只需要 wheel 里的数据文件。

## 3. 校验 SHA256

```bash
cd core/omr/models
shasum -a 256 \
  unet_big/model.onnx seg_net/model.onnx \
  unet_big/arch.json unet_big/metadata.pkl \
  seg_net/arch.json seg_net/metadata.pkl \
  sklearn_models/*.model
```

期望值（2026-12-14 实测，全部与 GitHub Release / PyPI wheel 的字节数一致）：

| 文件 | 字节 | SHA256 |
|---|---:|---|
| `unet_big/model.onnx` | 70,767,752 | `37512e858731096439746f60b377c049f07055b4a23ec6eb9a178ce92cfba174` |
| `seg_net/model.onnx` | 38,448,467 | `ed2e1a86ea75712ee6cdc740e96f7a36753543cf9bb980227c071c9256d9d82e` |
| `unet_big/arch.json` | 85,942 | `4d1c81ea4e3c2c379120afd9af9d33e4ac1fa3e3797ce1bd0dd88af4be223d20` |
| `unet_big/metadata.pkl` | 100 | `3e792857c2be583f3e774a0278c458d0c26908165a37f3b5fa3a4d1069a774fa` |
| `seg_net/arch.json` | 69,254 | `bc946ef5c5a72f5888540a66dbbdd175e81a2d9a5bb632475481c205fc05c937` |
| `seg_net/metadata.pkl` | 99 | `30807e33a339c7009411deb815e07f29d894c3e7a68141d76a6ba800abe0b21f` |
| `sklearn_models/clef.model` | 2,445,079 | `5ad9c21ed98242be117a69d01c8d92717c6546e89f3f0267e43e2a41a06cbfda` |
| `sklearn_models/rests.model` | 6,391,054 | `b079103783e6c6994b3f01bff722efceb72f43ffb2122068748caec936d6077f` |
| `sklearn_models/rests_above8.model` | 17,383,144 | `3deae5548686ccd77e4bcf88408ed9068d1f049b8f4d271a93fab6ba90a3af00` |
| `sklearn_models/sfn.model` | 8,677,880 | `9e85b4e974b2b9043a7944a8ef8346e66ee4c857488157241487c67b095682d2` |

## 4. 分发建议

- **不要把 `.onnx` / `.model` 提交到主仓库**，也不要依赖开发者本地已有文件。
- 正式产品建议把权重放 **GitHub Release / 对象存储 / CDN**，App 首次启动或构建时按需下载；iOS 也可以用 On-Demand Resources。
- 如果一定要在仓库内管理，用 **Git LFS**，并在 CI 里拒绝 `>10MB` 的普通 blob。
- 模型版本必须和 `oemer==0.1.8` 的 `checkpoints` tag 绑定；上游目前没有为权重发版号，升级前重新跑本目录的 SHA256 校验。

> 许可提醒：oemer 代码是 MIT，但第一个模型（`1st_model.onnx`）的训练数据是 CVC-MUSCIMA 派生的 `CvcMuscima-Distortions`，CVC-MUSCIMA 的使用条款是**非商用、仅研究**。在法务确认权重可以商用之前，不要把这两个权重打进商业发行包。详见 `docs/handoff/oemer-spike.md` 第 6 节。

## 5. 导出为 Kotlin 侧 GSVM 格式

4 个 `sklearn_models/*.model` 是 sklearn RBF-SVC 的 pickle dict，Kotlin 侧
（`core/omr/.../OmrSvm.kt`）用自定义的 GSVM 二进制格式推理，不再需要 sklearn/ONNX。
导出脚本 `core/omr/models/export_gsvm.py`（需要 `numpy` 与 `scikit-learn`）：

```bash
python -m venv /tmp/omrvenv && /tmp/omrvenv/bin/pip install numpy scikit-learn
/tmp/omrvenv/bin/python core/omr/models/export_gsvm.py \
  --models-dir core/omr/models/sklearn_models --out-dir /tmp/gsvm \
  --cases 64 --seed 12345 --verify
OMR_GSVM_FIXTURES=/tmp/gsvm JAVA_HOME=$(bash _ci/jdk-home.sh) \
  ./gradlew :core:omr:jvmTest --tests '*OmrSvmModelJvmFixtureTest*'
```

导出的 `.gsvm` 同样**不要提交**（与权重相同的许可限制）；格式与验证结果见
`docs/handoff/omr-symbols.md`。
