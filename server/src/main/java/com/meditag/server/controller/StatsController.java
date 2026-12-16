package com.meditag.server.controller;

import com.meditag.server.domain.Medicine;
import com.meditag.server.repository.MedicineRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class StatsController {

    private final MedicineRepository medicineRepository;

    /** 概览：总数 / 临期 / 过期。日期计算口径与设备侧一致（简化版）。 */
    @GetMapping("/stats")
    public Map<String, Object> stats() {
        long total = medicineRepository.count();
        long expired = 0, expiring = 0;
        java.time.LocalDate today = java.time.LocalDate.now();
        for (Medicine m : medicineRepository.findAll()) {
            if (m.getExpiryDate() == null) continue;
            try {
                java.time.LocalDate end = java.time.YearMonth
                        .parse(m.getExpiryDate()).atEndOfMonth();
                long days = java.time.temporal.ChronoUnit.DAYS.between(today, end);
                if (days < 0) expired++;
                else if (days <= 90) expiring++;
            } catch (Exception ignored) { /* 日期异常不计入统计 */ }
        }
        return Map.of("total", total, "expiring", expiring, "expired", expired);
    }

    /** 云端权威查询：未来服务器对接 NMPA/医保，MVP 返回 501。 */
    @GetMapping("/drug-lookup")
    public org.springframework.http.ResponseEntity<Void> drugLookup(
            @RequestParam(required = false) String code) {
        return org.springframework.http.ResponseEntity.status(
                org.springframework.http.HttpStatus.NOT_IMPLEMENTED).build();
    }
}
