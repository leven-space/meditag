package com.meditag.server.service;

import com.meditag.server.domain.Medicine;
import com.meditag.server.dto.MedicineRequest;
import com.meditag.server.repository.MedicineRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class MedicineService {

    private final MedicineRepository repository;

    /** 上报幂等：以 id 为键，存在则覆盖更新。 */
    public Medicine upsert(MedicineRequest req) {
        Instant now = Instant.now();
        Medicine m = repository.findById(req.id()).orElse(null);
        if (m == null) {
            m = Medicine.builder().id(req.id()).createdAt(now).build();
        }
        m.setName(req.name());
        m.setSpec(req.spec());
        m.setProducer(req.producer());
        m.setProductionDate(req.productionDate());
        m.setExpiryDate(req.expiryDate());
        m.setTraceCode(req.traceCode());
        m.setPhotoUrl(req.photoUrl());
        m.setNfcUid(req.nfcUid());
        m.setFamilyId(req.familyId());
        m.setMemberId(req.memberId());
        m.setUsageNote(req.usageNote());
        m.setSource(req.source() != null ? req.source() : "manual");
        m.setUpdatedAt(now);
        return repository.save(m);
    }

    public List<Medicine> listByFamily(String familyId) {
        return familyId == null ? repository.findAll() : repository.findByFamilyId(familyId);
    }

    public Medicine findById(String id) {
        return repository.findById(id).orElse(null);
    }
}
