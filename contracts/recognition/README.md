# 识别链路新增契约（v2.1，独立版本）

> 2026-12-22 启动。写权：A0；新链路 `core/recognition`。**不改既有 `contracts/schema/*` 与 `contracts/idl/*` 的冻结字段**；识别结果最终由 `core/recognition/assemble` 的转换层写入既有 `Score`。
> 契约版本：`1.0.0`；契约文档版本在文件顶层 `version`，每个实例根对象另有 `schema_version` 常量。

## 文件

| 文件 | 覆盖 | 主要约束 |
|---|---|---|
| [`schema/page-manifest.schema.json`](schema/page-manifest.schema.json) | S1 输出：页/系统、来源哈希、裁图、坐标变换、质量结论 | `original_preserved=true`；`page_id=pNNN`；`system_id=pNNN-sNN`；裁图 SHA-256；`status=pass/reject/skipped` |
| [`schema/line-result.schema.json`](schema/line-result.schema.json) | S2 一行严格输出：属性、小节、事件、文字、unknownSymbols、uncertain | 事件必填音高/时值/声部/bbox/confidence；未知项不得丢；`coordinate_space=line_crop_normalized` |
| [`schema/line-result-1.1.schema.json`](schema/line-result-1.1.schema.json) | Q-01 追加的 `LineResult 1.1`：在完整 1.0 字段上增加 `observations` | 8 类严格 `oneOf`（accidental/stem/finger_left/finger_right/barre/volta/tuplet_group/octave_shift）；1.0 文件与字节不改；严格 JSON/引用校验由解析器与 S3 执行 |
| [`schema/violation.schema.json`](schema/violation.schema.json) | S3 规则报警/路由 | `code=R-01…R-13`；`severity=error/warning`；证据 expected/actual |
| [`schema/recognition-evidence.schema.json`](schema/recognition-evidence.schema.json) | S1–S5 证据包：调用、耗时、Violation、自动修正审计、待人工 | 每次调用必留 `reasoning_effort`、`prompt_hash`、`cache_key`、token/耗时；修正含 before/after/reason |
| [`schema/page-result.schema.json`](schema/page-result.schema.json) | Q-02-G3 追加的 `recognition.page_result/1.0`：页身份/来源/原始 manifest 哈希 + 按 manifest 顺序的完整行 | `lines` 至少一行，每行严格是既有 LineResult 1.0 或 1.1；不改动既有行/manifest 契约 |
| [`schema/page-evidence-bundle.schema.json`](schema/page-evidence-bundle.schema.json) | Q-02-G3 追加的 `recognition.page_evidence_bundle/1` 四文件页包的 `checksums.json` | 恰三 payload：manifest.json/result.json/evidence.json；字段为 name/bytes/sha256；根哈希不写入包内，由外部可信处记录 |

## 通用约定

1. `additionalProperties: false`；可选字段写成 `["T","null"]` 并列入 `required`，区分缺失与 `null`。
2. 数据字段 `snake_case`，与 `core/recognition` 的 KMP `@Serializable` DTO 不重命名；枚举 wire 值即 schema 值。
3. `version` 是契约文档版本；`schema_version` 是实例 wire 版本；更改任一都要更新本 README 与 `.snapshot`。
4. 哈希一律小写 64 位 hex（SHA-256）；文件哈希对原始字节，裁图哈希对最终写入的 PNG 字节。
5. `page_index` 0 起；`page_id` 为三位 `p000`…；`system_id` 为 `pNNN-sNN`（系统序号 1 起，零填充两位）。
6. `bbox_in_page`/`bbox` 均为 `[x0,y0,x1,y1]`；页面坐标原点在左上、单位像素（renderDpi 栅格），右/下边界为外边界；行内归一化坐标范围 `[0,1]`，要求 `x1>x0`、`y1>y0`（跨字段要求由契约测试断言，schema 只做值域）。
7. 模型不得写入/修改本契约；模型原始响应只进证据，不直接写产品数据库。

## 坐标变换（PageManifest.system.transform）

设裁图 PNG 像素坐标 `(cx, cy)`（左上为原点，向右 x 增、向下 y 增）：

- `perspective == null`（S1 初版只走仿射）：
  - `θ = rotation_deg * π / 180`
  - `u = scale_x * (cx * cosθ - cy * sinθ)`
  - `v = scale_y * (cx * sinθ + cy * cosθ)`
  - `page_x = u + offset_x`，`page_y = v + offset_y`
  - `scale_x/scale_y` 为裁图→页面的每轴缩放（例如 600dpi 栅格上取原像素区域时 1.0；若对裁图重采样，取 dst/src），`rotation_deg` 为本坐标系顺时针角，绕裁图原点旋转后缩放平移。
- `perspective != null`：9 个数按行优先组成矩阵 `H`，`[px', py', w]^T = H [cx, cy, 1]^T`，`page=(px'/w, py'/w)`；此时 H 是唯一权威，`offset/scale/rotation` 只记录其仿射近似。
- **坐标应以页面实际像素为准**；S2/S4 的行内归一化 bbox 转回原页：`page_x = offset_x + scale_x * (nx * crop_w * cosθ - ny * crop_h * sinθ)`（或无透视时同式；有透视用 H）。转换误差契约测试要求 < 10^-6 px（纯数学），像素取整只可在最终显示时发生。

## 失败/拒收语义（PageManifest）

- `no_staff=true` 且 `quality.status="skipped"`、`systems=[]`：空白页/非谱页，跳过不算失败。
- `quality.status="reject"`：不进入 S2；`checks[]` 至少一项 `fail`，`warnings[]` 给可读原因（过暗/过曝/模糊/重影/缺角/遮挡/无法分行等）。不得用模型猜图。
- `quality.status="pass"`：所有硬检查 `pass`/`warn`，至少一个系统；原始文件不可改写（`original_preserved=true`）。

## 校验

```bash
python3 contracts/recognition/validate_recognition_schemas.py
python3 contracts/validate_schemas.py   # 旧契约哨兵不得回归
```

外部 JSON Schema 校验（临时安装，不入仓库）：

```bash
python3 -m pip install --target /tmp/gs-jsonschema jsonschema
PYTHONPATH=/tmp/gs-jsonschema python3 - <<'PY'
import json, pathlib
from jsonschema import Draft202012Validator
for p in sorted(pathlib.Path('contracts/recognition/schema').glob('*.json')):
    Draft202012Validator.check_schema(json.loads(p.read_text()))
    print('SCHEMA OK', p)
PY
```

## 函数签名与行为（V21-003 落 KMP `core/recognition`）

| 函数 | 输入 → 输出 | 边界 |
|---|---|---|
| `preprocessPage` | 原始页像素/已解码图 + 配置 → `PageManifest` + 派生系统图 | 纯 KMP；不直接 PDF/IO；不改原图；超阈值输出 reject/no_staff |
| `recognizeSystem` | crop + 上行情境 + schema/角色提示词 + 宿主模型传输 → `LineResult` | 仅模型调用边界；白名单工具；解析失败有界；不回写流程 |
| `validateSystem` | `LineResult` + 行/页状态 → `Violation[]` | 纯规则；只白名单规范化；报警只是路由 |
| `verifyViolation` | 红点 + 局部高清裁图 + 候选中段 → 修正/uncertain/rule_false_positive 提案 + 审计记录 | 只改红点；程序验证后才接受并重跑规则 |
| `assembleScore` | 已接受行/页结果 + 未解决项 → 内部 Score/MusicXML + 证据包 + pendingList | 纯代码；保留原谱页→排版页映射；不改冻结 `Score` 字段 |

> `contracts/recognition` 在 `_ci/g0.sh` 的契约快照范围内；新增/改动后必须由 A0 运行 `bash _ci/g0.sh --seal` 重盖章。当前未改任何旧契约文件。

## LineResult 1.1 observations（Q-01，2026-12-22 用户批准）

- **版本边界**：`recognition.line_result/1.0` 的冻结 schema 与既有文件字节不变；`1.1` 是追加版本，老消费者仍按 1.0 拒绝带 observations/1.1 版本的文档。解析器必须按根 `schema_version` 显式分派：1.0 只接受原 12 个根字段，1.1 必填 `observations`；未知版本拒绝。
- **语义**：`measures[].events[]` 仍是最终语义权威；`observations[]` 只记录印在谱上的可见证据对象，不替代最终音高/时值/声部，也不是“全谱符号全集”。不支持的可见符号仍走 `unknown_symbols`，不得伪装成 typed observation。
- **O-01 confidence**：每项必须是 producer 对同一 kind、同一对象的分数，范围 0..1，不是校准概率；没有同 kind 对象分时不输出该观察，禁止复用错类/子对象分或把几何真值写 1.0。
- **O-02 bbox / event_ids**：`bbox` 是完整观察对象的行裁图归一化框，不能用邻近标签/数字/端点冒替；barre 的整对象口径须固定（不得混用零高线框与含钩框）。`barre`/`volta` 的 `event_ids` 可以为空，空只表示尚未关联，不表示对事件无影响。
- **O-03 tuplet**：`actual` 是印刷数字，`normal` 必须独立证成；不得从 actual 猜比例，未证前不输出该 `tuplet_group` 观察。
- **O-04 范围**：8 类不是全谱观察全集；指法/重音等未建模的可见符号不能用 typed observation 冒充。
- **O-06 引用主体**：`event_ids` 引用必须在本行存在且不重复。`accidental/stem/finger_left/finger_right/barre/octave_shift` 非空引用只能指向 `kind=note`；`tuplet_group`/`volta` 可引用 `note` 或 `rest`。`finger_left` 值仅 `"1".."4"`、`finger_right` 仅 `"p/i/m/a"`，`barre` 可空字段的 `null` 只是未知，不是正面证据。
- **O-05 生命周期**：S4 尚未允许修改/删除 observation；在保守策略下，删除被 observation 引用的 event 或被 note-only 观察引用的 note→rest 替换必须被拒绝/回滚，不能输出悬空引用。任何新增 observation 白名单补丁须另行评审并留审计。
- **一致性**：JSON Schema 只做结构/范围；唯一 observation id、event_ids 存在/重复/主体类型、1.0 不接受 observations 由严格解析器与 S3 复验共同保证；S4 缓存与证据指纹必须覆盖 observations。

## 页结果与页证据包（Q-02-G3，2026-12-22 用户明确授权继续推进后落）

本节只新增版本化页层；`line-result*`、`page-manifest`、`violation`、`recognition-evidence` 既有 schema 的字段/版本/字节均不改，`Score`/旧单行三文件 bundle 不改。实现入口在 `core/recognition/.../page/`。

### C1 `recognition.page_result/1.0`

- 根字段与顺序固定：`schema_version,page_index,page_id,source_hash,preprocess_version,manifest_sha256,lines`；`additionalProperties:false`；`lines` 非空，每项是完整 `LineResult 1.0` 或 `1.1`（1.1 保留 `observations`/`uncertainties`）。行内字段序与既有 schema 一致（具体由 `PageLineCanonicalJson` 固定）；`manifest_sha256` 是原始 manifest JSON 的 UTF-8 字节 SHA-256，`lines` 必须按原始 manifest 的 systems 顺序。
- **规范字节**：紧凑 UTF-8，无 BOM、空白、尾随换行；字符串只做必要转义，合法非 ASCII 原样 UTF-8，拒绝孤立代理项；整数值有限浮点（安全范围内）写整数，其余写 Kotlin `Double.toString()` 最短往返十进制，`-0.0` 写 `0`。`result_json_sha256` 只覆盖规范 result.json 的实际字节。空白、键重排、`0.90` 等等价数字拼写不是规范字节，`decodeCanonical` 拒绝。
- `RecognitionPageResultJson.encode/sha256/decode/decodeCanonical`；严格解码复用 `LineResultParser`，并额外拒绝页结果重复 `system_id`。页结果本身不声称是 `AcceptedPage`、`Score` 或产品验收。

### B1 `recognition.page_evidence_bundle/1`

- 恰好四文件、固定顺序：`manifest.json`（S1 原始 manifest 文本，不重排）、`result.json`（上面的规范页结果）、`evidence.json`（唯一一份页级 `recognition.evidence/1.0`，按 manifest 顺序聚合行且保留原顺序）、`checksums.json`（schema 见上表）。
- `checksums.json` 规范文本字段序固定：`schema_version`，`files` 数组依次为 manifest.json/result.json/evidence.json 的 `{name,bytes,sha256}`；`bytes`/`sha256` 都是该 payload 实际 UTF-8 字节数/哈希。包根 `bundle_sha256 = SHA-256("recognition.page_evidence_bundle/1\n" + 按固定顺序四文件 "name:sha256\n" 拼接)`，**不写入包内**，由外部可信处保存；不是签名，不证明来源真实性。
- `evidence.json` 仍是既有 `recognition.evidence/1.0` schema；为保证新页包确定性，`RecognitionPageEvidenceJson` 固定字段序、规范化 `before/after` 任意对象（键排序、整数→Long、有限 Double）并拒绝非字符串键/非有限数/孤立代理项，然后严格解码/重编码验字节。旧单行 `RecognitionEvidenceJson` 不改，D-089 仍登记未修；本页层不依赖旧 encoder，所以不受其 Map 顺序漂移影响（测试同时证明旧 encoder 仍有 D-089）。

### 页 finalizer 的 A0 定稿口径（仅页层）

- **AC-17 空页**：`systems=[]` 且 `no_staff=true`、`quality.status="skipped"` → `Skipped(reason="no_staff_page")`；其它空页/非 pass 页 → `Rejected`，不产成功页/bundle。`pass` 与 `no_staff=true` 冲突拒绝。
- **POL-03 页墙钟**：`PageFinalizationRequest.pageWallMs` 必须由调用方显式给出且 ≥0；只写 `totals.wall_ms`，绝不由 `calls[].latency_ms` 求和。`0` 合法但只是调用方显式给的数字，不证明真实测量。
- **POL-02 阶段计时**：`stageTimings` 只复制调用方显式提供的页级列表（`s1/s2/s3/s4/s5/render/network/parse`，latency≥0）；`[]` 只表示未提供，不拿 calls 推算。
- **POL-04 费用**：`calls` 为空 → 总费用已知 `0.0`；任一条 `cost_usd=null` → 总费用 `null`；否则为各调用费用之和（显式 0.0 保留）。token 和/调用数程序核对。
- **POL-05 重复 id**：页级 `attempt_id`、`violation.id`、`correction_id`、`pending.id` 任一重复整页拒绝，绝不静默去重/改写。`system_id`/order 重复、跨页/错顺序/缺/多 outcomes、错 crop/身份、失败行、非法 LineResult、证据页号/系统越界均整页拒绝，不拼局部成功。
- `PageFinalizationOutcome=Accepted/Skipped/Rejected`；仅 Accepted 携带规范 `RecognitionPageResult`、`resultJson`、去重后唯一的 `RecognitionEvidence`、`evidenceJson`。S4 `S4VerificationOutcome.toPageLineOutcome()` 只映射既有 line/calls/violations/corrections/pending，不解释 Q-06。
- `RecognitionPageEvidenceBundleBuilder.build(manifestJson, accepted)` 重算实际字节并自检；`RecognitionPageEvidenceBundleVerifier.verify(bundle, expectedBundleSha256)` 先验文件集/逐文件哈希/checksums/外部根，再严格解析 manifest/result/evidence 并核对页身份、来源、预处理版本、manifest 哈希、crop、观测/证据绑定、result hash、totals、ID 唯一性与系统范围。不看 runner 断点/completed。`recognition-cli verify-page-bundle --dir <目录> --expected-root <sha>` 从磁盘字节独立重算。

## LineResult 1.1 圆滑线方向（RFC-2026-009，2026-12-26 计划内加法）

- D-053 标记修复 rank 2 要求承载已识别圆滑线的上下方向。`$defs.slur` 增加**可选** `direction`：`"above"` 或 `"below"`；`start/stop/kind` 仍必填，`additionalProperties:false`、未知值/类型仍拒绝。旧 1.1 无该键的载荷读取为 `null`，不破坏既有文件；1.0 schema 与字节不改。
- `Slur.direction` 在严格解析、规范页 JSON 序列化与 `RecognitionCache` 最新性指纹中保留；它只表达识别层的印刷侧，不自动扩展旧 `Score`/MusicXML 的 placement 能力（该承载缺口仍单独记录）。

## LineResult 1.1 延音线方向（RFC-2026-010，2026-12-26 计划内加法）

- D-053 标记修复 rank 3 要求承载已识别延音线的上下方向。`$defs.tie` 增加**可选** `direction`：`"above"` 或 `"below"`；`start/stop` 仍必填，`additionalProperties:false`、未知值/类型仍拒绝。旧 1.1 无该键的载荷读取为 `null`，不破坏既有文件；1.0 schema 与字节不改。
- `Tie.direction` 在严格解析、规范页 JSON 序列化与 `RecognitionCache` 最新性指纹中保留；它只表达识别层的印刷侧，不自动扩展旧 `Score`/MusicXML 的 tie orientation 能力（该承载缺口仍单独记录）。

## LineResult 1.1 装饰音斜线（RFC-2026-012，2026-12-26 计划内加法）

- D-053 标记修复 rank 5 要求承载已识别装饰音的斜线字段（真值 32 条有斜线 / 3 条无斜线）。`$defs.event` 增加**可选** `grace_slash`：`true` / `false` / `null`；装饰音可携带布尔或 null，非装饰音必须 null 或省略（严格解析拒绝非装饰音的非 null 值）。旧 1.1 无该键的载荷读取为 `null`，不破坏既有文件；1.0 schema 与字节不改。
- `RecognitionEvent.graceSlash` 在严格解析、规范页 JSON 序列化（仅非 null 时写出）与 `RecognitionCache` 最新性指纹（仅非 null 时纳入）中保留；`S5UpstreamProjection` 对存在的布尔值投影为 `Present(true/false)`，缺失时保持 `missing_grace_slash` gap。
- 识别 producer 由真实裁图像素证据（grace 符头/符干邻域的直斜线墨迹）为 grace 事件输出 true/false；证据不足时保持 null。保存层 `NewRecognitionAdapter` 写 `<grace slash="yes|no"/>`，null 保持 `<grace/>`，非装饰音不写属性。

## LineResult 1.1 事件力度（RFC-2026-013，2026-12-26 计划内加法）

- D-053 标记修复 rank 6 要求为五线谱下力度记号建立识别、传输、保存与显示承载。`$defs.event` 增加**可选** `dynamic`：`"p" | "pp" | "ppp" | "mp" | "mf" | "f" | "ff" | "fff" | null`；旧 1.1 无该键的载荷读取为 `null`，非字符串/未知符号严格拒绝，`additionalProperties:false` 不变，1.0 schema 与字节不改。
- `RecognitionEvent.dynamic` 在严格解析、规范页 JSON 序列化（仅非 null 时写出）与 `RecognitionCache` 最新性指纹（仅非 null 时纳入）中保留；`S5UpstreamProjection` 对非 null 值投影为 `Present(symbol)` 并填入 `Event.dynamics`，null 时保持 `missing_dynamics` gap。
- 同一音符列只把力度写在首个非休止事件上，其余成员为 null/省略；同一列多源冲突或无唯一事件列时不写并保留 uncertainty。保存层 `NewRecognitionAdapter` 只在白名单符号上写 `<direction placement="below"><direction-type><dynamics><symbol/></dynamics></direction-type></direction>`，每列/onset 只写一次，不写和弦成员重复项。

## LineResult 1.1 小节速度/节拍器（RFC-2026-018，2026-12-26 计划内加法）

- D-053 标记修复 rank 11 要求为印刷的节拍器速度记号建立识别、传输、保存与显示承载。`$defs.measure` 增加**可选** `tempo`（对象或 null）：`{id, bpm, beat_unit, qualifier, bbox, confidence}`；`bpm` 是印刷的每分钟拍数（>0、≤600），`beat_unit ∈ whole/half/quarter/eighth/16th/32nd/64th`，`qualifier` 为短拉丁文字限定语或 null。旧 1.1 无该键的载荷读取为 null，未知键/类型/越界值仍严格拒绝，`additionalProperties:false` 与 `required` 不变，1.0 schema 与字节不改。
- `RecognitionTempo`/`RecognitionMeasure.tempo` 在严格解析、规范页 JSON 序列化（仅非 null 时写出）与 `RecognitionCache` 最新性指纹（仅非 null 时纳入）中保留。`Score.tempo_map`（既有字段）是整谱唯一承载，无新增 Score 字段；S5UpstreamProjection 不新增 tempo 映射（`tempo_map` 一直是整谱 context 字段）。
- 保存层 `NewRecognitionAdapter` 对每个带 `tempo` 的小节写 `<direction placement="above"><direction-type><metronome><beat-unit>…</beat-unit><per-minute>N</per-minute></metronome>[<words>qualifier</words>]</direction-type><sound tempo="…"/></direction>`，既有 `MusicXmlParser` 的 metronome/words/sound 路径读出 `Score.tempo_map`（bpm 为既有 quarter 归一化、text=qualifier）；`OmrBookMerger` 既有 tempo_map 偏移合并保留。
- 显示层 `GlyphFactory` 新增 `tempo` glyph（文本 `qualifier + " ♩ = " + bpm`），`SystemPainter` 复用左对齐文本绘制。既有 `<words>`/`<sound tempo>` 语义、`MusicXmlExporter.writeTempo` 的既有行为不变。

## LineResult 1.1 顶层发夹（RFC-2026-019，2026-12-27 计划内加法）

- D-053 标记修复 rank 12 要求为印刷的渐强/渐弱发夹建立识别、传输、保存与显示承载。LineResult 1.1 增加**可选顶层** `hairpins` 数组（不是小节属性，因跨度跨小节）；每个对象 `{id, kind, from_measure_index, to_measure_index, from_x, to_x, bbox, confidence}`：`kind ∈ crescendo/diminuendo`（开口方向），`from/to_measure_index` 是本行 `measures[]` 的 0 起下标（`to ≥ from`），`from_x/to_x` 是 `line_crop_normalized` 印刷起止 x（`from_x < to_x`），`bbox` 是整墨迹包络（y 相对 crop 归一化并夹到 [0,1]），`confidence` 是双线拟合几何分。旧 1.1 无该键的载荷读取为空；未知键/类型/越界值严格拒绝，`additionalProperties:false` 与 `required` 不变，1.0 schema 与字节不改、1.0 根不接受该键。
- `RecognitionHairpin`/`LineResult.hairpins` 在严格解析、规范页 JSON 序列化（仅非空时写出）与 `RecognitionCache` 指纹（仅非空时纳入，旧 1.1 指纹不变）中保留。`Score.hairpins: List<Hairpin>`（契约 1.7.0，`hairpin_id,kind,from_measure_index,from_tick_in_measure,to_measure_index,to_tick_in_measure`）是整谱承载；旧数据缺省为空。S5 候选装配路径本轮未扩展（该路径 `hairpins` 为空；真实 App 走 `NewRecognitionAdapter`）。
- 识别 producer：`tools/local-pitch-detector/hairpin_producer.py` 用 S1 crop + 下方既有 context（dynamics 同带）找细长双线楔形；按细列双线拟合残差与宽度单调方向判 crescendo/diminuendo；两端窄、内部最宽的透镜形在最宽平台中点切成相邻的两条；只发两端都在本行 band 内的完整发夹；x 以最近事件列的中心归属 from/to 小节。worker 把它列入 source identity 并接在 tempo 之后，不新增请求字段。
- 保存/回读：`NewRecognitionAdapter` 把 from_x/to_x 用本小节事件列 `(bbox 中心 x ↔ onset tick)` 分段线性插值成 tick，写一对 `<direction placement="below"><direction-type><wedge type="crescendo|diminuendo|stop" number="N"/></direction-type></direction>`（<forward>/<backup> 摆位）；`MusicXmlParser` 按 number 配对 start/stop 成 `Score.hairpins`（unmatched/continue 留 unparsed），`MusicXmlExporter` 写回同一对；`OmrBookMerger` 偏移量并同 tick 缩放。`Score` 与 `contracts/.snapshot` 同步到 1.7.0。
- 显示：`GlyphFactory` 新增 `hairpin` glyph（x0/x1 由 tick→列 x 插值；位于力度行之下、高 1.5×space，`text` 为 kind）；`SystemPainter` 画两条细线（crescendo 向右张开、diminuendo 向右收拢）；`SystemVerticalExtents` 的实测 min/max 将其计入下留白。

## LineResult 1.1 重音（RFC-2026-020，2026-12-27 计划内加法）

- D-053 标记修复 rank 13 要求为印刷重音 `>` 建立识别、传输、保存与显示承载。**无 schema/契约变更**：`RecognitionEvent.articulations` 的既有白名单已含 `accent`（RFC-2026-016）；LineResult 1.1 与 Score 1.7.0 的 schema 不变、无新 Score 字段。
- 识别：`tools/local-pitch-detector/semantic_producer.py` 新增 `_accent_glyph_candidates` + `_annotate_accent_fields`，在既有 top finger-context 带（右手指法同一带）上以纯几何（宽 0.75..1.25 线距、高 0.65..1.05 线距、面积 0.35..0.80 线距²、填充率≥0.45、逐列竖跨度左>右+1 即向右收尖、不触 band 边）找小 `>`；只绑定到最近（≤1.25 线距、与次近≥0.30 线距）的 voice-1 且已带 `finger_right=="i"` 的 note 事件，追加 `accent` 到 `articulations`（不覆盖已有 tenuto）。无唯一目标/多候选/已有 accent 记 uncertainty。
- 传输/保存/显示全复用既有：`RecognitionEvent.articulations` 严格解析、规范 JSON、缓存指纹；`NewRecognitionAdapter` 写 `<notations><articulations><accent/>`；`MusicXmlParser` 既有 `articulations` 读回 `Event.articulations`；`MusicXmlExporter` 写回；`GlyphFactory` 新发 `articulation` glyph（text=accent，位于符头下方，与 tenuto 叠放时在其下）；`SystemPainter` 的 `drawArticulation` 对 accent 画两条细线成 `>`。
- 边界：10 条 truth 中 9 条是紧邻右手指法 i 的小 `>`（已识别）；`p002-T62` 的 55×22 大 `>` 与短 diminuendo 发夹几何同形，仍只由 hairpin producer 发出（hairpin extra 1），accent 记 missing 1；truth 不改，待用户裁定。

## LineResult 1.1 印刷段落/排练标记（RFC-2026-021，2026-12-27 计划内加法）

- D-053 rank 14 `section_mark`（9 条，印刷 `【一】`…`【九】`）。
- **契约加法**：`measures[].texts[].kind` 枚举新增 `"section_mark"`（无新字段、无 Score 字段变更，复用冻结 `Score.rehearsal_marks`）。`text` = 印刷全文（含括号）如 `"【一】"`。schema 1.1.0 字节更新并重盖 `contracts/.snapshot`；`LineResultParser` text-kind 白名单同步。
- **识别**：`tools/local-pitch-detector/section_mark_producer.py`（纳入 worker source identity），复用 `expression_context_png` 与 `expression_text_producer._candidates` / `_engine()` / `_flatten_tokens`；对候选 OCR token 按 x 排序，匹配 `【` + 单个 CJK 数字（或 OCR `-` 归一为 一）+ `】` 且三 token 最小置信 ≥0.80；输出 `measures[].texts` 的 `{id:"section-NNN", kind:"section_mark", text:"【一】", bbox, confidence}`，measure 由 `_measure_for_x` 定；不读 truth/页码/系统 id。无 band/OCR/异常 fail-open。既有 expression_text 的 `_clean_segment` 已剥离括号段落并排除纯数字，两者互斥且可共存。
- **保存/回读**：`NewRecognitionAdapter` 对 `kind=="section_mark"` 写 `<direction placement="above"><direction-type><rehearsal>…</rehearsal></direction-type></direction>`；`MusicXmlParser` 既有 `<rehearsal>` 读回 `Score.rehearsal_marks`；`MusicXmlExporter`/`OmrBookMerger` 既有路径写回/合并。S5 候选装配不扩展。
- **显示**：`GlyphFactory` 新 `rehearsalMarks` 参数与新 kind `rehearsal_mark`（`insertRehearsalMarks`，左对齐于小节首列、上方 obstacle-ceiling 车道，与 expression_text/tempo 同路径不与它们重叠）；`SystemVerticalExtents.STAFF_SIDE_KINDS` 加入；`SystemPainter` `KIND_REHEARSAL_MARK` 复用 `drawChordSymbol` 文本绘制。

## LineResult 1.1 顶层技法文字（RFC-2026-023，2026-12-27 计划内加法）

- D-053 标记修复 rank 16 要求为印刷吉他技法文字（`P.M.` 手掌闷音文字与虚线跨度）建立识别、传输、保存与显示承载。LineResult 1.1 增加**可选顶层** `technique_texts` 数组；每个对象 `{id, text, from_measure_index, to_measure_index, from_x, to_x, bbox, confidence}`：`text` 是照录的印刷 token，`from/to_measure_index` 是本行 `measures[]` 的 0 起下标（`to ≥ from`），`from_x/to_x` 是 `line_crop_normalized` 印刷起止 x（`from_x < to_x`，从文字左缘到右端端杆），`bbox` 是整墨迹包络（y 相对 crop 归一化并夹到 [0,1]），`confidence` 是 OCR 平均字符置信度（非校准概率）。旧 1.1 无该键的载荷读取为空；未知键/类型/越界值严格拒绝，`additionalProperties:false` 与 `required` 不变，1.0 schema 与字节不改、1.0 根不接受该键。
- `RecognitionTechniqueText`/`LineResult.techniqueTexts` 在严格解析、规范页 JSON 序列化（仅非空时写出，位于 hairpins 之后）与 `RecognitionCache` 指纹（仅非空时纳入，旧 1.1 指纹不变）中保留。`Score.technique_texts: List<TechniqueText>`（契约 1.8.0，`technique_text_id,text,from_measure_index,from_tick_in_measure,to_measure_index,to_tick_in_measure`）是整谱承载；旧数据缺省为空。`score.schema.json` 同步到 1.8.0，`contracts/.snapshot` 重盖。
- 识别 producer：`tools/local-pitch-detector/technique_text_producer.py` 只用 S1 crop + 既有下方 context（staff↔TAB 间隙，无新增请求字段）：context 中找同一行连续短虚线段（≥8 段）与右端短竖端杆，再把虚线左侧同一行的墨迹簇交固定 RapidOCR（`expression_text_producer._engine()`）且要求读出恰为 `P.M.`；x 以最近事件列中心归属 from/to 小节（`from_x` = 文字左缘、`to_x` = 端杆右缘）。缺失/异常 fail-open，不覆盖已有 `technique_texts`；不读 truth/页码/系统 id。
- 保存/回读：`NewRecognitionAdapter` 把 from_x/to_x 用本小节事件列 `(bbox 中心 x ↔ onset tick)` 分段线性插值成 tick，写 `<direction placement="below"><direction-type><words>P.M.</words><dashes type="start" number="N"/></direction-type></direction>` 与同 number 的 `<dashes type="stop" number="N"/>`（`<forward>/<backup>` 摆位）；`MusicXmlParser` 按 number 配对成 `Score.technique_texts`（带 `<dashes>` 的 `<words>` 不再当作 `ExpressionText`；unmatched/缺 words/倒序留 unparsed），`MusicXmlExporter` 写回同一对；`OmrBookMerger` 偏移小节与 id、同 tick 缩放。
- 显示：`GlyphFactory` 在五线谱+TAB 视图发射 `technique_text` glyph（文字+虚线+右端端杆共用一盒；x 由 tick→列插值并按 layout system 边界裁剪成片段；只在起点片段写文字）；`SystemVerticalExtents` 把它按几何覆盖计入 staff↔tab gap 实测（只增不减）；`SystemPainter` 画文字、虚线与端杆。
