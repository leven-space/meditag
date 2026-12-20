package com.meditag.server.service;

import com.meditag.server.domain.Medicine;
import com.meditag.server.domain.MedicinePack;
import com.meditag.server.dto.StatsResponse;
import com.meditag.server.repository.MedicinePackRepository;
import com.meditag.server.repository.MedicineRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 概览统计：批次数（含过期口径）+ 实物板数。 */
@SpringBootTest
class StatsServiceTest {

    @Autowired
    private StatsService statsService;
    @Autowired
    private MedicineRepository medicineRepository;
    @Autowired
    private MedicinePackRepository packRepository;

    @BeforeEach
    void clean() {
        packRepository.deleteAll();
        medicineRepository.deleteAll();
    }

    @Test
    void stats_counts_batches_and_packs_by_status() {
        medicineRepository.save(Medicine.builder()
                .id("m1").familyId("home-01").name("未过期药").expiryDate("2099-12").build());
        medicineRepository.save(Medicine.builder()
                .id("m2").familyId("home-01").name("过期药").expiryDate("2020-01").build());
        medicineRepository.save(Medicine.builder()
                .id("m3").familyId("other-home").name("别人家的药").expiryDate("2020-01").build());
        packRepository.save(MedicinePack.builder()
                .id("p1").familyId("home-01").medicineId("m1").packIndex(1).status("opened").build());
        packRepository.save(MedicinePack.builder()
                .id("p2").familyId("home-01").medicineId("m1").packIndex(2).status("used_up").build());
        packRepository.save(MedicinePack.builder()
                .id("p3").familyId("home-01").medicineId("m1").packIndex(3).status("sealed").build());
        packRepository.save(MedicinePack.builder()
                .id("p4").familyId("other-home").medicineId("m3").packIndex(1).status("opened").build());

        StatsResponse stats = statsService.stats("home-01");

        assertEquals(2, stats.total());
        assertEquals(0, stats.expiring());
        assertEquals(1, stats.expired());
        assertEquals(3, stats.packTotal());
        assertEquals(1, stats.packOpened());
        assertEquals(1, stats.packUsedUp());
    }
}
