package com.meditag.server.service;

import com.meditag.server.domain.Medicine;
import com.meditag.server.dto.StatsResponse;
import com.meditag.server.repository.MedicinePackRepository;
import com.meditag.server.repository.MedicineRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;

/** 概览统计：批次数（临期/过期按统一口径计算）+ 实物板数。 */
@Service
@RequiredArgsConstructor
public class StatsService {

    private final MedicineRepository medicineRepository;
    private final MedicinePackRepository packRepository;
    private final ExpiryStatusCalculator expiryStatusCalculator;
    private final Clock clock;

    public StatsResponse stats(String familyId) {
        LocalDate today = LocalDate.now(clock);
        long expiring = 0;
        long expired = 0;
        var medicines = medicineRepository.findByFamilyId(familyId);
        for (Medicine m : medicines) {
            ExpiryStatusCalculator.Status st =
                    expiryStatusCalculator.calculate(m.getExpiryDate(), today);
            if (st == ExpiryStatusCalculator.Status.EXPIRING) {
                expiring++;
            } else if (st == ExpiryStatusCalculator.Status.EXPIRED) {
                expired++;
            }
        }
        return new StatsResponse(
                medicines.size(),
                expiring,
                expired,
                packRepository.countByFamilyId(familyId),
                packRepository.countByFamilyIdAndStatus(familyId, "opened"),
                packRepository.countByFamilyIdAndStatus(familyId, "used_up"));
    }
}
