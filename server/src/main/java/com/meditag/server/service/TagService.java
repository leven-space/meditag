package com.meditag.server.service;

import com.meditag.server.domain.MedicinePack;
import com.meditag.server.domain.NfcTag;
import com.meditag.server.dto.TagBindRequest;
import com.meditag.server.dto.TagRequest;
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
import java.util.Map;

/** 标签绑定/重绑：一个 Pack 至多一张有效标签，一个 uid 只属于一个 Pack。 */
@Service
@RequiredArgsConstructor
public class TagService {

    private final MedicineRepository medicineRepository;
    private final MedicinePackRepository packRepository;
    private final NfcTagRepository tagRepository;
    private final Clock clock;

    /** POST /tags/bind：显式重绑（写坏重贴时允许覆盖旧绑定）。 */
    @Transactional
    public NfcTag bind(TagBindRequest req, String familyId) {
        MedicinePack pack = packRepository.findById(req.packId())
                .filter(p -> familyId.equals(p.getFamilyId()))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND",
                        "实物板不存在: " + req.packId()));
        TagRequest tr = new TagRequest(req.uid(), req.writeStatus(), req.writtenAt());
        return bindTag(tr, pack.getId(), false);
    }

    /**
     * 绑定标签到指定板。
     *
     * @param rejectIfBoundElsewhere 为 true 时（建档/追加板），uid 已属其他板则 409，避免串药；
     *                               为 false 时（显式 re-bind）允许迁移覆盖。
     */
    @Transactional
    public NfcTag bindTag(TagRequest req, String packId, boolean rejectIfBoundElsewhere) {
        Instant now = clock.instant();
        NfcTag existingByUid = tagRepository.findById(req.uid()).orElse(null);
        if (existingByUid != null && !packId.equals(existingByUid.getPackId())) {
            if (rejectIfBoundElsewhere) {
                throw new ApiException(HttpStatus.CONFLICT, "TAG_ALREADY_BOUND",
                        "标签已绑定其他实物板",
                        Map.of("uid", req.uid(), "packId", existingByUid.getPackId()));
            }
            if (belongsToOtherFamily(existingByUid.getPackId(), packId)) {
                throw new ApiException(HttpStatus.CONFLICT, "TAG_OWNED_BY_OTHER_FAMILY",
                        "标签已属于其他家庭，请换一张空白标签");
            }
        }

        // 一个 Pack 至多一张有效标签：移除该板上的其他旧标签
        for (NfcTag old : tagRepository.findByPackId(packId)) {
            if (!old.getUid().equals(req.uid())) {
                tagRepository.delete(old);
            }
        }

        NfcTag tag = existingByUid != null
                ? existingByUid
                : NfcTag.builder().uid(req.uid()).createdAt(now).build();
        tag.setPackId(packId);
        tag.setWriteStatus(req.writeStatus() != null ? req.writeStatus() : "ok");
        tag.setWrittenAt(req.writtenAt() != null ? req.writtenAt() : now);
        tag = tagRepository.save(tag);

        clearNeedsTag(packId, now);
        return tag;
    }

    /** 标签迁移只允许发生在同一家庭内部，防止用已知 UID 抢占他人家庭的标签。 */
    private boolean belongsToOtherFamily(String oldPackId, String newPackId) {
        if (oldPackId == null) {
            return false;
        }
        String oldFamilyId = packRepository.findById(oldPackId)
                .map(MedicinePack::getFamilyId).orElse(null);
        String newFamilyId = packRepository.findById(newPackId)
                .map(MedicinePack::getFamilyId).orElse(null);
        return oldFamilyId != null && newFamilyId != null && !oldFamilyId.equals(newFamilyId);
    }

    /** 标签绑定后，该药品不再「待补标签」。 */
    private void clearNeedsTag(String packId, Instant now) {
        packRepository.findById(packId).ifPresent(pack ->
                medicineRepository.findById(pack.getMedicineId()).ifPresent(m -> {
                    if (m.isNeedsTag()) {
                        m.setNeedsTag(false);
                        m.setUpdatedAt(now);
                        medicineRepository.save(m);
                    }
                }));
    }
}
