package com.meditag.server.service;

import com.meditag.server.domain.Medicine;
import com.meditag.server.domain.MedicinePack;
import com.meditag.server.domain.NfcTag;
import com.meditag.server.dto.InventoryItem;
import com.meditag.server.dto.MedicineDetailResponse;
import com.meditag.server.dto.MedicineRequest;
import com.meditag.server.dto.PackWithTag;
import com.meditag.server.exception.ApiException;
import com.meditag.server.repository.MedicinePackRepository;
import com.meditag.server.repository.MedicineRepository;
import com.meditag.server.repository.NfcTagRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class MedicineService {

    static final String PACK_SEALED = "sealed";
    static final String PACK_USED_UP = "used_up";

    private final MedicineRepository repository;
    private final MedicinePackRepository packRepository;
    private final NfcTagRepository tagRepository;
    private final ExpiryStatusCalculator expiryStatusCalculator;

    /**
     * 多板建档：一个事务内落 1 Medicine + N Pack + N Tag，失败整体回滚（契约 §3.1）。
     * 以 id 为幂等键，同 id 重复上报按覆盖更新处理。
     */
    @Transactional
    public MedicineDetailResponse upsert(MedicineRequest req) {
        Instant now = Instant.now();
        List<MedicineRequest.PackRequest> packs =
                req.packs() == null ? List.of() : req.packs();
        validatePacks(packs);
        assertNoDuplicateBatch(req);

        Medicine medicine = repository.findById(req.id()).orElse(null);
        if (medicine == null) {
            medicine = Medicine.builder().id(req.id()).createdAt(now).build();
        }
        medicine.setName(req.name());
        medicine.setSpec(req.spec());
        medicine.setProducer(req.producer());
        medicine.setProductionDate(req.productionDate());
        medicine.setExpiryDate(req.expiryDate());
        medicine.setBatchNo(req.batchNo());
        medicine.setTraceCode(req.traceCode());
        medicine.setPhotoUrl(req.photoUrl());
        medicine.setFamilyId(req.familyId());
        medicine.setMemberId(req.memberId());
        medicine.setUsageNote(req.usageNote());
        medicine.setSource(req.source() != null ? req.source() : "manual");
        medicine.setIdentitySource(req.identitySource() != null ? req.identitySource() : "manual");
        medicine.setNeedsTag(req.needsTag() != null ? req.needsTag() : packs.isEmpty());
        medicine.setUpdatedAt(now);
        repository.save(medicine);

        return new MedicineDetailResponse(medicine, replacePacks(medicine.getId(), packs, now));
    }

    /** 板与标签整体替换；已存在的板保留其开封状态（重复上报不丢板状态）。 */
    private List<PackWithTag> replacePacks(String medicineId,
                                           List<MedicineRequest.PackRequest> packs,
                                           Instant now) {
        Map<String, MedicinePack> existing = new LinkedHashMap<>();
        for (MedicinePack pack : packRepository.findByMedicineIdOrderByPackIndexAsc(medicineId)) {
            existing.put(pack.getId(), pack);
        }

        Set<String> submittedIds = new HashSet<>();
        for (MedicineRequest.PackRequest p : packs) submittedIds.add(p.id());
        List<String> removedIds = existing.keySet().stream()
                .filter(id -> !submittedIds.contains(id))
                .toList();
        if (!removedIds.isEmpty()) {
            tagRepository.deleteByPackIdIn(removedIds);
            packRepository.deleteAllById(removedIds);
        }

        List<PackWithTag> result = new ArrayList<>();
        for (MedicineRequest.PackRequest reqPack : packs) {
            MedicinePack pack = existing.get(reqPack.id());
            if (pack == null) {
                pack = MedicinePack.builder()
                        .id(reqPack.id())
                        .medicineId(medicineId)
                        .status(PACK_SEALED)
                        .createdAt(now)
                        .build();
            }
            pack.setPackIndex(reqPack.packIndex());
            pack.setUpdatedAt(now);
            packRepository.save(pack);
            result.add(new PackWithTag(pack, bindTag(pack.getId(), reqPack.tagUid(),
                    reqPack.writeStatus(), medicineId, now)));
        }
        result.sort((a, b) -> Integer.compare(a.pack().getPackIndex(), b.pack().getPackIndex()));
        return result;
    }

    /** 绑定该板标签：uid 为空则清空该板标签；同药内允许重绑，跨药抢占报 409。 */
    private NfcTag bindTag(String packId, String rawUid, String writeStatus,
                           String medicineId, Instant now) {
        String uid = TagUid.normalize(rawUid);
        List<NfcTag> currentTags = tagRepository.findByPackIdIn(List.of(packId));
        if (uid == null) {
            if (!currentTags.isEmpty()) tagRepository.deleteAll(currentTags);
            return null;
        }
        assertUidAvailable(uid, medicineId);

        List<NfcTag> stale = currentTags.stream().filter(t -> !t.getUid().equals(uid)).toList();
        if (!stale.isEmpty()) tagRepository.deleteAll(stale);

        NfcTag tag = tagRepository.findById(uid).orElse(null);
        if (tag == null) {
            tag = NfcTag.builder().uid(uid).createdAt(now).build();
        }
        tag.setPackId(packId);
        tag.setWriteStatus(writeStatus != null ? writeStatus : "ok");
        tag.setWrittenAt(now);
        return tagRepository.save(tag);
    }

    /** 标签已被其他药品的板占用 → 409（写坏重贴走 /tags/bind，不在此静默抢占）。 */
    void assertUidAvailable(String uid, String medicineId) {
        NfcTag tag = tagRepository.findById(uid).orElse(null);
        if (tag == null) return;
        MedicinePack owner = packRepository.findById(tag.getPackId()).orElse(null);
        if (owner != null && !Objects.equals(owner.getMedicineId(), medicineId)) {
            throw new ApiException(HttpStatus.CONFLICT, "UID_ALREADY_BOUND",
                    "标签已被其他药品占用", Map.of("uid", uid,
                    "medicineId", owner.getMedicineId()));
        }
    }

    private void validatePacks(List<MedicineRequest.PackRequest> packs) {
        Set<Integer> indexes = new HashSet<>();
        Set<String> ids = new HashSet<>();
        for (MedicineRequest.PackRequest p : packs) {
            if (p.packIndex() == null || p.packIndex() < 1) {
                throw ApiException.validation("packIndex 必须从 1 开始");
            }
            if (!indexes.add(p.packIndex())) {
                throw ApiException.validation("packIndex 重复：" + p.packIndex());
            }
            if (!ids.add(p.id())) {
                throw ApiException.validation("pack id 重复：" + p.id());
            }
        }
    }

    /** 批号/追溯码去重：同家庭下已存在另一 id 视为重复建档（契约 §3.1）。 */
    private void assertNoDuplicateBatch(MedicineRequest req) {
        if (hasText(req.batchNo())) {
            repository.findByBatchNo(req.batchNo()).stream()
                    .filter(x -> !x.getId().equals(req.id()))
                    .filter(x -> Objects.equals(x.getFamilyId(), req.familyId()))
                    .findFirst()
                    .ifPresent(x -> {
                        throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_BATCH_NO",
                                "同批号已建档", Map.of("existingMedicineId", x.getId()));
                    });
        }
        if (hasText(req.traceCode())) {
            repository.findByTraceCode(req.traceCode()).stream()
                    .filter(x -> !x.getId().equals(req.id()))
                    .filter(x -> Objects.equals(x.getFamilyId(), req.familyId()))
                    .findFirst()
                    .ifPresent(x -> {
                        throw new ApiException(HttpStatus.CONFLICT, "DUPLICATE_TRACE_CODE",
                                "同追溯码已建档", Map.of("existingMedicineId", x.getId()));
                    });
        }
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    /** 批次详情：药品 + 全部板与标签；不存在 → 404。 */
    @Transactional(readOnly = true)
    public MedicineDetailResponse detail(String id) {
        Medicine medicine = repository.findById(id)
                .orElseThrow(() -> ApiException.notFound("药品批次不存在：" + id));
        List<MedicinePack> packs = packRepository.findByMedicineIdOrderByPackIndexAsc(id);
        List<PackWithTag> items = packs.stream()
                .map(p -> new PackWithTag(p, tagRepository.findFirstByPackId(p.getId()).orElse(null)))
                .toList();
        return new MedicineDetailResponse(medicine, items);
    }

    /** 库存列表：按批次返回过期状态与板数，可按 status 过滤（服务端口径与设备端一致）。 */
    public List<InventoryItem> listInventory(String familyId, String status) {
        LocalDate today = LocalDate.now();
        List<Medicine> medicines = familyId == null
                ? repository.findAll()
                : repository.findByFamilyId(familyId);
        List<InventoryItem> items = new ArrayList<>();
        for (Medicine m : medicines) {
            String resultStatus = expiryStatusCalculator.calculate(m.getExpiryDate(), today)
                    .name().toLowerCase(Locale.ROOT);
            if (status != null && !status.isBlank() && !status.equalsIgnoreCase(resultStatus)) {
                continue;
            }
            long packCount = packRepository.countByMedicineId(m.getId());
            long remaining = packRepository.countByMedicineIdAndStatusNot(m.getId(), PACK_USED_UP);
            items.add(new InventoryItem(m, packCount, remaining, resultStatus));
        }
        return items;
    }

    public Medicine findById(String id) {
        return repository.findById(id).orElse(null);
    }
}
