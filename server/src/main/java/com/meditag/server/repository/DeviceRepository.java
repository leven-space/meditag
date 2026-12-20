package com.meditag.server.repository;

import com.meditag.server.domain.Device;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface DeviceRepository extends JpaRepository<Device, String> {
    Optional<Device> findByTokenHashAndStatus(String tokenHash, String status);
    List<Device> findByFamilyIdOrderByPairedAtDesc(String familyId);
    Optional<Device> findByIdAndFamilyId(String id, String familyId);
}
