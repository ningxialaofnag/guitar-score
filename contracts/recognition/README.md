# 识别链路新增契约（v2.1，独立版本）

> 2026-12-22 启动。写权：A0；新链路 `core/recognition`。**不改既有 `contracts/schema/*` 与 `contracts/idl/*` 的冻结字段**；识别结果最终由 `core/recognition/assemble` 的转换层写入既有 `Score`。
> 契约版本：`1.0.0`；契约文档版本在文件顶层 `version`，每个实例根对象另有 `schema_version` 常量。

## 文件

| 文件 | 覆盖 | 主要约束 |
|---|---|---|
| [`schema/page-manifest.schema.json`](schema/page-manifest.schema.json) | S1 输出：页/系统、来源哈希、裁图、坐标变换、质量结论 | `original_preserved=true`；`page_id=pNNN`；`system_id=pNNN-sNN`；裁图 SHA-256；`status=pass/reject/skipped` |
| [`schema/line-result.schema.json`](schema/line-result.schema.json) | S2 一行严格输出：属性、小节、事件、文字、unknownSymbols、uncertain | 事件必填音高/时值/声部/bbox/confidence；未知项不得丢；`coordinate_space=line_crop_normalized` |
| [`schema/violation.schema.json`](schema/violation.schema.json) | S3 规则报警/路由 | `code=R-01…R-13`；`severity=error/warning`；证据 expected/actual |
| [`schema/recognition-evidence.schema.json`](schema/recognition-evidence.schema.json) | S1–S5 证据包：调用、耗时、Violation、自动修正审计、待人工 | 每次调用必留 `reasoning_effort`、`prompt_hash`、`cache_key`、token/耗时；修正含 before/after/reason |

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
