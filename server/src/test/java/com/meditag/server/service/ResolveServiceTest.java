package com.meditag.server.service;

import com.meditag.server.domain.Medicine;
import com.meditag.server.domain.MedicinePack;
import com.meditag.server.domain.NfcTag;
import com.meditag.server.dto.ResolveResponse;
import com.meditag.server.repository.MedicinePackRepository;
import com.meditag.server.repository.MedicineRepository;
import com.meditag.server.repository.NfcTagRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

/** 碰一碰核心：UID → NfcTag → MedicinePack → Medicine + 过期判断。 */
@ExtendWith(MockitoExtension.class)
class ResolveServiceTest {

    @Mock
    private MedicineRepository medicineRepository;
    @Mock
    private MedicinePackRepository packRepository;
    @Mock
    private NfcTagRepository tagRepository;

    private ResolveService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-16T00:00:00Z"), ZoneOffset.UTC);
        service = new ResolveService(medicineRepository, packRepository, tagRepository,
                new ExpiryStatusCalculator(), clock);
    }

    private NfcTag tag() {
        return NfcTag.builder().uid("UID1").packId("P1").writeStatus("ok").build();
    }

    private MedicinePack pack() {
        return MedicinePack.builder()
                .id("P1").medicineId("M1").packIndex(2).status("sealed").build();
    }

    private static final String FAMILY = "home-01";

    private Medicine medicine(String expiryDate) {
        return Medicine.builder()
                .id("M1").familyId(FAMILY).name("阿莫西林胶囊").batchNo("B2403")
                .expiryDate(expiryDate).build();
    }

    @Test
    void resolves_uid_to_pack_and_medicine_with_valid_status() {
        when(tagRepository.findById("UID1")).thenReturn(Optional.of(tag()));
        when(packRepository.findById("P1")).thenReturn(Optional.of(pack()));
        when(medicineRepository.findById("M1")).thenReturn(Optional.of(medicine("2027-06")));

        ResolveResponse res = service.resolveByUid("UID1", FAMILY).orElseThrow();

        assertEquals("UID1", res.uid());
        assertEquals("P1", res.pack().getId());
        assertEquals(2, res.pack().getPackIndex());
        assertEquals("阿莫西林胶囊", res.medicine().getName());
        assertEquals("valid", res.resultStatus());
    }

    @Test
    void status_expiring_within_90_days() {
        when(tagRepository.findById("UID1")).thenReturn(Optional.of(tag()));
        when(packRepository.findById("P1")).thenReturn(Optional.of(pack()));
        when(medicineRepository.findById("M1")).thenReturn(Optional.of(medicine("2026-12")));

        ResolveResponse res = service.resolveByUid("UID1", FAMILY).orElseThrow();

        assertEquals("expiring", res.resultStatus());
    }

    @Test
    void status_expired_when_month_end_passed() {
        when(tagRepository.findById("UID1")).thenReturn(Optional.of(tag()));
        when(packRepository.findById("P1")).thenReturn(Optional.of(pack()));
        when(medicineRepository.findById("M1")).thenReturn(Optional.of(medicine("2026-11")));

        ResolveResponse res = service.resolveByUid("UID1", FAMILY).orElseThrow();

        assertEquals("expired", res.resultStatus());
    }

    @Test
    void status_unknown_when_expiry_missing() {
        when(tagRepository.findById("UID1")).thenReturn(Optional.of(tag()));
        when(packRepository.findById("P1")).thenReturn(Optional.of(pack()));
        when(medicineRepository.findById("M1")).thenReturn(Optional.of(medicine(null)));

        ResolveResponse res = service.resolveByUid("UID1", FAMILY).orElseThrow();

        assertEquals("unknown", res.resultStatus());
    }

    @Test
    void returns_empty_when_tag_not_found() {
        when(tagRepository.findById("UID1")).thenReturn(Optional.empty());

        assertTrue(service.resolveByUid("UID1", FAMILY).isEmpty());
    }

    @Test
    void returns_empty_when_pack_missing() {
        when(tagRepository.findById("UID1")).thenReturn(Optional.of(tag()));
        when(packRepository.findById("P1")).thenReturn(Optional.empty());

        assertTrue(service.resolveByUid("UID1", FAMILY).isEmpty());
    }

    @Test
    void returns_empty_when_medicine_missing() {
        when(tagRepository.findById("UID1")).thenReturn(Optional.of(tag()));
        when(packRepository.findById("P1")).thenReturn(Optional.of(pack()));
        when(medicineRepository.findById("M1")).thenReturn(Optional.empty());

        assertTrue(service.resolveByUid("UID1", FAMILY).isEmpty());
    }

    @Test
    void returns_empty_when_medicine_belongs_to_another_family() {
        when(tagRepository.findById("UID1")).thenReturn(Optional.of(tag()));
        when(packRepository.findById("P1")).thenReturn(Optional.of(pack()));
        when(medicineRepository.findById("M1")).thenReturn(Optional.of(
                Medicine.builder().id("M1").familyId("other-home")
                        .name("别人家的药").expiryDate("2027-06").build()));

        assertTrue(service.resolveByUid("UID1", FAMILY).isEmpty());
    }
}
