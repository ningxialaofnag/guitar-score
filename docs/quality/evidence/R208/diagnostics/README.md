# R208 / R207 第四步诊断证据（p02 数值不齐定位）

对应报告 [R208.md](../../../R208.md) §二。输入是 R207 固定的 10 张 PNG 里的 p02（2481×3509，SHA-256
见 [../../R207/manifest.json](../../R207/manifest.json)）。官方参考固定为官方 homr 1.0.0 + `--gpu no`
（ORT 1.32.0 CPU，`/tmp/r207-official/venv`）；Kotlin 为 `omr-corpus homr-kotlin --homr-reference --threads 4`。

## 文件

| 路径 | 内容 |
|---|---|
| `p02-tokens-compare.tsv` | p02 6 个 staff 的原始 token（cleanup 前）官方 vs Kotlin：数量、LCS、是否完全一致（由上往下 staff0..5） |
| `p02-grid-compare.tsv` | p02 6 个 staff 的检测网格：点数、同索引最大 y 差（px）、最大角度差（°）；staff4 点数不同无法配对（官方 161 / Kotlin 167） |
| `p02-stages-compare.tsv` | p02 6 个 staff 的 `crop1/dewarped/crop2/cleaned` 阶段图同尺寸下逐像素差（差异像素数、最大灰阶差）；读 `/tmp/r207-step4/ostages/p02` 与 `/tmp/r207-step4/kstages/p02`（阶段图较大，未入仓；脚本只读临时路径） |
| `p02-staff3-official-vs-kotlin.png` | p02 staff3 的 `crop2` 并排：上=官方，中=Kotlin，下=绝对差（从临时阶段图拼成，入仓 181 KB） |
| `p02-official-stages.log` | 官方 10 个阶段 dump 的日志：每 staff 的 region、canvas、scaling、top_left、各阶段宽高、三角数（此文件仅 p02） |
| `p02-official-staff-prep.log` | 官方逐 staff 准备/识别日志（p02） |
| `p02-official-tokens/p02_staffNN.{before.tsv,tsv}` | 官方逐 staff 原始 token：`before`=`parse_staff_tromr` 输出，`tsv`=`read_numbers` 之后（数字识别不改变 token 数） |
| `p02-kotlin-staff-tokens/sNN.tsv` | Kotlin `--dump-staff-tokens` 的逐 staff 原始 token（`parseStaffImage` 之后、cleanup 之前，前 6 列） |
| [../reference-run.log](../reference-run.log) | Kotlin `--homr-reference` 10 页跑批日志（含 `homr-profile:` 行） |
| ../reference-strict/ | 对上述 10 页输出的 strict_compare 报告（与官方 CPU 仍不齐） |

## 生成命令

```bash
# 官方逐 staff 准备图 + token（p02）
/tmp/r207-official/venv/bin/python scripts/dump_official_staff_images.py 2
# 官方阶段图 + 数值日志（p02）
/tmp/r207-official/venv/bin/python scripts/dump_official_stages.py 2
# Kotlin参考模式 + 逐 staff token/stage/grid dump（p02）
omr-corpus homr-kotlin --page /tmp/gs-quality/sueno/pages/p02.png --out /tmp/r207-step4/kdump-p02.musicxml \
  --threads 4 --homr-reference --dump-staff-tokens /tmp/r207-step4/kstafftok-p02 \
  --dump-stages /tmp/r207-step4/kstages/p02 --dump-staff-info /tmp/r207-step4/kstaffinfo/p02.txt
# 比较（venv 有 numpy）
/tmp/r207-official/venv/bin/python scripts/compare_p02_perstaff.py all
```

## 结论速览

- 逐 staff token：官方 `[76,70,73,70,76,77]` vs Kotlin `[76,70,74,74,76,77]`；完全一致的是 0/1/4；
  staff2 +1、staff3 +4、staff5 一个 token 不同（LCS 76/77）。
- 6 个 staff 的 crop1/dewarped/crop2/cleaned 宽高全一致；crop1 仅 ±1 灰阶差（CLAHE/resize）；
  crop2/cleaned：5 个 staff 差 19k–23k 像素/最大 1–13，**staff3 差 107,002 像素/最大 230**（内容整体
  纵移 1–5 px）。
- 网格：staff3 同 159 点但 y 差至 5.04 px；staff0 有 0.405° 的角度差；staff4 点数 161 vs 167；
  staff5 y 差 5.83 px、角度 1.84°、一处 x 差 1 px。
- ORT 1.32.0 临时对照只把 LCS 385→386（p02 首 6 列，token 仍 433，未提交依赖改动）；线程 4 vs 0
  的 token 前 6 列完全一致。均非主因。
