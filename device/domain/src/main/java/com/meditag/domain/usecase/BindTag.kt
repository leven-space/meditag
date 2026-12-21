package com.meditag.domain.usecase

import com.meditag.domain.model.Pack
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException

/**
 * 标签绑定用例（纯 JVM，可单测）：标签写入自身 UID 成功后，把 UID 绑到指定药板。
 * 同一 UID 全局只属于一块板；同一药板重写替换旧 UID。UID/packId/boardId 缺失直接提示重试。
 */
class BindTag(
    private val repository: MedicineRepository,
) {
    suspend operator fun invoke(tagUid: String, packId: String, boardId: String): Pack {
        if (tagUid.isBlank() || packId.isBlank() || boardId.isBlank()) {
            throw MedicineRepositoryException("标签或药板信息缺失，请重新写入")
        }
        return repository.bindBoardTag(packId, boardId, tagUid.trim())
    }
}
