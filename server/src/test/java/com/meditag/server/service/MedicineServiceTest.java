package com.meditag.server.service;

import com.meditag.server.domain.MedicinePack;
import com.meditag.server.dto.*;
import com.meditag.server.exception.ApiException;
import com.meditag.server.repository.MedicinePackRepository;
import com.meditag.server.repository.MedicineRepository;
import com.meditag.server.repository.NfcTagRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 多板建档：1 Medicine + N Pack + N Tag 事务、回滚、批号去重、板/标签操作、家庭隔离。 */
@SpringBootTest
class MedicineServiceTest {

    private static final String FAMILY = "home-01";

    @Autowired
    private MedicineService medicineService;
    @Autowired
    private PackService packService;
    @Autowired
    private TagService tagService;
    @Autowired
    private MedicineRepository medicineRepository;
    @Autowired
    private MedicinePackRepository packRepository;
    @Autowired
    private NfcTagRepository tagRepository;

    @BeforeEach
    void clean() {
        tagRepository.deleteAll();
        packRepository.deleteAll();
        medicineRepository.deleteAll();
    }

    private MedicineRequest medicineReq(String id, String batchNo) {
        return medicineReq(id, batchNo, null, false);
    }

    private MedicineRequest medicineReq(String id, String batchNo, String traceCode, boolean needsTag) {
        return new MedicineRequest(
                id, "阿莫西林胶囊", "0.25g*24粒", "xx制药",
                "2025-03", "2099-12", batchNo, traceCode,
                null, null, null, null,
                "manual", "scan", needsTag);
    }

    private RegisterMedicineRequest batchReq(String medId, String batchNo, String... uids) {
        List<PackRequest> packs = new ArrayList<>();
        for (int i = 0; i < uids.length; i++) {
            packs.add(new PackRequest(
                    "p-" + medId + "-" + (i + 1), i + 1,
                    new TagRequest(uids[i], "ok", Instant.parse("2026-12-16T09:00:00Z"))));
        }
        return new RegisterMedicineRequest(medicineReq(medId, batchNo), packs);
    }

    @Test
    void createBatch_persists_one_medicine_n_packs_n_tags() {
        MedicineDetail detail = medicineService.createBatch(
                batchReq("m1", "B1", "u1", "u2", "u3"), FAMILY);

        assertEquals("m1", detail.medicine().getId());
        assertEquals(FAMILY, detail.medicine().getFamilyId());
        assertEquals(3, detail.packs().size());
        assertEquals(1, medicineRepository.count());
        assertEquals(3, packRepository.count());
        assertEquals(3, tagRepository.count());
        assertEquals(1, detail.packs().get(0).packIndex());
        assertEquals("u1", detail.packs().get(0).tag().getUid());
        assertEquals("p-m1-1", detail.packs().get(0).tag().getPackId());
        assertEquals(FAMILY, packRepository.findById("p-m1-1").orElseThrow().getFamilyId());
    }

    @Test
    void createBatch_is_idempotent_on_same_medicine_id() {
        RegisterMedicineRequest req = batchReq("m1", "B1", "u1", "u2");
        medicineService.createBatch(req, FAMILY);
        medicineService.createBatch(req, FAMILY);

        assertEquals(1, medicineRepository.count());
        assertEquals(2, packRepository.count());
        assertEquals(2, tagRepository.count());
    }

    @Test
    void createBatch_rejects_duplicate_batch_no_with_existing_medicine_id() {
        medicineService.createBatch(batchReq("m1", "B1", "u1"), FAMILY);

        ApiException ex = assertThrows(ApiException.class,
                () -> medicineService.createBatch(batchReq("m2", "B1", "u2"), FAMILY));

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("DUPLICATE_BATCH", ex.getCode());
        assertEquals("m1", ex.getDetails().get("existingMedicineId"));
        assertTrue(medicineRepository.findById("m2").isEmpty());
        assertEquals(1, packRepository.count());
        assertEquals(1, tagRepository.count());
    }

    @Test
    void createBatch_allows_different_batch_no() {
        medicineService.createBatch(batchReq("m1", "B1", "u1"), FAMILY);
        medicineService.createBatch(batchReq("m2", "B2", "u2"), FAMILY);

        assertEquals(2, medicineRepository.count());
        assertEquals(2, packRepository.count());
        assertEquals(2, tagRepository.count());
    }

    @Test
    void createBatch_rolls_back_all_when_a_later_tag_conflicts() {
        medicineService.createBatch(batchReq("m0", "B0", "u-existing"), FAMILY);
        long meds = medicineRepository.count();
        long packs = packRepository.count();
        long tags = tagRepository.count();

        // 第一块板与标签可写入，第二块板标签 u-existing 已属其他板 → 整体回滚
        RegisterMedicineRequest bad = batchReq("m1", "B1", "u-new", "u-existing");
        ApiException ex = assertThrows(ApiException.class,
                () -> medicineService.createBatch(bad, FAMILY));

        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals("TAG_ALREADY_BOUND", ex.getCode());
        assertEquals(meds, medicineRepository.count());
        assertEquals(packs, packRepository.count());
        assertEquals(tags, tagRepository.count());
        assertTrue(medicineRepository.findById("m1").isEmpty());
        assertTrue(packRepository.findById("p-m1-1").isEmpty());
        assertTrue(tagRepository.findById("u-new").isEmpty());
    }

    @Test
    void createBatch_clears_needs_tag_when_tags_provided() {
        RegisterMedicineRequest req = new RegisterMedicineRequest(
                medicineReq("mv", "BV", null, true),
                List.of(new PackRequest("pv", 1, new TagRequest("uv", "ok", null))));

        medicineService.createBatch(req, FAMILY);

        assertFalse(medicineRepository.findById("mv").orElseThrow().isNeedsTag());
    }

    @Test
    void createBatch_rejects_medicine_owned_by_another_family() {
        medicineService.createBatch(batchReq("m1", "B1", "u1"), "other-home");

        ApiException ex = assertThrows(ApiException.class,
                () -> medicineService.createBatch(batchReq("m1", "B1", "u1"), FAMILY));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    void appendPacks_adds_packs_and_tags_to_existing_medicine() {
        medicineService.createBatch(batchReq("m1", "B1", "u1"), FAMILY);

        List<PackWithTag> added = packService.appendPacks(new PackAppendRequest("m1",
                List.of(new PackRequest("p-m1-2", 2, new TagRequest("u2", "ok", null)))), FAMILY);

        assertEquals(1, added.size());
        assertEquals(2, added.get(0).packIndex());
        assertEquals("u2", added.get(0).tag().getUid());
        assertEquals(2, packRepository.count());
        assertEquals(2, tagRepository.count());
    }

    @Test
    void appendPacks_returns_404_for_missing_medicine() {
        ApiException ex = assertThrows(ApiException.class, () -> packService.appendPacks(
                new PackAppendRequest("missing",
                        List.of(new PackRequest("p1", 1, new TagRequest("u1", "ok", null)))),
                FAMILY));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    void appendPacks_returns_404_for_medicine_in_another_family() {
        medicineService.createBatch(batchReq("m1", "B1", "u1"), "other-home");

        ApiException ex = assertThrows(ApiException.class, () -> packService.appendPacks(
                new PackAppendRequest("m1",
                        List.of(new PackRequest("p-x", 2, new TagRequest("ux", "ok", null)))),
                FAMILY));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    void updatePack_marks_opened_then_used_up() {
        medicineService.createBatch(batchReq("m1", "B1", "u1"), FAMILY);

        MedicinePack opened = packService.updatePack(
                "p-m1-1", new PackUpdateRequest("opened", null), FAMILY);
        assertEquals("opened", opened.getStatus());
        assertNotNull(opened.getOpenedAt());

        MedicinePack usedUp = packService.updatePack(
                "p-m1-1", new PackUpdateRequest("used_up", null), FAMILY);
        assertEquals("used_up", usedUp.getStatus());
        assertNotNull(usedUp.getOpenedAt());
    }

    @Test
    void updatePack_returns_404_for_missing_pack() {
        ApiException ex = assertThrows(ApiException.class,
                () -> packService.updatePack("missing",
                        new PackUpdateRequest("opened", null), FAMILY));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    void updatePack_returns_404_for_pack_in_another_family() {
        medicineService.createBatch(batchReq("m1", "B1", "u1"), "other-home");

        ApiException ex = assertThrows(ApiException.class,
                () -> packService.updatePack("p-m1-1",
                        new PackUpdateRequest("opened", null), FAMILY));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    void bindTag_rebinds_uid_to_new_pack_and_detaches_old() {
        medicineService.createBatch(new RegisterMedicineRequest(
                medicineReq("m1", "B1"),
                List.of(
                        new PackRequest("p1", 1, new TagRequest("u1", "ok", null)),
                        new PackRequest("p2", 2, new TagRequest("u2", "ok", null)))), FAMILY);

        tagService.bind(new TagBindRequest("u2", "p1", "ok", null), FAMILY);

        assertEquals("u2", tagRepository.findByPackId("p1").get(0).getUid());
        assertTrue(tagRepository.findByPackId("p2").isEmpty());
        assertTrue(tagRepository.findById("u1").isEmpty());
        assertEquals(1, tagRepository.count());
    }

    @Test
    void bindTag_returns_404_for_missing_pack() {
        ApiException ex = assertThrows(ApiException.class,
                () -> tagService.bind(new TagBindRequest("u1", "missing", "ok", null), FAMILY));

        assertEquals(HttpStatus.NOT_FOUND, ex.getStatus());
    }

    @Test
    void listSummaries_includes_pack_counts_and_filters_by_status() {
        medicineService.createBatch(batchReq("m1", "B1", "u1", "u2"), FAMILY);
        packService.updatePack("p-m1-1", new PackUpdateRequest("opened", null), FAMILY);

        List<MedicineSummary> all = medicineService.listSummaries(FAMILY, null);

        assertEquals(1, all.size());
        MedicineSummary s = all.get(0);
        assertEquals(2, s.packCount());
        assertEquals(1, s.openedPackCount());
        assertEquals(0, s.usedUpPackCount());
        assertEquals("valid", s.resultStatus());
        assertTrue(medicineService.listSummaries(FAMILY, "expired").isEmpty());
    }

    @Test
    void listSummaries_only_returns_current_family() {
        medicineService.createBatch(batchReq("m1", "B1", "u1"), FAMILY);
        medicineService.createBatch(batchReq("m2", "B2", "u2"), "other-home");

        List<MedicineSummary> all = medicineService.listSummaries(FAMILY, null);

        assertEquals(1, all.size());
        assertEquals("m1", all.get(0).id());
    }
}
