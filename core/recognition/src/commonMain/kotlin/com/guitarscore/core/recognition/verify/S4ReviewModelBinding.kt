package com.guitarscore.core.recognition.verify

import com.guitarscore.core.recognition.ModelProfile

/**
 * 引擎在调用 reviewer 之前确定本次实际有效 [ModelProfile] 的边界。
 *
 * 实现只能计算 profile，不能换掉红点、工作稿或裁图。引擎把返回的 profile 同时用于
 * 传给 reviewer 的 [S4ReviewRequest]、`buildCall` 的 `EvidenceCall` 与缓存键。
 */
fun interface S4ReviewModelBinder {
    fun bind(request: S4ReviewRequest): ModelProfile
}

/**
 * 纯离线绑定：用 v81 一次性 S4 请求构造器计算本次提示词与参数摘要并返回有效 profile。
 *
 * 不发送请求、不调用模型、不写证据。采用非默认 [config] 时，后续 reviewer 必须用同一
 * config 构造实际 [com.guitarscore.core.recognition.identify.RecognitionModelRequest]。
 */
class S4OneShotReviewModelBinder(
    private val config: S4OneShotRequestConfig = S4OneShotRequestConfig(),
) : S4ReviewModelBinder {
    override fun bind(request: S4ReviewRequest): ModelProfile =
        S4OneShotRequestFactory.prepare(request, config).request.model
}
