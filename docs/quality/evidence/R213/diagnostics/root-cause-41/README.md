# R213 41 阻塞项根因诊断包

本目录是只读排查证据；不改 `runs/p01`、真值、校验器或生产代码。主报告：[R213-root-cause.md](../../../../R213-root-cause.md)。逐项证据：[blocker-41-appendix.md](blocker-41-appendix.md)。

## 文件

- `diagnose_validation.py` / `diagnose_validation.json`：回放 `ScoreValidator` 的逐声部终点算法、`validatePage` 的 `(code,measure,message)` 去重；输出原始 16 条、显示 9 条、被吞 7 条。另生成仅把初始调用已返回的 `start_attributes` 放回系统起点的诊断反事实。
- `counterfactual-with-initial-start-attributes.json/.musicxml`：上述反事实，仅诊断用，**不是修复稿**。
- `validate_replay.jsh/.out`：用真实 Kotlin `DraftJson` + `ScoreValidator` 离线重放（jshell，无网络、无写生产代码）。输出 `R213_REPLAY original_validator_issues=48...` 和 `counterfactual...=32`。
- `emit_counterfactual.jsh/.out`：把反事实 emitter 成 MusicXML，供 strict 重评。
- `strict-counterfactual/`：原题严格对照器对新反事实的结果：拍号错 9→0，87/243 与140错/16漏/3多不变。
- `build_blocker_matrix.py` + `blocker-41.json/.tsv`：41 项逐项矩阵（VOICE 9 + UNCERTAIN 32）。含模型调用编号、首现、候选/真值、分类、覆盖统计。
- `render_appendix.py` + `blocker-41-appendix.md`：逐项原话/原输出/程序值。
- `image_delivery_check.py` + `image-delivery.json`：本地输入图尺寸/哈希/数量核对及裁块切边备注。

## 重跑

在仓库根目录（`/Users/kevin/看谱软件/guitar-score`）：

```sh
python3 docs/quality/evidence/R213/diagnostics/root-cause-41/diagnose_validation.py
python3 docs/quality/evidence/R213/diagnostics/root-cause-41/build_blocker_matrix.py
python3 docs/quality/evidence/R213/diagnostics/root-cause-41/render_appendix.py
python3 docs/quality/evidence/R213/diagnostics/root-cause-41/image_delivery_check.py
export JAVA_HOME="$HOME/tools/jdk-21.0.2.jdk/Contents/Home"
"$JAVA_HOME/bin/jshell" --class-path 'tools/llm-omr/build/install/llm-omr/lib/*' \
  docs/quality/evidence/R213/diagnostics/root-cause-41/validate_replay.jsh
```

（`strict-counterfactual` 的重评命令在主报告 §0；需要先把反事实 XML 复制为临时 `omr/p01.musicxml`，不得覆盖 `runs/p01`。该临时目录在 `/tmp/r213-counterfactual-strict/omr`。）

## 数字

- 显示 41 = VOICE_SHORT 9 + UNCERTAIN 32；**真实校验器原为 48 = 16+32**，差 7 是去重漏 voice。
- 32 条 UNCERTAIN：MODEL_MISREAD 28、OVERCAUTIOUS_CORRECT 3（U04/U13/U30）、SCHEMA_META_AS_UNCERTAIN 1（U16）。
- 32 条在 31 个锚点（U15/U16 同锚点）；锚点内真值发声音符 51（严格正确 11，不严格 40），**40/156=25.64%** 的不严格真值音在锚点；**116/156=74.36%** 在锚点外。
- 反事实仅放回初识模型已返回的变拍：真实校验器 48→32（全 UNCERTAIN），拍号错 9→0；逐音严格仍 87/243、错140/漏16/多3。
