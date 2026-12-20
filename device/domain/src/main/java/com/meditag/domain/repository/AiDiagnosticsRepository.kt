package com.meditag.domain.repository

import com.meditag.domain.config.AiSettings
import com.meditag.domain.model.AiConnectionTest
import com.meditag.domain.model.AiModelInfo

/**
 * AI 诊断仓储（纯领域端口）：模型列表/参数获取 + 连通性测试。
 * 单机模式下由 data 层直连 DashScope（原生模型列表优先、OpenAI 兼容兜底）实现。
 */
interface AiDiagnosticsRepository {
    /** 拉取可用模型列表（支持图像输入的排前面）；失败抛 [AiDiagnosticsException]。 */
    suspend fun listModels(settings: AiSettings): List<AiModelInfo>

    /** 用当前配置（无需先保存）发一次最小对话请求，返回成功/失败与耗时。 */
    suspend fun testConnection(settings: AiSettings): AiConnectionTest
}

/** 模型列表/连通性诊断失败，message 为面向用户可读原因。 */
class AiDiagnosticsException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
