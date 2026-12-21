package com.meditag.domain.usecase

import com.meditag.domain.model.Drug
import com.meditag.domain.model.MedicineFormValidator
import com.meditag.domain.model.Pack
import com.meditag.domain.model.RegisteredPack
import com.meditag.domain.repository.MedicineRepository
import com.meditag.domain.repository.MedicineRepositoryException

/** 修改已有药组与批次（盒）字段：统一校验药名与日期后再落库。 */
class UpdateMedicine(private val repository: MedicineRepository) {
    suspend operator fun invoke(drug: Drug, pack: Pack): RegisteredPack {
        MedicineFormValidator.validate(drug.name, pack.productionDate, pack.expiryDate)?.let {
            throw MedicineRepositoryException(it)
        }
        return repository.updatePack(drug.copy(name = drug.name.trim()), pack)
    }
}

/** 删除一盒（批次）及其照片与药板标签绑定；药组无盒时一并删除。 */
class DeletePack(private val repository: MedicineRepository) {
    suspend operator fun invoke(packId: String) {
        if (packId.isBlank()) throw MedicineRepositoryException("找不到要删除的药盒记录")
        repository.deletePack(packId)
    }
}
