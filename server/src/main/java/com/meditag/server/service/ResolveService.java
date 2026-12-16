package com.meditag.server.service;

import com.meditag.server.domain.NfcTag;
import com.meditag.server.domain.Medicine;
import com.meditag.server.domain.MedicinePack;
import com.meditag.server.dto.ResolveResponse;
import com.meditag.server.exception.ApiException;
import com.meditag.server.repository.MedicinePackRepository;
import com.meditag.server.repository.MedicineRepository;
import com.meditag.server.repository.NfcTagRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Locale;

/**
 * 碰一碰核心：标签 UID → MedicinePack → Medicine，一次请求返回身份、效期与过期判断（契约 §3.4）。
 * 过期判断在批次层计算；标签/板/药任一缺失都按 404 处理，绝不放行。
 */
@Service
@RequiredArgsConstructor
public class ResolveService {

    private final NfcTagRepository tagRepository;
    private final MedicinePackRepository packRepository;
    private final MedicineRepository medicineRepository;
    private final ExpiryStatusCalculator expiryStatusCalculator;

    @Transactional(readOnly = true)
    public ResolveResponse resolve(String rawUid) {
        String uid = TagUid.normalize(rawUid);
        if (uid == null) {
            throw ApiException.validation("uid 不能为空");
        }
        NfcTag tag = tagRepository.findById(uid)
                .orElseThrow(() -> ApiException.notFound("标签未建档：" + uid));
        MedicinePack pack = packRepository.findById(tag.getPackId())
                .orElseThrow(() -> ApiException.notFound("标签所属实物板不存在：" + uid));
        Medicine medicine = medicineRepository.findById(pack.getMedicineId())
                .orElseThrow(() -> ApiException.notFound("实物板所属药品不存在：" + pack.getId()));

        String resultStatus = expiryStatusCalculator
                .calculate(medicine.getExpiryDate(), LocalDate.now())
                .name().toLowerCase(Locale.ROOT);
        long packCount = packRepository.countByMedicineId(medicine.getId());
        return new ResolveResponse(tag, pack, medicine, resultStatus, packCount);
    }
}
