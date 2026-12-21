# S1 实现与验证记录（V21-101 / V21-102）

> 2026-12-22。只记录本轮**实际跑过**的结果。所有通过均来自合成夹具，真实清晰印刷 15 页标定仍属 V21-103，尚未完成，不能引用本轮声称阶段 P1 出口通过。

## 交付

- 纯 KMP 核心：`core/recognition/.../preprocess/S1PagePreprocessor.kt`、`Sha256.kt`、`GrayPng.kt`，参数在 `PreprocessConfig`。
- 纯 JVM 宿主：`tools/recognition-cli`（PDFBox 渲染 PDF、ImageIO 解码 PNG/JPEG；只做宿主 IO/解码，几何算法只在 KMP core）。
- 技能入口：`skills/score-image-prep/SKILL.md` 与 `scripts/prepare_page.py`（Python 标准库，只转发参数，不复制算法）。
- 未改 `contracts/recognition` 的 schema，未改旧 OMR/产品识别流程，未接入 UI/曲库。

## 已实现行为

1. 输入原文件字节的 SHA-256 写入 `source.file_hash`，原文件只读；`original_preserved=true`。
2. 质量门：分辨率、过暗、空白/低对比或过曝、拉普拉斯清晰度；拒收有可读 warnings 与至少一条 fail check；空白/无谱为 skipped+no_staff，不算失败。
3. 投影粗/细估斜；`|θ|<0.1°` 不重采样，`|θ|≤0.6°` 去斜，超限且确有谱表时 reject。
4. 行带检测、等间隔成组：恰好 5 行为系统；恰好 6 行为 TAB 整组跳过并写 warning。
5. 同图按 `preprocessVersion` 与原页坐标输出 `pNNN-sNN` 裁图、bbox、transform、线距；不覆盖旧产物。
6. 上下裁图先做有界内容扩展（纳入符头/符干/加线），再加 padding；横向按谱线墨迹范围加 padding。
7. 纯 KMP SHA-256 与确定性 8-bit 灰度 PNG（stored-deflate）；`crop_sha256` 对最终 PNG 字节，CLI 写出的就是这份字节。

## 验证证据（2026-12-22）

环境：JDK 21.0.2；识别 core 的 JVM / iOS arm64 / iOS simulator arm64 / Android main 均编译通过，`checkCoreDependencies` 通过。

```bash
./gradlew :core:recognition:jvmTest
# RecognitionSkeletonTest 10 + S1PreprocessTest 17 = 27 tests, 0 failed, 0 skipped
./gradlew :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileKotlinIosArm64
./gradlew :core:recognition:compileAndroidMain   # ANDROID_HOME=$HOME/Library/Android/sdk
./gradlew :tools:recognition-cli:installDist
python3 skills/score-image-prep/scripts/prepare_page.py --input <fixture.png> --output-dir <out>
```

合成夹具（Pillow 生成，1200×1600；仅用于功能测试，不入库）：

| 夹具 | 实测输出 |
|---|---|
| 清晰两系统 PNG | `pass`，2 系统，裁图 1057×122，`quality.checks` 6 项 pass |
| 清晰单页 PDF、`--dpi 600` | `pass`，2 系统，`render_dpi=600.0`，原 PDF 哈希写入 source |
| 两页 PDF `--all-pages` | `p000` 2 系统、`p001` 1 系统（混排 TAB 的第二页整组跳过） |
| 0.4° 斜页 | `pass`，估斜约 0.4°，裁图正立，裁图中心经 transform 回到原页约 (600, 292) |
| 2.5° 斜页 | `reject`，deskew fail，warning 倾斜超限 |
| 只有 6 行 TAB | `skipped`、`no_staff=true`，warning 明示六线谱跳过 |
| 五线谱 + TAB 混排 | `pass`，仅 1 个五线谱系统，warning 记录跳过 1 个 TAB |
| 全白空白页 | `skipped`、`no_staff=true` |
| 全暗页 | `reject`，exposure fail |
| 低对比/过曝页 | `reject`，contrast fail |
| 低频模糊页 | `reject`，sharpness fail |
| 同输入重跑同目录 | 退出码 0，旧文件逐字节不变（幂等） |
| 变化输入写同版本同目录 | 退出码 2，拒绝覆盖旧产物，原文件不变 |

用 `Draft202012Validator`（draft 2020-12）校验了 CLI 产生的 13 份 manifest：0 错误；另逐份核对：

- `source.file_hash` 等于输入原文件 SHA-256；
- 每个 `crop_sha256` 等于磁盘 `crop_ref` PNG 字节的 SHA-256；
- Pillow 能无警告解码裁图（L 模式 8-bit，尺寸与 `crop_size_px` 一致）；
- `pass` 必有系统且 `no_staff=false`；`skipped` 必 `no_staff=true`；`reject` 必有 fail check 和可读 warning。

## 如实保留的限制

- **未做真实清晰页 15 页的 S1 标定/A-B**：阈值仍是初值；V21-103 待开。
- 未执行温和背景归一；`backgroundNormalize` 是骨架预留字段（SKILL.md 已明确），不得宣称已实现。
- 未做透视矫正、缺角/遮挡自动检测、JPEG EXIF 方向自动校正。
- 只切五线谱系统，未实现 S2 证据局部裁图；没有调用任何模型或声称识别准确率。
- `min_system_height_px` 初始参数目前未作为独立拒绝门使用（由线距/padding 约束），待标定时决定去留或实现。
