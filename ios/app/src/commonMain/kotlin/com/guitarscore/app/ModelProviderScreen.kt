package com.guitarscore.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.guitarscore.app.llm.ModelProviderDraft
import com.guitarscore.app.llm.ModelProviderPreset
import com.guitarscore.app.llm.ModelProviderRegion
import com.guitarscore.app.llm.applyProviderPreset
import com.guitarscore.app.llm.buildProviderConfigJson
import com.guitarscore.app.llm.currentLlmTransport
import com.guitarscore.app.llm.loadModelProviderDraft
import com.guitarscore.app.llm.parseLlmModelConfig
import com.guitarscore.app.llm.providerSummary
import com.guitarscore.app.llm.readLlmProviderConfigText
import com.guitarscore.app.llm.selectProviderProtocol
import com.guitarscore.app.llm.updateProviderEndpoint
import com.guitarscore.app.llm.validateProviderDraft
import com.guitarscore.app.llm.writeLlmProviderConfigText
import com.guitarscore.core.llmomr.ModelRequest
import com.guitarscore.core.llmomr.ReasoningEffort
import kotlinx.coroutines.launch

/**
 * V21-012：应用内识别模型配置。
 * 只写本机应用私有文件；密钥输入框不回显已有密钥，保存成功后清空输入。不回传/不记录 token。
 */
@Composable
internal fun ModelProviderScreen(onBack: () -> Unit) {
    var draft by remember { mutableStateOf(loadModelProviderDraft(readLlmProviderConfigText())) }
    var notice by remember { mutableStateOf<String?>(null) }
    var noticeError by remember { mutableStateOf(false) }
    var presetHint by remember { mutableStateOf<String?>(null) }
    var region by remember { mutableStateOf(ModelProviderRegion.ALL) }
    var advancedAuth by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    Column(
        modifier = Modifier.fillMaxSize().background(PAPER).windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 24.dp, top = 6.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ChromeIconButton(onClick = onBack, description = "返回", icon = AppIcon.BACK)
            BasicText("识别模型与 API Key", style = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, color = INK))
        }
        Column(
            modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
            ) {
                Spacer(Modifier.height(10.dp))
                BasicText(
                    "配置只保存在这台设备；密钥只写应用私有文件，不进备份、日志或识别证据。",
                    style = TextStyle(fontSize = 13.sp, color = MUTED),
                )
                Spacer(Modifier.height(4.dp))
                BasicText(providerSummary(draft), style = TextStyle(fontSize = 13.sp, color = INK, fontWeight = FontWeight.SemiBold))
                Spacer(Modifier.height(14.dp))

                ProviderGroup("供应商模板（可改；不是支持名单）")
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (item in ModelProviderRegion.entries) {
                        ProviderButton(item.label, primary = region == item) {
                            region = item
                            presetHint = null
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (preset in ModelProviderPreset.entries.filter { region == ModelProviderRegion.ALL || it.region == region }) {
                        ProviderButton(preset.label, primary = false) {
                            draft = applyProviderPreset(draft, preset)
                            presetHint = preset.hint
                            notice = null
                        }
                    }
                }
                presetHint?.let {
                    Spacer(Modifier.height(6.dp))
                    BasicText(it, style = TextStyle(fontSize = 12.sp, color = MUTED))
                }

                Spacer(Modifier.height(14.dp))
                ProviderGroup("接口协议")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProviderButton("Anthropic 兼容", primary = draft.protocol == "anthropic") {
                        draft = selectProviderProtocol(draft, "anthropic"); notice = null
                    }
                    ProviderButton("OpenAI 兼容", primary = draft.protocol == "openai") {
                        draft = selectProviderProtocol(draft, "openai"); notice = null
                    }
                }
                Spacer(Modifier.height(4.dp))
                BasicText(
                    if (draft.protocol == "anthropic") "Anthropic Messages 兼容协议（DeepSeek 原网关、Anthropic 官方或自建兼容网关）。" else "OpenAI Chat Completions 兼容协议：OpenAI、Gemini、OpenRouter、GLM、豆包、通义、Kimi 以及 Ollama、LM Studio、vLLM、llama.cpp、SGLang、LocalAI、Jan 等本地/自托管服务。",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )

                Spacer(Modifier.height(14.dp))
                ProviderField("端点地址", draft.endpoint, { draft = updateProviderEndpoint(draft, it); notice = null }, "https://… 或 http://127.0.0.1:端口/v1", singleLine = true)
                Spacer(Modifier.height(10.dp))
                ProviderField("模型 ID / 接入点 ID", draft.model, { draft = draft.copy(model = it); notice = null }, "必须支持图片输入", singleLine = true)
                Spacer(Modifier.height(10.dp))
                ProviderField(
                    "API Key" + when {
                        draft.tokenOptional -> "（本地/免鉴权服务可留空）"
                        draft.hasStoredToken -> "（已保存，留空保持不变）"
                        else -> ""
                    },
                    draft.tokenInput,
                    { draft = draft.copy(tokenInput = it); notice = null },
                    when {
                        draft.tokenOptional -> "可留空；若服务端设置了 Key 再填"
                        draft.hasStoredToken -> "已保存；留空保持不变"
                        else -> "输入你的密钥"
                    },
                    singleLine = true,
                    password = true,
                )
                Spacer(Modifier.height(6.dp))
                ProviderButton(
                    if (draft.tokenOptional) "无需密钥：已开启（本地/自托管）" else "需要密钥；点此切换为无需密钥",
                    primary = draft.tokenOptional,
                ) { draft = draft.copy(tokenOptional = !draft.tokenOptional); notice = null }
                Spacer(Modifier.height(4.dp))
                BasicText(
                    "Ollama、LM Studio 等本机服务通常无需 Key。切到另一家供应商时不会沿用上一家的密钥或私有参数；在 iPad 上请用电脑的局域网地址，不要填 127.0.0.1。",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
                Spacer(Modifier.height(10.dp))
                ProviderField(
                    "供应商参数 extra_body（可选）",
                    draft.extraBodyText,
                    { draft = draft.copy(extraBodyText = it); notice = null },
                    "例如 {\"thinking\":{\"type\":\"enabled\"}}",
                    singleLine = false,
                )
                Spacer(Modifier.height(10.dp))
                ProviderButton(
                    if (advancedAuth) "收起认证与请求头（高级）" else "认证与请求头（高级）",
                    primary = false,
                ) { advancedAuth = !advancedAuth; notice = null }
                if (advancedAuth) {
                    Spacer(Modifier.height(8.dp))
                    ProviderField("认证头名称", draft.authHeader, { draft = draft.copy(authHeader = it); notice = null }, "Authorization / x-api-key / api-key", singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    ProviderField("认证前缀", draft.authPrefix, { draft = draft.copy(authPrefix = it); notice = null }, "Bearer （注意结尾空格）或留空", singleLine = true)
                    Spacer(Modifier.height(8.dp))
                    ProviderField("附加请求头 extra_headers（JSON 对象，可选）", draft.extraHeadersText, { draft = draft.copy(extraHeadersText = it); notice = null }, "例如 {\"HTTP-Referer\":\"https://example.com\"}", singleLine = false)
                    Spacer(Modifier.height(4.dp))
                    BasicText(
                        "只有自建网关或特殊认证才需要改。Azure OpenAI 用 api-key 且前缀留空；普通 Bearer 用 Authorization + 「Bearer 」。不要把 API Key 放进 extra_headers。",
                        style = TextStyle(fontSize = 12.sp, color = MUTED),
                    )
                }
                Spacer(Modifier.height(10.dp))
                ProviderGroup("推理档位字段")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ProviderButton(
                        if (draft.sendReasoningEffort) "已开启：发送 reasoning_effort" else "关闭：不发送 reasoning_effort",
                        primary = draft.sendReasoningEffort,
                    ) { draft = draft.copy(sendReasoningEffort = !draft.sendReasoningEffort); notice = null }
                }
                Spacer(Modifier.height(4.dp))
                BasicText(
                    "只在你确认该 OpenAI 兼容供应商支持 reasoning_effort 时开启；否则用 extra_body 配它的原生思考开关。未发送的档位不会被当成已调用最高推理。",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )

                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        ProviderField("最大输出 token", draft.maxTokensText, { draft = draft.copy(maxTokensText = it); notice = null }, "32000", singleLine = true, numeric = true)
                    }
                    Column(Modifier.weight(1f)) {
                        ProviderField("请求超时（毫秒）", draft.timeoutMsText, { draft = draft.copy(timeoutMsText = it); notice = null }, "600000", singleLine = true, numeric = true)
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ProviderButton("保存配置", primary = true) {
                        val error = validateProviderDraft(draft)
                        if (error != null) {
                            notice = error; noticeError = true
                        } else {
                            val json = buildProviderConfigJson(draft)
                            if (writeLlmProviderConfigText(json)) {
                                draft = loadModelProviderDraft(json)
                                notice = "已保存到本机。返回后下一次原谱识别会使用新配置。"; noticeError = false
                            } else {
                                notice = "保存失败：无法写入应用私有配置，请检查存储权限后重试。"; noticeError = true
                            }
                        }
                    }
                    ProviderButton(if (testing) "连接测试中…" else "测试连接（纯文本）", primary = false) {
                        if (testing) return@ProviderButton
                        val error = validateProviderDraft(draft)
                        if (error != null) {
                            notice = error; noticeError = true
                        } else {
                            val cfg = runCatching { parseLlmModelConfig(buildProviderConfigJson(draft)) }
                                .getOrElse { notice = "配置格式错误：${it.message}"; noticeError = true; return@ProviderButton }
                            testing = true; notice = null
                            scope.launch {
                                val result = runCatching {
                                    currentLlmTransport(cfg).send(
                                        cfg,
                                        ModelRequest(
                                            model = cfg.model,
                                            system = "你是接口连通性检查助手，只回复 OK，不要解释。",
                                            userText = "只回复 OK。",
                                            images = emptyList(),
                                            effort = ReasoningEffort.OFF,
                                            maxTokens = 16,
                                            temperature = 0.0,
                                        ),
                                    )
                                }
                                testing = false
                                result.onSuccess {
                                    notice = "连接成功：${it.text.trim().take(40).ifBlank { "（返回为空）" }}"; noticeError = false
                                }.onFailure {
                                    notice = "连接失败：${it.message ?: it::class.simpleName}"; noticeError = true
                                }
                            }
                        }
                    }
                }
                notice?.let {
                    Spacer(Modifier.height(8.dp))
                    BasicText(it, style = TextStyle(fontSize = 13.sp, color = if (noticeError) ERROR else INK, fontWeight = FontWeight.SemiBold))
                }
                Spacer(Modifier.height(10.dp))
                BasicText(
                    "本页只验证配置格式并保存；真实视觉模型是否可用、识谱准确率和速度要由你填入有效模型后用原谱实测。当前兼容层不改变识别算法。",
                    style = TextStyle(fontSize = 12.sp, color = MUTED),
                )
            }
        }
    }
}

@Composable
private fun ProviderGroup(text: String) {
    BasicText(
        text = text,
        modifier = Modifier.padding(start = 2.dp, bottom = 6.dp),
        style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MUTED),
    )
}

@Composable
private fun ProviderButton(label: String, primary: Boolean, onClick: () -> Unit) {
    BasicText(
        text = label,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (primary) ACCENT else CONTROL_BG)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (primary) ON_ACCENT else INK),
    )
}

@Composable
private fun ProviderField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    singleLine: Boolean,
    password: Boolean = false,
    numeric: Boolean = false,
) {
    Column {
        BasicText(label, style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = INK))
        Spacer(Modifier.height(4.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(CARD).padding(horizontal = 12.dp, vertical = 11.dp),
            textStyle = TextStyle(fontSize = 15.sp, color = INK),
            cursorBrush = SolidColor(ACCENT),
            singleLine = singleLine,
            minLines = if (singleLine) 1 else 3,
            visualTransformation = if (password) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = when {
                numeric -> KeyboardType.Number
                singleLine && (label.startsWith("端点") || label.startsWith("模型")) -> KeyboardType.Uri
                else -> KeyboardType.Text
            }),
            decorationBox = { inner ->
                Box(Modifier.heightIn(min = if (singleLine) 20.dp else 52.dp)) {
                    if (value.isEmpty()) BasicText(placeholder, style = TextStyle(fontSize = 14.sp, color = MUTED))
                    inner()
                }
            },
        )
    }
}
