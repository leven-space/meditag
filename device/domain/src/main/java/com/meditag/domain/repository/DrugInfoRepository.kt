package com.meditag.domain.repository

import com.meditag.domain.model.DrugInstruction

/**
 * 药品说明书要点查询（纯领域接口）。
 *
 * 当前单机模式实现为设备直连大模型实时整理（非官方说明书）；后续接入权威药品编码/说明书库时
 * 只需替换实现，不动 UI 与状态机。按架构铁律**实时调用**，不缓存、不排队、断网明确失败重试。
 */
interface DrugInfoRepository {
    /** 失败抛 [AiRecognitionException]；查不到可用信息返回 null。 */
    suspend fun lookup(name: String? = null, code: String? = null): DrugInstruction?
}
