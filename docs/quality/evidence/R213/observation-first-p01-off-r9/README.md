# R213 p01 · 第9轮：独立实心厚核心证据关闭模型自报不确定项

日期：2026-12-22。`run_p01_round9_resolve_strong_filled_uncertainty.py` **零新调用**。

第8轮之后全页仅 m11 `F3` 一条“已有报告、已量到、但模型自己 uncertain=true”导致
漏记：模型原始报告是 filled、uncertain=true，形状优先测量量到正常实心核，
中心(392,68)，对应 C6。像素证据：距离峰 **18.59 px**，核宽27×高16、面积250 px²，
线位残差0.1462步，落在安全音高范围。这已满足强核心的独立确认。

规则仅对“模型自己标疑但已有报告且量到正常实心厚核心”的条目生效：正常距离峰
≥18.0 px、核15–45×12–80 px、面积≥100 px²、线位残差≤0.48。只清 uncertainty；
原始 raw 的 `uncertain:true` 不动，另记 `model_raw_uncertain` 与
`uncertainty_resolution`。全页只命中 F3 这一条，不把其它无候选的红项改成猜音。

结果：自动 218→219、正确 216→**217/219 = 99.09%**、精度 **99.09%**，错/多仍2、
未覆盖3→2；原 XML 口径 216→**217/243 = 89.30%**。只剩 m02 与 m06 的两个变音错误。

复算：`/tmp/r210-candidates/venv-oemer/bin/python tools/llm-omr/observation/run_p01_round9_resolve_strong_filled_uncertainty.py`

收尾：计划出处为 [R213 观察优先计划](../../../R213-observation-first-plan.md) §12 的下一步；
完成项为强核心解除模型自报不确定规则、m11 第二枚 C6（+1）；未改 raw/真值/门槛；
下一步对剩余变音做独立复读仲裁。
