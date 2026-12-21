# 识别模型配置（过渡期可切换供应商版）

> 2026-12-22 · V21-011。当前产品 App 的识别入口读取应用私有 `llm-provider.json`；本版新增 `protocol: "openai"`，可接 **OpenAI Chat Completions 兼容** 的 GLM（智谱开放平台）与火山引擎豆包（方舟）等。**真实密钥只放本机应用私有文件，绝不写进仓库、聊天、日志或证据。**
> 说明：本版只验证了请求/响应适配的单元测试；没有密钥，未对任何第三方端点做真实联网识谱。能否识图、模型 ID、费用与限速以你开通的供应商为准；模型能否达到目标准确率要另测，不能由兼容性推断。

**推荐方式（V21-012）**：打开 App「设置 → 识别模型 → 识别模型与 API Key」，点快速选择（DeepSeek / 智谱 GLM / 火山引擎豆包），填端点、模型 ID、API Key，点「保存配置」。下方按文件手改的方法保留给调试，不必手动改应用私有目录。

## 1. 配置文件位置

| 平台 | 路径 |
|---|---|
| iPad / iPhone App（Documents） | `Documents/llm-provider.json`（也可用环境变量 `GUITAR_SCORE_LLM_CONFIG` 指定路径） |
| Android | 应用私有 `files/llm-provider.json` |
| 桌面 JVM 测试 | `~/Documents/guitar-score-llm-provider.json` |

改完配置后重启识别入口即可，无需改代码。保存后不要把整份配置贴到聊天或提交到 git。

## 2. 通用字段

| 字段 | 说明 |
|---|---|
| `protocol` | `"anthropic"`（默认，DeepSeek Anthropic Messages 网关）或 `"openai"`（OpenAI 兼容 `/chat/completions`） |
| `endpoint` | OpenAI 兼容：填版本根（如 `https://open.bigmodel.cn/api/paas/v4`、`https://ark.cn-beijing.volces.com/api/v3`），程序追加 `/chat/completions`；也可直接填完整 `.../chat/completions` |
| `model` | 供应商的实际视觉模型 ID / 接入点 ID；必须支持图片输入并返回文本 JSON |
| `token` | 你的 API Key（不要入库） |
| `auth_header` / `auth_prefix` | `protocol=openai` 未填时默认 `Authorization` + `"Bearer "`；若供应商用其它头可显式覆盖 |
| `extra_headers` | 可选附加请求头（不要放 token） |
| `extra_body` | 可选供应商原生请求字段（JSON 对象），如 `{"thinking":{"type":"enabled"}}`；会合并入请求体 |
| `send_reasoning_effort` | OpenAI 兼容默认 `false`：不自动发送 `reasoning_effort`。只有确认供应商支持这个字段时才设 `true`；否则用 `extra_body` 填它的原生思考开关。**未发送时不得把配置里的档位当作已调用最高推理。** |
| `effort_initial` / `effort_review` / `effort_final` | 旧识别引擎读的档位意图；Anthropic 协议会真实发送 `output_config.effort`，OpenAI 兼容协议的发送见上一条 |
| `max_tokens` / `temperature` / `request_timeout_ms` | 该模型的生成上限、温度、单次超时（毫秒）；视觉长 JSON 适当加大 |
| `max_repair_rounds` / `max_parse_retries` | 复核轮数/解析重试上限（旧引擎字段） |

## 3. 智谱 GLM（OpenAI 兼容）模板

模型 ID 请填你在智谱开放平台已开通的**视觉模型**（例如当时可用的 GLM 视觉型号；不要原样照抄占位符）。接口根以控制台当前文档为准；本模板用 `https://open.bigmodel.cn/api/paas/v4` 作为版本根示例。

```json
{
  "protocol": "openai",
  "endpoint": "https://open.bigmodel.cn/api/paas/v4",
  "model": "<你的GLM视觉模型ID>",
  "token": "<你的API Key>",
  "auth_header": "Authorization",
  "auth_prefix": "Bearer ",
  "extra_body": { "thinking": { "type": "enabled" } },
  "send_reasoning_effort": false,
  "effort_initial": "high",
  "effort_review": "high",
  "effort_final": "high",
  "max_tokens": 32000,
  "temperature": 0.0,
  "request_timeout_ms": 600000,
  "max_repair_rounds": 1,
  "max_parse_retries": 1
}
```

## 4. 火山引擎豆包（方舟 OpenAI 兼容）模板

`model` 填方舟控制台创建的**视觉模型推理接入点 ID**或当前可用的模型 ID；`api/v3` 为方舟兼容版本根示例。

```json
{
  "protocol": "openai",
  "endpoint": "https://ark.cn-beijing.volces.com/api/v3",
  "model": "<你的豆包视觉模型接入点ID>",
  "token": "<你的方舟API Key>",
  "auth_header": "Authorization",
  "auth_prefix": "Bearer ",
  "send_reasoning_effort": false,
  "effort_initial": "off",
  "effort_review": "high",
  "effort_final": "high",
  "max_tokens": 32000,
  "temperature": 0.0,
  "request_timeout_ms": 600000,
  "max_repair_rounds": 1,
  "max_parse_retries": 1
}
```

如豆包的该模型要求 `thinking` 原生字段，把它加到 `extra_body`（按供应商当前文档为准）。

## 5. DeepSeek Anthropic 兼容（默认/原路径，不回归）

旧配置无需加 `protocol`，仍按 `anthropic` 解析：`x-api-key`、`/v1/messages`、`thinking` + `output_config.effort`。原示例见 `docs/quality/evidence/R213/llm-provider.example.json`。

## 6. 适配边界与排错

- 错误响应里的 `error.message` 会显示在识别失败提示；HTTP 429/5xx 标记可重试，401/403/404 为配置/权限/模型 ID 问题，不要当识别错误刷重试。
- 该兼容层只改模型通信；旧识谱算法（按系统转录→盲读→差异校准→终审复核）没变。速度/准确率因模型而异，须按同一真值重测。
- V21-012 已把配置搬进应用设置页「设置 → 识别模型 → 识别模型与 API Key」（填写、保存、测试连接）；之后新 `core/recognition` 复用同一模型网关。
