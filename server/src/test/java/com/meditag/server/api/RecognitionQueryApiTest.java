package com.meditag.server.api;

import com.meditag.server.domain.RecognitionLog;
import com.meditag.server.repository.RecognitionLogRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 识别记录查询接口（契约 §3.9）：筛选、分页、排序与非法入参。 */
@SpringBootTest
@AutoConfigureMockMvc
class RecognitionQueryApiTest {

    /** 固定基准时刻，避免依赖系统时钟。 */
    private static final long T0 = 1_797_400_000L;

    @Autowired private MockMvc mockMvc;
    @Autowired private RecognitionLogRepository repository;

    @BeforeEach
    void seed() {
        repository.deleteAll();
        repository.saveAll(List.of(
                log("r1", "dev-a", "nfc", T0),
                log("r2", "dev-a", "vision", T0 + 60),
                log("r3", "dev-b", "vision", T0 + 120),
                log("r4", "dev-a", "fallback", T0 + 180),
                log("r5", "dev-b", "nfc", T0 + 240)));
    }

    private RecognitionLog log(String id, String deviceId, String mode, long epochSecond) {
        return RecognitionLog.builder()
                .id(id)
                .medicineId("m1")
                .packId("p1")
                .nfcUid("04A1B2C3")
                .recognitionMode(mode)
                .resultStatus("valid")
                .deviceId(deviceId)
                .timestamp(Instant.ofEpochSecond(epochSecond))
                .build();
    }

    @Test
    void filtersByRecognitionMode() throws Exception {
        mockMvc.perform(get("/api/v1/recognitions").param("recognitionMode", "vision"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", "2"))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value("r3"))
                .andExpect(jsonPath("$[1].id").value("r2"))
                .andExpect(jsonPath("$[0].recognitionMode").value("vision"));
    }

    @Test
    void filtersByDeviceId() throws Exception {
        mockMvc.perform(get("/api/v1/recognitions").param("deviceId", "dev-b"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", "2"))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value("r5"))
                .andExpect(jsonPath("$[1].id").value("r3"));
    }

    @Test
    void filtersByModeAndDeviceCombined() throws Exception {
        mockMvc.perform(get("/api/v1/recognitions")
                        .param("deviceId", "dev-a").param("recognitionMode", "vision"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", "1"))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value("r2"));
    }

    @Test
    void filtersByInclusiveTimeRange() throws Exception {
        mockMvc.perform(get("/api/v1/recognitions")
                        .param("from", String.valueOf(T0 + 60))
                        .param("to", String.valueOf(T0 + 120)))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", "2"))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value("r3"))
                .andExpect(jsonPath("$[1].id").value("r2"));
    }

    @Test
    void paginatesNewestFirstWithFullTotalInHeader() throws Exception {
        mockMvc.perform(get("/api/v1/recognitions").param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", "5"))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value("r3"))
                .andExpect(jsonPath("$[1].id").value("r2"));

        mockMvc.perform(get("/api/v1/recognitions").param("page", "0").param("size", "5"))
                .andExpect(jsonPath("$[0].id").value("r5"))
                .andExpect(jsonPath("$[4].id").value("r1"));
    }

    @Test
    void pageBeyondLastReturnsEmptyArrayNot404() throws Exception {
        mockMvc.perform(get("/api/v1/recognitions").param("page", "9").param("size", "20"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", "5"))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void noMatchReturnsEmptyArray() throws Exception {
        mockMvc.perform(get("/api/v1/recognitions").param("deviceId", "ghost"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", "0"))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void rejectsInvalidRecognitionMode() throws Exception {
        mockMvc.perform(get("/api/v1/recognitions").param("recognitionMode", "sonar"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void rejectsInvalidPagingAndTimeRange() throws Exception {
        mockMvc.perform(get("/api/v1/recognitions").param("page", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        mockMvc.perform(get("/api/v1/recognitions").param("size", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        mockMvc.perform(get("/api/v1/recognitions").param("size", "201"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        mockMvc.perform(get("/api/v1/recognitions")
                        .param("from", String.valueOf(T0 + 240))
                        .param("to", String.valueOf(T0)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void defaultsReturnWholeSetNewestFirst() throws Exception {
        mockMvc.perform(get("/api/v1/recognitions"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Total-Count", "5"))
                .andExpect(jsonPath("$", hasSize(5)))
                .andExpect(jsonPath("$[0].id").value("r5"))
                .andExpect(jsonPath("$[4].id").value("r1"));
    }
}
