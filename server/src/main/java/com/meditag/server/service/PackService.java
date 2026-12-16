package com.meditag.server.service;

import com.meditag.server.domain.Medicine;
import com.meditag.server.domain.MedicinePack;
import com.meditag.server.domain.NfcTag;
import com.meditag.server.dto.PackAppendRequest;
import com.meditag.server.dto.PackStatusRequest;
import com.meditag.server.dto.PackWithTag;
import com.meditag.server.dto.TagBindRequest;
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
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** 实物板与标签的增量操作：追加板、开封/用完、重绑标签（契约 §3.5–§3.7）。 */
@Service
@RequiredArgsConstructor
public class PackService {

    private static final Set<String> ALLOWED_STATUS = Set.of("sealed", "opened", "used_up");

    private final MedicineRepository medicineRepository;
    private final MedicinePackRepository packRepository;
    private final NfcTagRepository tagRepository;
    private final MedicineService medicineService;

    @Transactional
    public PackWithTag append(PackAppendRequest req) {
        Medicine medicine = medicineRepository.findById(req.medicineId())
                .orElseThrow(() -> ApiException.notFound("药品批次不存在：" + req.medicineId()));
        packRepository.findByMedicineIdAndPackIndex(req.medicineId(), req.packIndex())
                .ifPresent(p -> {
                    throw new ApiException(HttpStatus.CONFLICT, "PACK_INDEX_CONFLICT",
                            "该药已存在第 " + req.packIndex() + " 板",
                            Map.of("packId", p.getId()));
                });

        Instant now = Instant.now();
        MedicinePack pack = packRepository.save(MedicinePack.builder()
                .id(req.id())
                .medicineId(medicine.getId())
                .packIndex(req.packIndex())
                .status("sealed")
                .createdAt(now)
                .updatedAt(now)
                .build());

        String uid = TagUid.normalize(req.tagUid());
        NfcTag tag = null;
        if (uid != null) {
            medicineService.assertUidAvailable(uid, medicine.getId());
            tag = tagRepository.save(NfcTag.builder()
                    .uid(uid)
                    .packId(pack.getId())
                    .writeStatus(req.writeStatus() != null ? req.writeStatus() : "ok")
                    .writtenAt(now)
                    .createdAt(now)
                    .build());
        }
        return new PackWithTag(pack, tag);
    }

    @Transactional
    public MedicinePack updateStatus(String packId, PackStatusRequest req) {
        if (!ALLOWED_STATUS.contains(req.status())) {
            throw ApiException.validation("status 仅支持 sealed|opened|used_up");
        }
        MedicinePack pack = packRepository.findById(packId)
                .orElseThrow(() -> ApiException.notFound("实物板不存在：" + packId));
        pack.setStatus(req.status());
        if ("opened".equals(req.status())) {
            pack.setOpenedAt(req.openedAt() != null ? req.openedAt() : LocalDate.now());
        } else if (req.openedAt() != null) {
            pack.setOpenedAt(req.openedAt());
        }
        pack.setUpdatedAt(Instant.now());
        return packRepository.save(pack);
    }

    /** 以 uid 为主键 upsert，实现「写坏重贴」时只换该板标签、不动药品身份。 */
    @Transactional
    public NfcTag bind(TagBindRequest req) {
        String uid = TagUid.normalize(req.uid());
        if (uid == null) throw ApiException.validation("uid 不能为空");
        MedicinePack pack = packRepository.findById(req.packId())
                .orElseThrow(() -> ApiException.notFound("实物板不存在：" + req.packId()));
        medicineService.assertUidAvailable(uid, pack.getMedicineId());

        Instant now = Instant.now();
        NfcTag tag = tagRepository.findById(uid).orElse(null);
        if (tag == null) {
            tag = NfcTag.builder().uid(uid).createdAt(now).build();
        }
        tag.setPackId(pack.getId());
        tag.setWriteStatus(req.writeStatus() != null ? req.writeStatus() : "ok");
        tag.setWrittenAt(now);
        return tagRepository.save(tag);
    }
}
