package com.meditag.server.repository;

import com.meditag.server.domain.Medicine;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface MedicineRepository extends JpaRepository<Medicine, String> {
    List<Medicine> findByFamilyId(String familyId);

    /** 同批号/同追溯码查重（多板建档去重提示）。 */
    List<Medicine> findByBatchNo(String batchNo);

    List<Medicine> findByTraceCode(String traceCode);
}
