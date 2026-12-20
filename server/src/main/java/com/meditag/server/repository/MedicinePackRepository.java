package com.meditag.server.repository;

import com.meditag.server.domain.MedicinePack;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface MedicinePackRepository extends JpaRepository<MedicinePack, String> {

    List<MedicinePack> findByMedicineIdOrderByPackIndexAsc(String medicineId);

    Optional<MedicinePack> findByMedicineIdAndPackIndex(String medicineId, Integer packIndex);

    long countByStatus(String status);

    long countByFamilyId(String familyId);

    long countByFamilyIdAndStatus(String familyId, String status);
}
