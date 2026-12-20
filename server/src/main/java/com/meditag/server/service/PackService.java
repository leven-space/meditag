package com.meditag.server.service;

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
import java.util.*;

/** 实物板：追加板（整体事务）与板级状态更新。 */
@Service
@RequiredArgsConstructor
public class PackService {

    private final MedicineRepository medicineRepository;
    private final MedicinePackRepository packRepository;
    private final NfcTagRepository tagRepository;
    private final TagService tagService;
    private final Clock clock;

    /** POST /packs：为既有批次追加实物板（1..N 板 + 各板标签，一次事务）。 */
    @Transactional
    public List<PackWithTag> appendPacks(PackAppendRequest req, String familyId) {
        medicineRepository.findById(req.medicineId())
                .filter(m -> familyId.equals(m.getFamilyId()))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND",
                        "药品批次不存在: " + req.medicineId()));
        return upsertPacks(req.medicineId(), req.packs(), familyId);
    }

    /** 同 medicineId + packIndex 覆盖（幂等）；tag 按 uid upsert。失败由外层事务整体回滚。 */
    @Transactional
    public List<PackWithTag> upsertPacks(String medicineId, List<PackRequest> packs, String familyId) {
        if (packs == null || packs.isEmpty()) {
            return List.of();
        }
        validatePacks(packs);
        Instant now = clock.instant();
        List<PackWithTag> result = new ArrayList<>();

        for (PackRequest pr : packs) {
            MedicinePack pack = packRepository.findById(pr.id()).orElse(null);
            if (pack != null && !medicineId.equals(pack.getMedicineId())) {
                throw new ApiException(HttpStatus.CONFLICT, "PACK_CONFLICT",
                        "实物板已属于其他药品",
                        Map.of("packId", pr.id(), "medicineId", pack.getMedicineId()));
            }
            if (pack != null && pack.getFamilyId() != null
                    && !pack.getFamilyId().equals(familyId)) {
                throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND",
                        "实物板不存在: " + pr.id());
            }
            if (pack == null) {
                pack = packRepository.findByMedicineIdAndPackIndex(medicineId, pr.packIndex())
                        .orElse(null);
            } else {
                Optional<MedicinePack> occupied = packRepository
                        .findByMedicineIdAndPackIndex(medicineId, pr.packIndex());
                if (occupied.isPresent() && !occupied.get().getId().equals(pack.getId())) {
                    throw new ApiException(HttpStatus.CONFLICT, "PACK_INDEX_CONFLICT",
                            "板序号已被其他实物板占用: " + pr.packIndex(),
                            Map.of("packIndex", pr.packIndex()));
                }
            }

            if (pack == null) {
                pack = MedicinePack.builder()
                        .id(pr.id())
                        .familyId(familyId)
                        .medicineId(medicineId)
                        .packIndex(pr.packIndex())
                        .status("sealed")
                        .createdAt(now)
                        .updatedAt(now)
                        .build();
            } else {
                pack.setPackIndex(pr.packIndex());
                pack.setFamilyId(familyId);
                pack.setUpdatedAt(now);
            }
            pack = packRepository.save(pack);

            NfcTag tag;
            if (pr.tag() != null) {
                tag = tagService.bindTag(pr.tag(), pack.getId(), true);
            } else {
                tag = tagRepository.findByPackId(pack.getId()).stream().findFirst().orElse(null);
            }
            result.add(PackWithTag.of(pack, tag));
        }
        return result;
    }

    /** PATCH /packs/{id}：标记开封/用完；只改板状态，不动药品效期与其他板。 */
    @Transactional
    public MedicinePack updatePack(String id, PackUpdateRequest req, String familyId) {
        MedicinePack pack = packRepository.findById(id)
                .filter(p -> familyId.equals(p.getFamilyId()))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND",
                        "实物板不存在: " + id));
        Instant now = clock.instant();
        pack.setStatus(req.status());
        if ("opened".equals(req.status())) {
            pack.setOpenedAt(req.openedAt() != null ? req.openedAt() : now);
        } else if (req.openedAt() != null) {
            pack.setOpenedAt(req.openedAt());
        }
        pack.setUpdatedAt(now);
        return packRepository.save(pack);
    }

    private void validatePacks(List<PackRequest> packs) {
        Set<String> ids = new HashSet<>();
        Set<Integer> indexes = new HashSet<>();
        Set<String> uids = new HashSet<>();
        for (PackRequest pr : packs) {
            if (!ids.add(pr.id())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "DUPLICATE_PACK_ID",
                        "同一请求中实物板 id 重复: " + pr.id());
            }
            if (!indexes.add(pr.packIndex())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "DUPLICATE_PACK_INDEX",
                        "同一请求中板序号重复: " + pr.packIndex());
            }
            if (pr.tag() != null && !uids.add(pr.tag().uid())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "DUPLICATE_TAG_UID",
                        "同一请求中标签 UID 重复: " + pr.tag().uid());
            }
        }
    }
}
