# V21-403 缓存、断点、证据包与费用计时

> 2026-12-22。范围：`core/recognition/evidence/` 的纯 KMP 基础设施，并接入 S4 校核缓存；同时把 S2 调用 trace 的 cacheKey 补齐预处理/源图/提示词版本维度。
> 本卡没有真实模型调用、没有磁盘存储实现、没有新准确率/速度/费用实测数字。

## 交付

- `core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/evidence/RecognitionCache.kt`
  - `RecognitionCacheKeyMaterial`：8 个必备维度 + 可选 stage/system/context 的规范 SHA-256 键。
  - `lineResultFingerprint`：LineResult 全 DTO 字段的长度前缀规范化摘要。
  - `S4ReviewCacheKeys`、`CachedS4Review`、`S4ReviewCacheStore`、`InMemoryS4ReviewCacheStore`、`CachingS4RedPointReviewer`。
- `core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/evidence/RecognitionEvidenceJson.kt`
  - `RecognitionEvidenceJson.encode/sha256`：冻结 `recognition.evidence/1.0` 的确定性 JSON 编码。
  - `EvidenceBundleFile`、`RecognitionEvidenceBundle`、`RecognitionEvidenceBundleBuilder`。
- `core/recognition/src/commonMain/kotlin/com/guitarscore/core/recognition/evidence/RecognitionBookRunner.kt`
  - `BookPageSpec`、`PageRecognitionArtifact`、`BookPageTask`、`BookPageFailure`、`BookCheckpoint`、`BookCheckpointStore`、`InMemoryBookCheckpointStore`、`BookPageKeys`、`BookRunReport`、`RecognitionBookRunner`。
- `core/recognition/src/commonTest/.../evidence/RecognitionEvidenceCacheTest.kt`：9 个测试。
- 小改：`S4ReviewRequest` 增 `preprocessVersion`；`S4ReviewUsage` 增 `cacheHit`；引擎写 `EvidenceCall.cacheHit` 且 `cacheKey` 与缓存包装器同源；`AgentSystemRecognizer` 的 S2 cacheKey 追加 preprocessVersion/sourceHash/promptVersion。
- 未改 `contracts/recognition`、旧 OMR/`core/llmomr`、产品 UI。

## 缓存键

`RecognitionCacheKeyMaterial` 必须包含且长度前缀写入以下字段后做 SHA-256：

1. `imageSha256`：行裁图或局部证据 PNG 的最终字节哈希（图像）；
2. `preprocessVersion`（预处理）；
3. `promptVersion` 与 `promptHash`（提示词版本和实际文本哈希）；
4. `modelId` 与 `modelVersion`（模型）；
5. `paramsHash`（参数）；
6. `reasoningEffort`（实际发送的推理强度，低档与最高档绝不同键）。

另可带 `stage`、`systemId`、`contextSha256`。`S4ReviewCacheKeys` 另外绑定红点 id/小节/事件、校核或终审角色、轮次和当前工作稿 `lineResultFingerprint`，避免同图不同红点/不同工作稿串用。

### S4 缓存包装器

`CachingS4RedPointReviewer(delegate, store, clock)`：

- 同键命中：不调用下层模型；返回缓存的动作/修改/理由/图哈希；账目改为 `startedAt=clock()`、`latencyMs=0`、`tokenIn=tokenOut=0`、`costUsd=0.0`、`stopReason="cache_hit"`、`cacheHit=true`；`rawResponseSha256` 保留首次真实响应哈希，不伪造成新响应。
- 同键未命中：调用下层模型；仅在无 error、理由非空、提案 `evidenceCropSha256` 等于本次请求裁图 PNG 哈希时入缓存；失败/错证据不缓存。
- 取用缓存前再次核对条目 `modelId`/`reasoningEffort`/证据哈希与本次请求一致；不一致按 miss。
- 引擎 `EvidenceCall.cacheKey` 与包装器使用同一 `S4ReviewCacheKeys.keyFor(request)`；命中时 `cacheHit=true` 且 token/cost 为 0，总费用只汇总真实发生费用，不重复计费。
- 当前存储是 `InMemoryS4ReviewCacheStore`；`S4ReviewCacheStore` 留给宿主做持久化。S2 本轮只补齐 cacheKey 维度，未加 S2 结果缓存包装器。

## 证据 JSON 与证据包

- `RecognitionEvidenceJson.encode(evidence)` 输出冻结 `RecognitionEvidence` 字段（snake_case 与 JSON Schema 一致）：calls、stage_timings、violations、corrections、pending_list、totals、result_json_sha256。
- 输出确定性：同一 DTO 同字节；字符串按 RFC 8259 转义（引号/换行/反斜杠/控制字符）；对象/数组/数字/null 递归写入 `correction.before/after`。无平台序列化库。
- `RecognitionEvidenceBundleBuilder.build(evidence, line, resultJson?)` 生成：
  - `evidence.json`：证据 JSON 与其 SHA-256；
  - `result.json`（可选）：最终页结果；必须与 `evidence.result_json_sha256` 一致，不一致抛 `IllegalArgumentException`；证据声明了结果哈希却未给结果也会拒绝；
  - `checksums.json`：evidence SHA-256、line 全 DTO 指纹、result SHA-256；
  - `bundleSha256`：按 `bundleVersion + 文件名 + 内容哈希` 规范计算。`bundleVersion=recognition.evidence_bundle/1`。
- 证据包目前只含这些确定性 JSON 文件与哈希；原图/裁图字节、宿主原始响应体不在包内（账内只有其 SHA-256），原始凭据/认证头从不写入。

## 整本断点与失败隔离

- `RecognitionBookRunner.run(runKey, pages)` 逐页调用 `BookPageTask`；每页 try/catch：
  - 成功且返回页身份/Evidence 页序号匹配：写 completed；本轮 `ranPages` 只记成功新跑页；
  - 普通失败：写 failed（页 id、输入指纹、异常类、消息截断 500），**继续下一页**；
  - `CancellationException`：先保存已得断点再向外抛，不伪装成页失败。
- 每页结束立即 `store.save(checkpoint)`；`InMemoryBookCheckpointStore` 供测试，`BookCheckpointStore` 可换宿主持久化。
- 续跑同 runKey：completed 中同页键的页跳过（`resumedPages`），failed/未跑页重试；成功后清掉同键失败。页键 = runKey + pageIndex + pageId + inputFingerprint 的 SHA-256；换输入指纹就是新页，不套旧结果。
- 报告 `allCompleted` 仅当请求的全部页都有成功结果且无当前失败；`totalCostUsd` 仅当无失败且所有成功页都有费用时求和，否则 null；`recordedElapsedMs` 是成功页返回的 `elapsedMs` 之和（不是墙钟估算）。每页自身费用/耗时应由宿主从 `RecognitionEvidence.totals`（已由 V21-402 接入真实调用 usage）如实填。

## 验证（2026-12-22）

环境：JDK 21.0.2；`ANDROID_HOME=$HOME/Library/Android/sdk`。

```bash
JAVA_HOME=/Users/kevin/tools/jdk-21.0.2.jdk/Contents/Home \
  ANDROID_HOME=$HOME/Library/Android/sdk \
  ./gradlew --console=plain :core:recognition:jvmTest :tools:recognition-cli:test \
  :core:recognition:compileKotlinIosSimulatorArm64 :core:recognition:compileKotlinIosArm64 \
  :core:recognition:compileAndroidMain checkCoreDependencies
```

- `:core:recognition:jvmTest`：**129/129，0 失败**（V21-402 的 120 + 本卡 9）。
- `:tools:recognition-cli:test`：**4/4，0 失败**。
- iOS arm64、iOS simulator arm64、Android main 编译通过；`checkCoreDependencies` 通过。
- 9 个新测试覆盖：
  1. 缓存键 8 个维度任一变化都变键，尤其 low→high 不同键；
  2. 同键第二次不调用下层模型，`EvidenceCall.cacheHit=true`，token/cost/latency=0，原响应哈希保持，修改并重验仍成功，totals 为真实 0 新费用；
  3. 先缓存 low 档结果，再请求 high 档仍真实调用、使用 high 键；再回到 low 档才命中缓存，高请求不使用低档结果；
  4. 工作稿指纹/轮次改变会变键，`S4ReviewRequest` 携带 preprocessVersion，缓存键记录真实模型/提示词/参数/推理强度；
  5. 证据 JSON 同输入同字节，经严格 JSON 解析；含引号/换行/反斜杠的修改理由无损往返；before/after 对象、calls/corrections/totals/result 哈希字段正确；证据包三文件哈希逐一相符、bundle 哈希确定、结果哈希不符被拒；
  6. 无结果哈希的证据包只含 evidence+checksums，checksums 的 result_sha256=null，硬塞结果被拒；
  7. 截断 JSON 被严格解析拒绝（不是宽松修复）；
  8. 整本三页中间页抛错：第一轮完成 0/2、失败页记录异常且继续，续跑跳过 0/2、只重试 1，第三轮全跳过；费用/耗时仅在全部成功时汇总，输入指纹变化会重跑该页；
  9. 任务返回错误页身份被记为页失败，不拖垮 runner/其他页。

> 以上全部为确定性测试替身/合成 fixture；没有真实模型请求，没有磁盘持久化实现，没有真实整本识别准确率/速度/费用数字。

## 边界 / 下一步

1. 缓存/断点存储目前只有内存实现；宿主文件/数据库持久化不在本卡，接口已留。
2. 真实 S4 模型校核适配器与提示词仍未接入；恢复真实模型硬阻塞 D-043 未变，不换路线。
3. `V21-203`（时值/声部/文字/指法/符号接入）与后续 `V21-501` 依赖识别质量；在真实 S2 不过关的情况下不宣称闭环/准确率。下一轮可按计划继续可独立推进的装配/接入调研，但如需改模型或读法须用户决定。
