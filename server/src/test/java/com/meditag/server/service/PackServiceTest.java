package com.meditag.server.service;

import com.meditag.server.domain.MedicinePack;
import com.meditag.server.dto.MedicineRequest;
import com.meditag.server.dto.PackAppendRequest;
import com.meditag.server.dto.PackStatusRequest;
import com.meditag.server.dto.PackWithTag;
import com.meditag.server.dto.TagBindRequest;
import com.meditag.server.exception.ApiException;
import com.meditag.server.repository.MedicinePackRepository;
import com.meditag.server.repository.MedicineRepository;
import com.meditag.server.repository.NfcTagRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 追加板 / 开封 / 重绑标签（契约 §3.5–§3.7）。 */
@SpringBootTest
class PackServiceTest {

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
        medicineService.upsert(new MedicineRequest("m1", "阿莫西林胶囊", null, null,
                "2025-03", "2099-12", "B2403", null, null, "home-01", null, null,
                "manual", "scan", false,
                List.of(new MedicineRequest.PackRequest("p1", 1, "04A1", "ok"))));
    }

    @Test
    void append_addsPackAndTag() {
        PackWithTag added = packService.append(new PackAppendRequest("p2", "m1", 2, "04A2", "ok"));

        assertThat(added.pack().getPackIndex()).isEqualTo(2);
        assertThat(added.tag().getUid()).isEqualTo("04A2");
        assertThat(packRepository.countByMedicineId("m1")).isEqualTo(2);
    }

    @Test
    void append_rejectsDuplicatePackIndex() {
        assertThatThrownBy(() -> packService.append(new PackAppendRequest("p9", "m1", 1, "04A9", "ok")))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getCode()).isEqualTo("PACK_INDEX_CONFLICT"));
    }

    @Test
    void append_unknownMedicineThrows404() {
        assertThatThrownBy(() -> packService.append(new PackAppendRequest("p9", "ghost", 1, null, "ok")))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus().value()).isEqualTo(404));
    }

    @Test
    void updateStatus_openedFillsOpenedAt() {
        MedicinePack pack = packService.updateStatus("p1", new PackStatusRequest("opened", null));

        assertThat(pack.getStatus()).isEqualTo("opened");
        assertThat(pack.getOpenedAt()).isEqualTo(LocalDate.now());
    }

    @Test
    void updateStatus_usedUpKeepsGivenOpenedAt() {
        LocalDate opened = LocalDate.of(2026, 12, 1);

        MedicinePack pack = packService.updateStatus("p1", new PackStatusRequest("used_up", opened));

        assertThat(pack.getStatus()).isEqualTo("used_up");
        assertThat(pack.getOpenedAt()).isEqualTo(opened);
    }

    @Test
    void updateStatus_rejectsUnknownStatus() {
        assertThatThrownBy(() -> packService.updateStatus("p1", new PackStatusRequest("broken", null)))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getCode()).isEqualTo("VALIDATION_FAILED"));
    }

    @Test
    void bind_movesTagToAnotherPackOfSameMedicine() {
        packService.append(new PackAppendRequest("p2", "m1", 2, null, "ok"));

        var tag = packService.bind(new TagBindRequest("04a1", "p2", "ok"));

        assertThat(tag.getUid()).isEqualTo("04A1");
        assertThat(tag.getPackId()).isEqualTo("p2");
        assertThat(tagRepository.findFirstByPackId("p1")).isEmpty();
        assertThat(tagRepository.count()).isEqualTo(1);
    }

    @Test
    void bind_unknownPackThrows404() {
        assertThatThrownBy(() -> packService.bind(new TagBindRequest("04A1", "ghost", "ok")))
                .isInstanceOf(ApiException.class)
                .satisfies(e -> assertThat(((ApiException) e).getStatus().value()).isEqualTo(404));
    }
}
