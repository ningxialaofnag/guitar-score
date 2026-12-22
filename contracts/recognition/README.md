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
