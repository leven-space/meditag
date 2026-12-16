package com.meditag.server.repository;

import com.meditag.server.domain.MedicinePack;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface MedicinePackRepository extends JpaRepository<MedicinePack, String> {

    List<MedicinePack> findByMedicineIdOrderByPackIndexAsc(String medicineId);

    Optional<MedicinePack> findByMedicineIdAndPackIndex(String medicineId, Integer packIndex);

    long countByMedicineId(String medicineId);

    /** 未用完的板数（remainingPacks 统计口径）。 */
    long countByMedicineIdAndStatusNot(String medicineId, String status);

    long countByStatusNot(String status);
}
