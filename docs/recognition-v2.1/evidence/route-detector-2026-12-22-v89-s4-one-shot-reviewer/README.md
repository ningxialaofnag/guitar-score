# v89 · 一次性 S4 reviewer 适配器只读审计

对应报告：[V21-203-S5-WC-S4-ONE-SHOT-REVIEWER-v89.md](../../V21-203-S5-WC-S4-ONE-SHOT-REVIEWER-v89.md)。

## 文件

- `audit_s4_one_shot_reviewer_v89.py`：纯 Python 标准库只读脚本。
- `s4-one-shot-reviewer-v89-audit.json`：单行、确定性 JSON。

## 运行

在仓库根：

```sh
python3 docs/recognition-v2.1/evidence/route-detector-2026-12-22-v89-s4-one-shot-reviewer/audit_s4_one_shot_reviewer_v89.py
```

脚本不运行 Gradle/Kotlin、不发模型请求、不联网、不写工作区；JUnit 取报告 §4 的两个 `--rerun-tasks` 结果。

## 断言与摘要

- **94 条断言全部通过**，固定 **10** 个输入 SHA-256：新适配器与 5 条测试、S2 的 UTC 校验辅助来源、冻结模型协议，以及未改的 v88 引擎/工厂/解析/映射/绑定/类型。
- 核对 `S4OneShotReviewer` 是 app `internal` 类、实现 `S4RedPointReviewer`，只注入 `RecognitionModelTransport`、`S2HostUtcClock` 和同一个 `S4OneShotRequestConfig`；源码不引用 HTTP/okhttp/ktor/平台网络或真实模型配置，不创建线程/进程。
- 核对准备顺序：`prepare(request, config)` 只一次 → 严格比较 `prepared.request.model == request.model`（不等抛 `profile_mismatch`，零调用）→ 读取并校验 UTC 时钟（非法抛 `invalid_clock`，零调用）→ 唯一 `transport.complete(prepared.request)`；transport 只调用一次。取消原样抛出；传输异常归 `transport_failed`，不把异常消息当成功结果。
- 核对严格响应门：有 `toolCalls` 抛 `tool_calls`；缺 stop 或不在 `{stop,end_turn,stop_sequence}` 抛 `stop_reason`；空 raw 抛 `raw_response_empty`；输入或输出 token 为 0/负值（默认 0 不能证明真实用量）抛 `usage_unknown`；文本解析拒绝抛 `proposal_rejected` 并保留拒绝码/path，绝不把坏输出改写成 `UNCERTAIN` 或成功。
- 核对接受时只经 v2 parser→mapper 构造 `S4ReviewResult`：裁图哈希取 `request.crop.pngSha256`，开始时间取宿主时钟，延迟/token 取传输响应，raw hash 取真实 `rawResponse` 字节 SHA-256，cost 恒 null、cacheHit=false、error=null；不采信模型自报 usage/hash/model。
- 核对真实 HTTP 传输在源码/测试中均未引用、`S4OneShotReviewer(` 在 core/App/CLI 生产文件（除自身声明）构造/调用为 **0**；测试只用 `ScriptedS4Transport`，未发网络请求。
- 核对 5 条新测试名与集成断言：假 transport 一条 `CORRECTED replace_accidental_observation` 响应经适配器进入真实 `S4VerificationEngine`，R04 自动修正 glyph 为 natural、音符 alter 保持 0、重验全过、`fullyResolved=true`；`EvidenceCall` 的 promptHash/raw SHA/token/latency/stop/cost/cacheHit 均取本次实际值，transport 恰 1 次；另外覆盖同 config 绑定/不匹配拒绝、非法时钟、工具调用/stop/空 raw/零 usage/坏 JSON/额外根字段、传输失败不泄露为结果。
- 读取本轮 JUnit：core **30 / 376 / 0 / 0 / 0**；App **109 套件 / 882 tests / 0 failures / 0 errors / 0 skipped**；新 `S4OneShotReviewerTest` **5/0**。
- **边界**：全部为离线合成替身；未接真实模型、真实 HTTP transport、产品入口或页证据。失败/未知调用仍只能抛出异常，W-G05 的正式证据/失败账目口径未解，**未实现的部分不得直接接真实引擎/页捕获**；本轮没有修改引擎，因此当前引擎 catch 后的 ZERO_SHA 占位问题仍在，真实链路继续关闭。

脚本 SHA-256：`13a30714346958f2474b9ca38ed07434b881276d5f911f3dec3b5231ca4bc6f0`。  
输出 JSON SHA-256：`8c4a7c08d62631a87389a0274c3863ad10130002e9c31b0e830f702b9f63ea70`。  
`py_compile` 通过并清缓存；仓库根与 `/tmp` 逐字节相同。
