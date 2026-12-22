# v45 · 首个真实 observations producer（accidental）证据

本目录只保存**摘要与哈希**，不保存整份 266 事件输出；实现记录见 [`../../V21-203-ACCIDENTAL-OBSERVATIONS.md`](../../V21-203-ACCIDENTAL-OBSERVATIONS.md)。

## 事实

- 来源：`tools/local-pitch-detector/worker.py` → 新 `observation_producer.py` → 现有 v12 `detect_notation_state` v7/v9 字形门 → 现有 S1→v12 几何附着 → 真 `LineResult 1.1`。
- 真实 p001 的 4 个 system（此前已见样本，非新盲测）：`63+71+72+60=266` 个音高事件、`6+6+4+0=16` uncertainties、`2+2+1+0=5` 条 `accidental` observations（全为 `sharp`，原始同 kind 分 0.984–0.999，均指向已存在 note 事件）。
- 4 份结果为 `recognition.line_result/1.1`，KMP `LineResultParser` 严格读入，另由 Draft 2020-12 validator 校验通过。无 accidentals 的 p000-s01 实跑为 1.1 / 30 事件 / `observations=[]`。
- 重复运行 p001 输出逐字节相同；完整哈希、逐系统观察见 `real-run-summary.json`。
- 本轮不改 detector/阈值/模型/契约/S3/S4/S5/产品；D-046–D-086 保持，未做 5 条 observation 的独立真值确认，不宣称准确率或 K1–K6。

## 复现（本机，需现有 Copisteria 权重与 `/tmp/r5-s1-all` S1 夹具）

```bash
export JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home
./gradlew :tools:recognition-cli:installDist
CLI=tools/recognition-cli/build/install/recognition-cli/bin/recognition-cli
PY=/Users/kevin/Documents/musvit-eval/copisteria/.venv/bin/python
"$CLI" local-detect \
  --manifest /tmp/r5-s1-all/manifests/v21-s1-0.2/p001.manifest.json \
  --s1-dir /tmp/r5-s1-all \
  --lock tools/local-pitch-detector/lock.json \
  --worker "$PY" --worker-arg "$PWD/tools/local-pitch-detector/worker.py" \
  --out-dir /tmp/r12-local-p001-all --timeout-ms 300000
```

`real-run-summary.json` 的 `producer.commit_source_sha256` 是最终 worker 源码刷新后的 lock 身份；最终锁定后重跑 p001 仍与先前输出逐字节相同。
