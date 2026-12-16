package com.meditag.server.controller;

import com.meditag.server.domain.Medicine;
import com.meditag.server.repository.MedicinePackRepository;
import com.meditag.server.repository.MedicineRepository;
import com.meditag.server.service.ExpiryStatusCalculator;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.time.LocalDate;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class StatsController {

    private final MedicineRepository medicineRepository;
    private final MedicinePackRepository packRepository;
    private final ExpiryStatusCalculator expiryStatusCalculator;

    /** 概览：药品批次 / 临期 / 过期 / 板数统计（口径与 device 一致）。 */
    @GetMapping("/stats")
    public Map<String, Object> stats() {
        long total = medicineRepository.count();
        long expired = 0, expiring = 0;
        LocalDate today = LocalDate.now();
        for (Medicine m : medicineRepository.findAll()) {
            switch (expiryStatusCalculator.calculate(m.getExpiryDate(), today)) {
                case EXPIRED -> expired++;
                case EXPIRING -> expiring++;
                default -> { /* valid / unknown 不计入 */ }
            }
        }
        long totalPacks = packRepository.count();
        long remainingPacks = packRepository.countByStatusNot("used_up");
        return Map.of(
                "total", total,
                "expiring", expiring,
                "expired", expired,
                "totalPacks", totalPacks,
                "remainingPacks", remainingPacks);
    }

    /** 云端权威查询：未来服务器对接 NMPA/医保，MVP 返回 501。 */
    @GetMapping("/drug-lookup")
    public org.springframework.http.ResponseEntity<Void> drugLookup(
            @RequestParam(required = false) String code) {
        return org.springframework.http.ResponseEntity.status(
                org.springframework.http.HttpStatus.NOT_IMPLEMENTED).build();
    }
}
