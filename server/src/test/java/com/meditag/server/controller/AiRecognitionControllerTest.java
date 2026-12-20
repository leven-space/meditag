package com.meditag.server.controller;

import com.meditag.server.auth.AuthContext;
import com.meditag.server.dto.AiRecognitionResponse;
import com.meditag.server.service.AiRecognitionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 控制器只做 multipart 绑定与身份键提取；视觉模式在 MVP 返回 501。 */
class AiRecognitionControllerTest {

    private AiRecognitionService service;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        service = mock(AiRecognitionService.class);
        mvc = MockMvcBuilders.standaloneSetup(new AiRecognitionController(service)).build();
        AuthContext.set(new AuthContext.Principal(
                AuthContext.Type.DEVICE, null, "dev-1", "fam-1", null));
    }

    @AfterEach
    void tearDown() {
        AuthContext.clear();
    }

    @Test
    void bindsMultipleImagesAndCodeWithDevicePrincipal() throws Exception {
        when(service.recognize(any(), any(), any(), any())).thenReturn(
                new AiRecognitionResponse(Map.of(), "ai_candidate", "fields",
                        "qwen4-max", "v1", 2));
        MockMultipartFile front = new MockMultipartFile("images", "front.jpg", "image/jpeg", new byte[]{1});
        MockMultipartFile back = new MockMultipartFile("images", "back.png", "image/png", new byte[]{2});

        mvc.perform(multipart("/api/v1/ai/recognize")
                        .file(front).file(back).param("code", "690123"))
                .andExpect(status().isOk());

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<MultipartFile>> captor = ArgumentCaptor.forClass(List.class);
        verify(service).recognize(any(), captor.capture(), eq("690123"), eq("device:dev-1"));
        assertEquals(2, captor.getValue().size());
    }

    @Test
    void visionModeStays501InMvp() throws Exception {
        mvc.perform(multipart("/api/v1/ai/recognize")
                        .file(new MockMultipartFile("images", "front.jpg", "image/jpeg", new byte[]{1}))
                        .param("mode", "vision"))
                .andExpect(status().isNotImplemented());

        verifyNoInteractions(service);
    }
}
