package com.meditag.server.repository;

import com.meditag.server.domain.Family;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface FamilyRepository extends JpaRepository<Family, String> {
    List<Family> findByCreatedByUserId(String createdByUserId);
}
