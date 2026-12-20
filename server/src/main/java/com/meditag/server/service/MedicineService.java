package com.meditag.server.service;

import com.meditag.server.domain.Medicine;
import com.meditag.server.domain.MedicinePack;
import com.meditag.server.domain.NfcTag;
import com.meditag.server.dto.*;
import com.meditag.server.exception.ApiException;
import com.meditag.server.repository.MedicinePackRepository;
import com.meditag.server.repository.MedicineRepository;
import com.meditag.server.repository.NfcTagRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** 药品批次：多板建档一次事务、更新、详情与库存列表。 */
@Service
@RequiredArgsConstructor
public class MedicineService {

    private final MedicineRepository repository;
    private final MedicinePackRepository packRepository;
    private final NfcTagRepository tagRepository;
    private final PackService packService;
    private final ExpiryStatusCalculator expiryStatusCalculator;
    private final Clock clock;

    /**
     * POST /medicines：1 Medicine + N Pack + N Tag 一次事务落库。
     * 失败整体回滚（不出现「药建了、板没建全」）；以 medicine.id 幂等。
     */
    /** 登录用户建档：同 id 重试按幂等更新处理。 */
    @Transactional
    public MedicineDetail createBatch(RegisterMedicineRequest req, String familyId) {
        return createBatch(req, familyId, false);
    }

    @Transactional
    public MedicineDetail createBatch(RegisterMedicineRequest req, String familyId, boolean createOnly) {
        MedicineRequest mr = req.medicine();
        Instant now = clock.instant();

        Optional<Medicine> dup = findDuplicate(mr, mr.id(), familyId);
        if (dup.isPresent()) {
            throw duplicateBatch(dup.get().getId());
        }

        Medicine existing = repository.findById(mr.id()).orElse(null);
        if (existing != null && createOnly) {
            throw new ApiException(HttpStatus.FORBIDDEN, "DEVICE_READ_ONLY",
                    "设备只能新建档案，修改请在网页端操作");
        }
        if (existing != null && !familyId.equals(existing.getFamilyId())) {
            throw notFound(mr.id());
        }
        Medicine m = existing != null
                ? existing
                : Medicine.builder().id(mr.id()).createdAt(now).build();
        applyFields(m, mr, now);
        m.setFamilyId(familyId);

        List<PackRequest> packs = req.packs() == null ? List.of() : req.packs();
        boolean hasTag = packs.stream().anyMatch(p -> p.tag() != null);
        m.setNeedsTag(!hasTag && Boolean.TRUE.equals(mr.needsTag()));
        m = repository.save(m);

        if (!packs.isEmpty()) {
            packService.upsertPacks(m.getId(), packs, familyId);
        }
        return getDetail(m.getId(), familyId);
    }

    /** PUT /medicines/{id}：只更新批次层字段，不动 Pack/Tag。 */
    @Transactional
    public Medicine updateMedicine(String id, MedicineRequest req, String familyId) {
        if (!id.equals(req.id())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ID_MISMATCH",
                    "路径 id 与请求体 id 不一致");
        }
        Medicine m = repository.findById(id)
                .filter(x -> familyId.equals(x.getFamilyId()))
                .orElseThrow(() -> notFound(id));
        Optional<Medicine> dup = findDuplicate(req, id, familyId);
        if (dup.isPresent()) {
            throw duplicateBatch(dup.get().getId());
        }
        applyFields(m, req, clock.instant());
        return repository.save(m);
    }

    /** GET /medicines/{id}：批次 + 所有板/标签。 */
    @Transactional(readOnly = true)
    public MedicineDetail getDetail(String id, String familyId) {
        Medicine m = repository.findById(id)
                .filter(x -> familyId.equals(x.getFamilyId()))
                .orElseThrow(() -> notFound(id));
        List<PackWithTag> packs = packRepository.findByMedicineIdOrderByPackIndexAsc(id).stream()
                .map(p -> PackWithTag.of(p, firstTag(p.getId())))
                .toList();
        return new MedicineDetail(m, packs);
    }

    /** GET /medicines?status=：当前家庭按批次列表，附板数与过期状态。 */
    @Transactional(readOnly = true)
    public List<MedicineSummary> listSummaries(String familyId, String status) {
        LocalDate today = LocalDate.now(clock);
        return listByFamily(familyId).stream()
                .map(m -> {
                    List<MedicinePack> packs =
                            packRepository.findByMedicineIdOrderByPackIndexAsc(m.getId());
                    String resultStatus = expiryStatusCalculator
                            .calculate(m.getExpiryDate(), today).name().toLowerCase(Locale.ROOT);
                    return MedicineSummary.of(m, packs, resultStatus);
                })
                .filter(s -> status == null || status.isBlank() || status.equals(s.resultStatus()))
                .toList();
    }

    public List<Medicine> listByFamily(String familyId) {
        return familyId == null ? List.of() : repository.findByFamilyId(familyId);
    }

    private NfcTag firstTag(String packId) {
        return tagRepository.findByPackId(packId).stream().findFirst().orElse(null);
    }

    private void applyFields(Medicine m, MedicineRequest req, Instant now) {
        m.setName(req.name());
        m.setSpec(req.spec());
        m.setProducer(req.producer());
        m.setProductionDate(req.productionDate());
        m.setExpiryDate(req.expiryDate());
        m.setBatchNo(req.batchNo());
        m.setTraceCode(req.traceCode());
        m.setPhotoUrl(req.photoUrl());
        m.setMemberId(req.memberId());
        m.setUsageNote(req.usageNote());
        if (req.source() != null) {
            m.setSource(req.source());
        } else if (m.getSource() == null) {
            m.setSource("manual");
        }
        m.setIdentitySource(req.identitySource());
        if (req.needsTag() != null) {
            m.setNeedsTag(req.needsTag());
        }
        m.setUpdatedAt(now);
    }

    /** 批号/追溯码去重（同家庭内，排除自身以支持幂等重试）。 */
    private Optional<Medicine> findDuplicate(MedicineRequest req, String excludeId, String familyId) {
        boolean hasBatch = !isBlank(req.batchNo());
        boolean hasTrace = !isBlank(req.traceCode());
        if (!hasBatch && !hasTrace) {
            return Optional.empty();
        }
        return listByFamily(familyId).stream()
                .filter(x -> !x.getId().equals(excludeId))
                .filter(x -> (hasBatch && req.batchNo().equals(x.getBatchNo()))
                        || (hasTrace && req.traceCode().equals(x.getTraceCode())))
                .findFirst();
    }

    /** 跨家庭不可见：统一 404，避免被用来枚举他人药品。 */
    private ApiException notFound(String id) {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "药品批次不存在: " + id);
    }

    private ApiException duplicateBatch(String existingMedicineId) {
        return new ApiException(HttpStatus.CONFLICT, "DUPLICATE_BATCH",
                "已建档，是给同一盒追加板吗",
                java.util.Map.of("existingMedicineId", existingMedicineId));
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
