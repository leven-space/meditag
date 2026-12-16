package com.meditag.server.repository;

import com.meditag.server.domain.Medicine;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface MedicineRepository extends JpaRepository<Medicine, String> {
    List<Medicine> findByFamilyId(String familyId);
}
