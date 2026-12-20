package com.meditag.server.service;

import com.meditag.server.domain.Medicine;
import com.meditag.server.domain.RecognitionLog;
import com.meditag.server.dto.RecognitionRequest;
import com.meditag.server.repository.MedicineRepository;
import com.meditag.server.repository.RecognitionLogRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

/** 识别记录落库：三层字段 packId / recognitionMode / confidence。 */
@SpringBootTest
class RecognitionServiceTest {

    @Autowired
    private RecognitionService service;
    @Autowired
    private RecognitionLogRepository repository;
    @Autowired
    private MedicineRepository medicineRepository;

    @BeforeEach
    void clean() {
        repository.deleteAll();
        medicineRepository.deleteAll();
        medicineRepository.save(Medicine.builder()
                .id("rm1").familyId("fam-1").name("测试药").build());
    }

    @Test
    void saves_nfc_fields_with_default_mode_and_null_confidence() {
        RecognitionLog saved = service.save(new RecognitionRequest(
                "r1", "rm1", "p1", "u1", null, null, "valid", "dev-1", 1797396400L),
                "fam-1", "dev-1");

        assertEquals("fam-1", saved.getFamilyId());
        assertEquals("dev-1", saved.getDeviceId());

        assertEquals("p1", saved.getPackId());
        assertEquals("u1", saved.getNfcUid());
        assertEquals("nfc", saved.getRecognitionMode());
        assertNull(saved.getConfidence());
        assertEquals("valid", saved.getResultStatus());
        assertEquals(Instant.ofEpochSecond(1797396400L), saved.getTimestamp());
    }

    @Test
    void saves_vision_mode_with_confidence_and_null_tag_fields() {
        RecognitionLog saved = service.save(new RecognitionRequest(
                "r2", "rm1", null, null, "vision", 0.82, "unknown", "dev-1", null),
                "fam-1", null);

        assertEquals("vision", saved.getRecognitionMode());
        assertEquals(0.82, saved.getConfidence());
        assertNull(saved.getPackId());
        assertNull(saved.getNfcUid());
        assertEquals("unknown", saved.getResultStatus());
        assertNotNull(saved.getTimestamp());
    }
}
