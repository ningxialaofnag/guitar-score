# 识别模型配置（开放式多供应商）

> 2026-12-22 · V21-011 / V21-012；同日按用户要求从「少量预设」扩展为开放式目录。**预设只是填写模板，不是支持名单，也不锁定模型 ID。** 密钥只在本机应用私有配置，绝不写仓库、聊天、日志或证据。

**推荐方式**：App「设置 → 识别模型 → 识别模型与 API Key」→ 选「全部 / 国内 / 国外 / 本地 / 自定义」→ 选模板或直接改字段 → 填模型 ID / API Key → 保存或点「测试连接（纯文本）」。需要私有认证方式时展开「认证与请求头（高级）」；本地免鉴权服务点「无需密钥」。

> 实测边界：当前只完成了请求构造、响应解析、配置保存与草稿逻辑的离线单测/JVM 编译；没有用户密钥，**未对任何云厂商或本地推理服务做真实联网/识谱实测**。模板端点和模型 ID 会随厂商变化，以你账号控制台当前文档为准；能否看图、速度、费用与准确率必须用本机配置后实跑确认。

## 1. 支持的接入协议

| 协议 | 请求形态 | 典型来源 |
|---|---|---|
| `openai` | OpenAI Chat Completions 兼容：`/chat/completions`，图片以 `image_url` data URL 传入 | OpenAI、Gemini 兼容端点、xAI、OpenRouter、Mistral、Groq、Together、Fireworks、DeepInfra、NVIDIA NIM、GitHub Models、Azure OpenAI；国内 GLM、豆包/方舟、通义/百炼、Kimi、硅基流动、混元、千帆、MiniMax；本地/自托管 Ollama、LM Studio、vLLM、llama.cpp server、SGLang、LocalAI、Jan；以及任意自建兼容网关 |
| `anthropic` | Anthropic Messages 兼容：`/v1/messages` | Anthropic 官方、DeepSeek 原网关、任意 Anthropic 兼容网关/代理 |
| 自定义 | 用 `extra_body` 加供应商参数；`auth_header` / `auth_prefix` / `extra_headers` 自定义认证；端点已带 `/chat/completions` 或 `/v1/messages` 时不重复追加 | Azure、网关、企业内部中转、自建服务 |

**不是万能适配**：只提供私有原生协议、且没有 OpenAI/Anthropic 兼容入口的服务不能仅靠模板工作，需要另写协议适配器。界面不会把「列了模板」说成「已真实调通」。所有模型都必须支持图片输入并返回可供程序解析的文本。

## 2. 模板目录（31 个，全部可改）

| 分类 | 模板 |
|---|---|
| 国内 | DeepSeek、智谱 GLM、火山方舟/豆包、阿里云百炼/通义千问、月之暗面 Kimi、硅基流动、腾讯混元、百度千帆、MiniMax |
| 国外 | OpenAI、Anthropic（原生协议）、Google Gemini（兼容端点）、xAI Grok、OpenRouter、Groq、Mistral AI、Together AI、Fireworks AI、DeepInfra、NVIDIA NIM、GitHub Models、Azure OpenAI |
| 本地/自托管 | Ollama、LM Studio、vLLM、llama.cpp server、SGLang、LocalAI、Jan |
| 自定义 | 自定义 OpenAI 兼容、自定义 Anthropic 兼容 |

- 云端模板默认不写死模型 ID；除 DeepSeek 原默认 `deepseek-flash` 外，要求你填写自己账号可用的视觉模型 ID / 接入点 ID。端点根、认证头、协议随模板填入，可继续修改。
- 本地模板默认 `http://127.0.0.1:<端口>/v1` 并开启「无需密钥」。**在 iPad/手机上 `127.0.0.1` 是设备自己**；连接电脑/局域网服务器时改成其局域网 IP（如 `http://192.168.1.x:11434/v1`），并确保服务监听地址允许局域网访问。Ollama、LM Studio、vLLM、llama.cpp、SGLang 等都提供 OpenAI 兼容 `/v1`。
- Azure 模板的端点已带完整 `/chat/completions?api-version=…` 与 `api-key` 头、空前缀；替换 `{resource}`、`{deployment}`、版本号，模型填部署名。带查询串的完整端点不会被再次拼接 `/chat/completions`。
- OpenRouter、Together、Fireworks 等使用 `vendor/model` 形式完整 ID；模板不替你猜哪个是视觉模型。

## 3. 配置字段（应用私有 `llm-provider.json`）

| 平台 | 路径 |
|---|---|
| iPad / iPhone | App `Documents/llm-provider.json`（也可用环境变量 `GUITAR_SCORE_LLM_CONFIG` 指定路径） |
| Android | 应用私有 `files/llm-provider.json` |
| 桌面 JVM 测试 | `~/Documents/guitar-score-llm-provider.json` |

| 字段 | 说明 |
|---|---|
| `protocol` | `"anthropic"` 或 `"openai"`；旧配置没有该字段仍按 `anthropic` |
| `endpoint` | 版本根或完整请求端点；OpenAI 兼容默认追加 `/chat/completions`，Anthropic 兼容按 `/v1`、`/v1/messages` 规范补全，已完整给出不重复追加 |
| `model` | 视觉模型 ID / 接入点 ID / Azure 部署名；由你填写，不由供应商预设限定 |
| `token` | API Key；可缺省（本地/免鉴权服务） |
| `api_key_optional` | UI 的「无需密钥」状态；仅允许空 token，不代表跳过图片/协议要求 |
| `auth_header` / `auth_prefix` | 默认 OpenAI 兼容 `Authorization` + `"Bearer "`，Anthropic `x-api-key` + 空；可改成 Azure `api-key` 等 |
| `extra_headers` | 可选附加请求头 JSON 对象（值均为字符串）；**不要把 API Key 放这里** |
| `extra_body` | 可选供应商原生请求字段（JSON 对象），合入请求体，如 `{"thinking":{"type":"enabled"}}`；不写日志/证据 |
| `send_reasoning_effort` | OpenAI 兼容默认 `false`，不自动发 `reasoning_effort`；只有在确认供应商支持时才开，否则用它的原生思考开关。未真实发送的档位不得算最高推理 |
| `effort_initial` / `effort_review` / `effort_final` | 旧识别引擎的档位意图；Anthropic 协议会发送 `output_config.effort` |
| `max_tokens` / `temperature` / `request_timeout_ms` | 生成上限、温度、单次超时（毫秒） |
| `max_repair_rounds` / `max_parse_retries` | 旧引擎复核轮数/解析重试上限 |

### 密钥切换保护

- 已有密钥不回显；留空且仍指向同一主机的供应商时保持原密钥。
- 切换模板（或手动把端点主机改到另一家）时，**旧密钥、`extra_body`、`extra_headers` 自动清空**，旧密钥不会被发送给新主机；切换后在保存/识别前重新填新家的 Key（本地模板可留空）。
- 同一主机内改路径或协议保留密钥；协议默认认证头/前缀随协议切换，自定义认证值保留。
- 无 token 时传输层完全不发送认证头；本地模板保存内容不含 `token` 字段。

## 4. 旧配置兼容与排错

- 旧 DeepSeek 配置无需 `protocol`、`api_key_optional`、`auth_header` 等新字段：仍按 `anthropic` + 原 DeepSeek 网关读取，旧密钥保留。原来需要 token 的旧配置不能把 token 删掉后冒充满血配置。
- HTTP 429/5xx 标记可重试，401/403/404 是 Key/权限/模型 ID/端点问题，不要当识谱错误刷重试。连接测试是纯文本、16 token，不代表模型能识图。
- 本兼容层只改模型通信与配置；旧识谱算法不变，新 `core/recognition` 后续复用同一传输边界。模型能否达到验收准确率/速度必须另测，不能由兼容性或模板推断。
