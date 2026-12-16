package com.meditag.server.service;

import com.meditag.server.domain.MedicinePack;
import com.meditag.server.dto.MedicineDetailResponse;
import com.meditag.server.dto.MedicineRequest;
import com.meditag.server.dto.MedicineRequest.PackRequest;
import com.meditag.server.dto.PackStatusRequest;
import com.meditag.server.exception.ApiException;
import com.meditag.server.repository.MedicinePackRepository;
import com.meditag.server.repository.MedicineRepository;
import com.meditag.server.repository.NfcTagRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 多板建档事务语义 + 去重（契约 §3.1）。 */
@SpringBootTest
class MedicineServiceTest {

    @Autowired private MedicineService medicineService;
    @Autowired private PackService packService;
    @Autowired private MedicineRepository medicineRepository;
    @Autowired private MedicinePackRepository packRepository;
    @Autowired private NfcTagRepository tagRepository;

    @BeforeEach
    void clean() {
        tagRepository.deleteAll();
        packRepository.deleteAll();
        medicineRepository.deleteAll();
    }

    private MedicineRequest request(String id, String name, String batchNo, List<PackRequest> packs) {
        return new MedicineRequest(id, name, "0.25g*24粒", "xx制药", "2025-03", "2099-12",
                batchNo, null, null, "home-01", null, null, "manual", "scan", false, packs);
    }

    private PackRequest pack(String id, int index, String uid) {
        return new PackRequest(id, index, uid, "ok");
    }

    @Test
    void upsert_multiPack_persistsOneMedicineNPacksNTags() {
        MedicineDetailResponse resp = medicineService.upsert(request("m1", "阿莫西林胶囊", "B2403",
                List.of(pack("p1", 1, "04A1B2C3"), pack("p2", 2, "04:b2:c4:d5"),
                        pack("p3", 3, "04C3D5E6"))));

        assertThat(resp.packs()).hasSize(3);
        assertThat(resp.packs().get(1).tag().getUid()).isEqualTo("04B2C4D5");
        assertThat(resp.packs()).extracting(p -> p.pack().getPackIndex()).containsExactly(1, 2, 3);
        assertThat(medicineRepository.count()).isEqualTo(1);
        assertThat(packRepository.countByMedicineId("m1")).isEqualTo(3);
        assertThat(tagRepository.count()).isEqualTo(3);
    }

    @Test
    void upsert_rollsBackAllWhenTagAlreadyOwnedByAnotherMedicine() {
        medicineService.upsert(request("mA", "药A", null, List.of(pack("pa", 1, "04AA"))));

        MedicineRequest conflicting = request("mB", "药B", null,
                List.of(pack("pb1", 1, "04BB"), pack("pb2", 2, "04AA")));
        assertThatThrownBy(() -> medicineService.upsert(conflicting))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getCode()).isEqualTo("UID_ALREADY_BOUND"));

        // 药 B 及其板/标签整体回滚，不得出现「药建了、板没建全」
        assertThat(medicineRepository.findById("mB")).isEmpty();
        assertThat(packRepository.countByMedicineId("mB")).isZero();
        assertThat(tagRepository.findById("04BB")).isEmpty();
        assertThat(tagRepository.findById("04AA").orElseThrow().getPackId()).isEqualTo("pa");
    }

    @Test
    void upsert_rejectsDuplicateBatchNoInSameFamily() {
        medicineService.upsert(request("m1", "阿莫西林胶囊", "B2403", List.of()));

        assertThatThrownBy(() -> medicineService.upsert(request("m2", "阿莫西林胶囊", "B2403", List.of())))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> {
                    ApiException ex = (ApiException) e;
                    assertThat(ex.getCode()).isEqualTo("DUPLICATE_BATCH_NO");
                    assertThat(ex.getDetails()).containsEntry("existingMedicineId", "m1");
                });
        assertThat(medicineRepository.count()).isEqualTo(1);
    }

    @Test
    void upsert_withoutPacksMarksNeedsTagForVisionRegistration() {
        MedicineRequest vision = new MedicineRequest("mv", "看不清的药", null, null, null, null,
                null, null, null, "home-01", null, null, "ai_candidate",
                "vision_candidate", null, List.of());

        MedicineDetailResponse resp = medicineService.upsert(vision);

        assertThat(resp.medicine().getNeedsTag()).isTrue();
        assertThat(resp.packs()).isEmpty();
        assertThat(resp.medicine().getIdentitySource()).isEqualTo("vision_candidate");
    }

    @Test
    void upsert_keepsPackStatusOnIdempotentRepost() {
        medicineService.upsert(request("m1", "阿莫西林胶囊", null,
                List.of(pack("p1", 1, "04A1"), pack("p2", 2, "04A2"))));
        packService.updateStatus("p1", new PackStatusRequest("opened", null));

        medicineService.upsert(request("m1", "阿莫西林胶囊(改名)", null,
                List.of(pack("p1", 1, "04A1"), pack("p2", 2, "04A2"))));

        MedicinePack p1 = packRepository.findById("p1").orElseThrow();
        assertThat(p1.getStatus()).isEqualTo("opened");
        assertThat(p1.getOpenedAt()).isNotNull();
        assertThat(medicineRepository.findById("m1").orElseThrow().getName()).isEqualTo("阿莫西林胶囊(改名)");
        assertThat(packRepository.count()).isEqualTo(2);
    }

    @Test
    void upsert_rejectsDuplicatePackIndex() {
        MedicineRequest bad = request("m1", "阿莫西林胶囊", null,
                List.of(pack("p1", 1, "04A1"), pack("p2", 1, "04A2")));

        assertThatThrownBy(() -> medicineService.upsert(bad))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getCode()).isEqualTo("VALIDATION_FAILED"));
        assertThat(medicineRepository.count()).isZero();
    }

    @Test
    void listInventory_reportsStatusAndPackCounts() {
        medicineService.upsert(request("m1", "阿莫西林胶囊", null,
                List.of(pack("p1", 1, "04A1"), pack("p2", 2, "04A2"))));
        packService.updateStatus("p2", new PackStatusRequest("used_up", null));

        var items = medicineService.listInventory("home-01", "valid");

        assertThat(items).hasSize(1);
        assertThat(items.get(0).packCount()).isEqualTo(2);
        assertThat(items.get(0).remainingPackCount()).isEqualTo(1);
        assertThat(items.get(0).resultStatus()).isEqualTo("valid");
        assertThat(medicineService.listInventory("home-01", "expired")).isEmpty();
    }
}
