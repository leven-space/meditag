package com.meditag.server.api;

import com.meditag.server.repository.MedicinePackRepository;
import com.meditag.server.repository.MedicineRepository;
import com.meditag.server.repository.NfcTagRepository;
import com.meditag.server.repository.RecognitionLogRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** HTTP 层与契约字段名（camelCase）逐项对齐（docs/contracts/api.md §3）。 */
@SpringBootTest
@AutoConfigureMockMvc
class ApiContractTest {

    private static final String MULTI_PACK_BODY = """
            {
              "id": "m1", "name": "阿莫西林胶囊", "spec": "0.25g*24粒", "producer": "xx制药",
              "productionDate": "2025-03", "expiryDate": "2099-12", "batchNo": "B2403",
              "familyId": "home-01", "source": "manual", "identitySource": "scan",
              "packs": [
                { "id": "p1", "packIndex": 1, "tagUid": "04A1B2C3", "writeStatus": "ok" },
                { "id": "p2", "packIndex": 2, "tagUid": "04B2C4D5", "writeStatus": "ok" },
                { "id": "p3", "packIndex": 3, "tagUid": "04C3D5E6", "writeStatus": "ok" }
              ]
            }
            """;

    @Autowired private MockMvc mockMvc;
    @Autowired private MedicineRepository medicineRepository;
    @Autowired private MedicinePackRepository packRepository;
    @Autowired private NfcTagRepository tagRepository;
    @Autowired private RecognitionLogRepository recognitionLogRepository;

    @BeforeEach
    void clean() {
        recognitionLogRepository.deleteAll();
        tagRepository.deleteAll();
        packRepository.deleteAll();
        medicineRepository.deleteAll();
    }

    private void createMultiPackMedicine() throws Exception {
        mockMvc.perform(post("/api/v1/medicines")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MULTI_PACK_BODY))
                .andExpect(status().isOk());
    }

    @Test
    void postMedicines_createsOneMedicineNpacksNtags() throws Exception {
        mockMvc.perform(post("/api/v1/medicines")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MULTI_PACK_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.medicine.batchNo").value("B2403"))
                .andExpect(jsonPath("$.medicine.identitySource").value("scan"))
                .andExpect(jsonPath("$.medicine.needsTag").value(false))
                .andExpect(jsonPath("$.medicine.nfcUid").doesNotExist())
                .andExpect(jsonPath("$.packs", hasSize(3)))
                .andExpect(jsonPath("$.packs[1].pack.packIndex").value(2))
                .andExpect(jsonPath("$.packs[1].tag.uid").value("04B2C4D5"));
    }

    @Test
    void getResolve_returnsPackMedicineAndStatusInOneCall() throws Exception {
        createMultiPackMedicine();

        mockMvc.perform(get("/api/v1/resolve").param("uid", "04B2C4D5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tag.uid").value("04B2C4D5"))
                .andExpect(jsonPath("$.pack.packIndex").value(2))
                .andExpect(jsonPath("$.pack.status").value("sealed"))
                .andExpect(jsonPath("$.medicine.name").value("阿莫西林胶囊"))
                .andExpect(jsonPath("$.resultStatus").value("valid"))
                .andExpect(jsonPath("$.packCount").value(3));
    }

    @Test
    void getResolve_unknownUidIs404WithCode() throws Exception {
        mockMvc.perform(get("/api/v1/resolve").param("uid", "04FFFFFF"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void getResolve_missingUidIs400() throws Exception {
        mockMvc.perform(get("/api/v1/resolve"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void getMedicines_filtersByStatusAndExposesPackCount() throws Exception {
        createMultiPackMedicine();

        mockMvc.perform(get("/api/v1/medicines")
                        .param("familyId", "home-01").param("status", "valid"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].packCount").value(3))
                .andExpect(jsonPath("$[0].remainingPackCount").value(3))
                .andExpect(jsonPath("$[0].resultStatus").value("valid"));

        mockMvc.perform(get("/api/v1/medicines").param("status", "expired"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void postMedicines_duplicateBatchNoIs409() throws Exception {
        createMultiPackMedicine();

        String dup = MULTI_PACK_BODY.replace("\"id\": \"m1\"", "\"id\": \"m2\"");
        mockMvc.perform(post("/api/v1/medicines")
                        .contentType(MediaType.APPLICATION_JSON).content(dup))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_BATCH_NO"))
                .andExpect(jsonPath("$.existingMedicineId").value("m1"));
    }

    @Test
    void postMedicines_rejectsMissingName() throws Exception {
        mockMvc.perform(post("/api/v1/medicines")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"id\": \"m9\" }"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void patchPack_marksOpenedAndPostPackAppends() throws Exception {
        createMultiPackMedicine();

        mockMvc.perform(post("/api/v1/packs")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"id\": \"p4\", \"medicineId\": \"m1\", \"packIndex\": 4, \"tagUid\": \"04D4E6F7\" }"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pack.packIndex").value(4))
                .andExpect(jsonPath("$.tag.uid").value("04D4E6F7"));

        mockMvc.perform(patch("/api/v1/packs/p4")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"status\": \"opened\", \"openedAt\": \"2026-12-10\" }"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("opened"))
                .andExpect(jsonPath("$.openedAt").value("2026-12-10"));
    }

    @Test
    void patchPack_invalidStatusIs400() throws Exception {
        createMultiPackMedicine();

        mockMvc.perform(patch("/api/v1/packs/p1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"status\": \"melted\" }"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void postTagsBind_rebindsUid() throws Exception {
        createMultiPackMedicine();

        mockMvc.perform(post("/api/v1/tags/bind")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{ \"uid\": \"04A1B2C3\", \"packId\": \"p2\", \"writeStatus\": \"ok\" }"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.uid").value("04A1B2C3"))
                .andExpect(jsonPath("$.packId").value("p2"));
    }

    @Test
    void postRecognitions_persistsPackModeAndConfidence() throws Exception {
        createMultiPackMedicine();

        mockMvc.perform(post("/api/v1/recognitions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "id": "r1", "medicineId": "m1", "packId": "p2", "nfcUid": "04B2C4D5",
                                  "recognitionMode": "vision", "confidence": 0.82,
                                  "resultStatus": "valid", "deviceId": "note14pro-01" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.packId").value("p2"))
                .andExpect(jsonPath("$.recognitionMode").value("vision"))
                .andExpect(jsonPath("$.confidence").value(0.82));
    }

    @Test
    void getStats_includesPackCounts() throws Exception {
        createMultiPackMedicine();

        mockMvc.perform(get("/api/v1/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.totalPacks").value(3))
                .andExpect(jsonPath("$.remainingPacks").value(3));
    }

    @Test
    void aiRecognize_reportsExplicitErrorCodes() throws Exception {
        // 未注入 DASHSCOPE_API_KEY → 503 AI_KEY_NOT_CONFIGURED；有 Key 时 MVP 仍为 501 NOT_IMPLEMENTED
        mockMvc.perform(post("/api/v1/ai/recognize").param("code", "6901234567890"))
                .andExpect(status().is5xxServerError())
                .andExpect(jsonPath("$.code").value(anyOf(is("AI_KEY_NOT_CONFIGURED"), is("NOT_IMPLEMENTED"))));

        mockMvc.perform(post("/api/v1/ai/recognize").param("mode", "vision").param("code", "690"))
                .andExpect(status().is5xxServerError())
                .andExpect(jsonPath("$.code").value(anyOf(is("AI_KEY_NOT_CONFIGURED"), is("NOT_IMPLEMENTED"))));
    }
}
