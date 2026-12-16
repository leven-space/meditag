package com.meditag.server.service;

import com.meditag.server.domain.NfcTag;
import com.meditag.server.dto.MedicineRequest;
import com.meditag.server.dto.MedicineRequest.PackRequest;
import com.meditag.server.dto.ResolveResponse;
import com.meditag.server.exception.ApiException;
import com.meditag.server.repository.MedicinePackRepository;
import com.meditag.server.repository.MedicineRepository;
import com.meditag.server.repository.NfcTagRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 碰一碰反查：UID → Pack → Medicine 各分支（契约 §3.4）。 */
@SpringBootTest
class ResolveServiceTest {

    @Autowired private ResolveService resolveService;
    @Autowired private MedicineService medicineService;
    @Autowired private MedicineRepository medicineRepository;
    @Autowired private MedicinePackRepository packRepository;
    @Autowired private NfcTagRepository tagRepository;

    @BeforeEach
    void clean() {
        tagRepository.deleteAll();
        packRepository.deleteAll();
        medicineRepository.deleteAll();
    }

    private MedicineRequest request(String expiryDate, List<PackRequest> packs) {
        return new MedicineRequest("m1", "阿莫西林胶囊", "0.25g*24粒", "xx制药", "2025-03",
                expiryDate, "B2403", null, null, "home-01", null, null, "manual", "scan", false, packs);
    }

    @Test
    void resolve_anyPackUidReturnsSharedMedicineAndOwnPackIndex() {
        medicineService.upsert(request("2099-12", List.of(
                new PackRequest("p1", 1, "04A1B2C3", "ok"),
                new PackRequest("p2", 2, "04:B2:C4:D5", "ok"),
                new PackRequest("p3", 3, "04C3D5E6", "ok"))));

        ResolveResponse r = resolveService.resolve("04b2c4d5");

        assertThat(r.medicine().getName()).isEqualTo("阿莫西林胶囊");
        assertThat(r.pack().getPackIndex()).isEqualTo(2);
        assertThat(r.pack().getStatus()).isEqualTo("sealed");
        assertThat(r.tag().getUid()).isEqualTo("04B2C4D5");
        assertThat(r.resultStatus()).isEqualTo("valid");
        assertThat(r.packCount()).isEqualTo(3);
    }

    @Test
    void resolve_unknownUidThrows404() {
        assertThatThrownBy(() -> resolveService.resolve("04FFFFFF"))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus().value()).isEqualTo(404));
    }

    @Test
    void resolve_blankUidThrows400() {
        assertThatThrownBy(() -> resolveService.resolve("  "))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus().value()).isEqualTo(400));
    }

    @Test
    void resolve_missingExpiryIsUnknownNeverPassed() {
        medicineService.upsert(request(null, List.of(new PackRequest("p1", 1, "04A1", "ok"))));

        assertThat(resolveService.resolve("04A1").resultStatus()).isEqualTo("unknown");
    }

    @Test
    void resolve_tagPointingToMissingPackThrows404() {
        tagRepository.save(NfcTag.builder().uid("04DEAD").packId("ghost").writeStatus("ok")
                .writtenAt(Instant.now()).createdAt(Instant.now()).build());

        assertThatThrownBy(() -> resolveService.resolve("04DEAD"))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getCode()).isEqualTo("NOT_FOUND"));
    }
}
