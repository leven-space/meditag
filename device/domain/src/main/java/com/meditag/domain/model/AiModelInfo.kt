package com.meditag.domain.model

/**
 * 可选模型条目（纯领域模型）：来自 DashScope 原生模型列表或 OpenAI 兼容 `/models`。
 * 字段用于设置页展示与选择：模型 ID、上下文窗口、最大输出、是否支持图像输入等。
 */
data class AiModelInfo(
    val id: String,
    val name: String? = null,
    val description: String? = null,
    val contextWindow: Int? = null,
    val maxOutputTokens: Int? = null,
    val supportsVision: Boolean = false,
    val supportsReasoning: Boolean = false,
    val capabilities: List<String> = emptyList(),
    val source: String = SOURCE_DASHSCOPE,
) {
    companion object {
        const val SOURCE_DASHSCOPE = "dashscope"
        const val SOURCE_OPENAI = "openai"
    }
}

/** 连通性测试结果：成功时带耗时与模型回复片段；失败时带可读原因。 */
data class AiConnectionTest(
    val success: Boolean,
    val latencyMs: Long,
    val model: String,
    val reply: String? = null,
    val message: String,
)
