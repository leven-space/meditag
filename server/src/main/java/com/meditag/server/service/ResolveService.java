package com.meditag.server.service;

import com.meditag.server.domain.Medicine;
import com.meditag.server.domain.MedicinePack;
import com.meditag.server.domain.NfcTag;
import com.meditag.server.dto.ResolveResponse;
import com.meditag.server.repository.MedicinePackRepository;
import com.meditag.server.repository.MedicineRepository;
import com.meditag.server.repository.NfcTagRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Optional;

/** 碰一碰核心：NfcTag.uid → MedicinePack → Medicine + 服务端过期判断，一次返回。 */
@Service
@RequiredArgsConstructor
public class ResolveService {

    private final MedicineRepository medicineRepository;
    private final MedicinePackRepository packRepository;
    private final NfcTagRepository tagRepository;
    private final ExpiryStatusCalculator expiryStatusCalculator;
    private final Clock clock;

    public Optional<ResolveResponse> resolveByUid(String uid, String familyId) {
        if (uid == null || uid.isBlank()) {
            return Optional.empty();
        }
        NfcTag tag = tagRepository.findById(uid).orElse(null);
        if (tag == null || tag.getPackId() == null) {
            return Optional.empty();
        }
        MedicinePack pack = packRepository.findById(tag.getPackId()).orElse(null);
        if (pack == null) {
            return Optional.empty();
        }
        Medicine medicine = medicineRepository.findById(pack.getMedicineId()).orElse(null);
        if (medicine == null || !familyId.equals(medicine.getFamilyId())) {
            return Optional.empty();
        }
        ExpiryStatusCalculator.Status status =
                expiryStatusCalculator.calculate(medicine.getExpiryDate(), LocalDate.now(clock));
        return Optional.of(new ResolveResponse(
                uid, pack, medicine, status.name().toLowerCase(Locale.ROOT)));
    }
}
