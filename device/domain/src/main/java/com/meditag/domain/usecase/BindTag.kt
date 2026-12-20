package com.meditag.domain.usecase

import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException

/**
 * 标签绑定用例（纯 JVM，可单测）：标签写入自身 UID 成功后，把 UID 绑到实物板。
 * UID/packId 缺失属于本地状态错误，直接提示重试，不发无效请求。
 */
class BindTag(
    private val repository: MedicineRepository,
) {
    suspend operator fun invoke(tagUid: String, packId: String) {
        if (tagUid.isBlank() || packId.isBlank()) {
            throw MedicineRepositoryException("标签或药板信息缺失，请重新写入")
        }
        repository.bindTag(tagUid, packId)
    }
}
