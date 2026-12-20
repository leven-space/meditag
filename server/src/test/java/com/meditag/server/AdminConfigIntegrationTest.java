package com.meditag.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import com.meditag.server.domain.AppUser;
import com.meditag.server.domain.SystemSecret;
import com.meditag.server.repository.*;
import com.meditag.server.service.RuntimeConfigService;
import com.meditag.server.service.SecretStore;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 配置中心端到端：管理员权限、配置热更新与校验、密钥加密/掩码/连通性、审计，
 * 以及非管理员/设备访问被 403 拒绝。
 */
@SpringBootTest(properties = {
        "meditag.sms.expose-code=true",
        "meditag.security.master-key=test-master-key-for-admin-config"
})
@AutoConfigureMockMvc
class AdminConfigIntegrationTest {

    private static final String SECRET_KEY = "sk-test-secret-123456";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private AppUserRepository userRepository;
    @Autowired
    private AuthSessionRepository sessionRepository;
    @Autowired
    private FamilyRepository familyRepository;
    @Autowired
    private FamilyMemberRepository memberRepository;
    @Autowired
    private SmsCodeRepository smsCodeRepository;
    @Autowired
    private SystemConfigRepository configRepository;
    @Autowired
    private SystemSecretRepository secretRepository;
    @Autowired
    private AdminAuditLogRepository auditRepository;
    @Autowired
    private RuntimeConfigService runtimeConfig;
    @Autowired
    private SecretStore secretStore;

    private MockWebServer dashScope;

    @BeforeEach
    void setUp() throws Exception {
        dashScope = new MockWebServer();
        dashScope.start();
        clean();
        Instant now = Instant.now();
        userRepository.save(AppUser.builder().id("u-admin").phone("13800000000")
                .nickname("管理员").status("active").admin(true).createdAt(now).build());
        userRepository.save(AppUser.builder().id("u-normal").phone("13900000001")
                .nickname("普通用户").status("active").admin(false).createdAt(now).build());
    }

    @AfterEach
    void tearDown() throws Exception {
        dashScope.shutdown();
        clean();
    }

    private void clean() {
        auditRepository.deleteAll();
        configRepository.deleteAll();
        secretRepository.deleteAll();
        sessionRepository.deleteAll();
        smsCodeRepository.deleteAll();
        memberRepository.deleteAll();
        familyRepository.deleteAll();
        userRepository.deleteAll();
        runtimeConfig.reload();
        secretStore.clearCache();
    }

    private String login(String phone) throws Exception {
        MvcResult sms = mvc.perform(post("/api/v1/auth/sms-code")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + phone + "\",\"scene\":\"login\"}"))
                .andExpect(status().isOk())
                .andReturn();
        String code = JsonPath.read(body(sms), "$.debugCode");
        MvcResult result = mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + phone + "\",\"code\":\"" + code + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        return cookieValue(result, "mt_at");
    }

    private String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    private String cookieValue(MvcResult result, String name) {
        for (String header : result.getResponse().getHeaders("Set-Cookie")) {
            if (header.startsWith(name + "=")) {
                return header.substring(name.length() + 1, header.indexOf(';'));
            }
        }
        throw new IllegalStateException("缺少 Cookie: " + name);
    }

    private String chatResponse(String modelJson) throws Exception {
        return objectMapper.writeValueAsString(java.util.Map.of(
                "choices", java.util.List.of(java.util.Map.of(
                        "message", java.util.Map.of("content", modelJson)))));
    }

    @Test
    void nonAdminAndDeviceAreForbiddenWhileAdminSeesSnapshot() throws Exception {
        String adminToken = login("13800000000");
        String normalToken = login("13900000001");

        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.admin").value(true));
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + normalToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.admin").value(false));

        // 普通登录用户：配置中心全部 403
        mvc.perform(get("/api/v1/admin/config").header("Authorization", "Bearer " + normalToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(put("/api/v1/admin/config/ai.model")
                        .header("Authorization", "Bearer " + normalToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"hack-model\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/admin/secrets/dashscope-api-key")
                        .header("Authorization", "Bearer " + normalToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"" + SECRET_KEY + "\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/audit").header("Authorization", "Bearer " + normalToken))
                .andExpect(status().isForbidden());

        // 管理员：拿到配置快照与只读环境项，密钥未配置且不回显
        MvcResult snapshot = mvc.perform(get("/api/v1/admin/config")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(13))
                .andExpect(jsonPath("$.envOnly.length()").value(9))
                .andExpect(jsonPath("$.secrets[0].key").value("dashscope-api-key"))
                .andExpect(jsonPath("$.secrets[0].configured").value(false))
                .andExpect(jsonPath("$.secrets[0].source").value("none"))
                .andExpect(jsonPath("$.secrets[0].masked").doesNotExist())
                .andReturn();
        String snapshotBody = body(snapshot);
        assertTrue(snapshotBody.contains("MEDTAG_MASTER_KEY"));
        assertTrue(snapshotBody.contains("DB_PASSWORD"));
        assertFalse(snapshotBody.contains(SECRET_KEY));
    }

    @Test
    void adminUpdatesConfigWithValidationHotReloadAndAudit() throws Exception {
        String adminToken = login("13800000000");

        mvc.perform(put("/api/v1/admin/config/ai.model")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"qwen-test-model\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.key").value("ai.model"))
                .andExpect(jsonPath("$.value").value("qwen-test-model"))
                .andExpect(jsonPath("$.source").value("database"))
                .andExpect(jsonPath("$.hotReload").value(true));
        assertEquals("qwen-test-model", runtimeConfig.current().modelOrDefault());

        // 校验：非法值一律 400，不落库
        mvc.perform(put("/api/v1/admin/config/ai.timeoutSeconds")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"0\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(put("/api/v1/admin/config/web.allowedOrigins")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"*\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        mvc.perform(put("/api/v1/admin/config/sms.fixedCode")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"12ab\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/api/v1/admin/config/unknown.key")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"x\"}"))
                .andExpect(status().isNotFound());

        // 固定验证码热更新：下一次发码立即使用新值
        mvc.perform(put("/api/v1/admin/config/sms.fixedCode")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"123456\"}"))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/auth/sms-code")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"13900000009\",\"scene\":\"register\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.debugCode").value("123456"));

        // Cookie Secure 热更新：登出清除 Cookie 时立即带上 Secure
        mvc.perform(put("/api/v1/admin/config/auth.cookieSecure")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"true\"}"))
                .andExpect(status().isOk());
        MvcResult logout = mvc.perform(post("/api/v1/auth/logout"))
                .andExpect(status().isNoContent())
                .andReturn();
        assertFalse(logout.getResponse().getHeaders("Set-Cookie").isEmpty());
        assertTrue(logout.getResponse().getHeaders("Set-Cookie").stream()
                .allMatch(header -> header.contains("Secure")));

        // CORS 允许来源热更新：新来源立即生效
        mvc.perform(put("/api/v1/admin/config/web.allowedOrigins")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"http://example.test\"}"))
                .andExpect(status().isOk());
        mvc.perform(options("/api/v1/medicines")
                        .header("Origin", "http://example.test")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://example.test"));

        // 审计：谁、何时、改了什么；固定验证码只记掩码
        MvcResult audit = mvc.perform(get("/api/v1/admin/audit?limit=50")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.action=='CONFIG_UPDATE')]").isNotEmpty())
                .andReturn();
        String auditBody = body(audit);
        assertTrue(auditBody.contains("ai.model"));
        assertTrue(auditBody.contains("138****0000"));
        assertTrue(auditBody.contains("管理员"));
        assertTrue(auditBody.contains("******"));
        JsonNode logs = objectMapper.readTree(auditBody);
        boolean fixedCodeAudited = false;
        for (JsonNode log : logs) {
            if ("sms.fixedCode".equals(log.path("target").asText())) {
                fixedCodeAudited = true;
                assertEquals("******", log.path("newValueMasked").asText());
                assertEquals("******", log.path("oldValueMasked").asText());
            }
        }
        assertTrue(fixedCodeAudited);
        assertFalse(auditBody.contains("\"123456\""));
    }

    @Test
    void secretIsEncryptedMaskedTestedAndHotReloadsAi() throws Exception {
        String adminToken = login("13800000000");

        // 密钥录入：响应只回掩码，数据库只存密文
        MvcResult set = mvc.perform(put("/api/v1/admin/secrets/dashscope-api-key")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"" + SECRET_KEY + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configured").value(true))
                .andExpect(jsonPath("$.source").value("database"))
                .andExpect(jsonPath("$.masked").value("sk-****3456"))
                .andReturn();
        assertFalse(body(set).contains(SECRET_KEY));

        SystemSecret stored = secretRepository.findById("dashscope-api-key").orElseThrow();
        assertTrue(stored.getCiphertext().startsWith("v1:"));
        assertFalse(stored.getCiphertext().contains(SECRET_KEY));
        assertEquals("sk-****3456", stored.getMasked());
        assertEquals("138****0000", stored.getUpdatedBy());

        // 列表与审计也绝不出现明文
        MvcResult snapshot = mvc.perform(get("/api/v1/admin/config")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.secrets[0].masked").value("sk-****3456"))
                .andReturn();
        assertFalse(body(snapshot).contains(SECRET_KEY));

        // 配置热更新到 MockWebServer + 密钥连通性测试
        mvc.perform(put("/api/v1/admin/config/ai.baseUrl")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"" + dashScope.url("").toString() + "\"}"))
                .andExpect(status().isOk());
        dashScope.enqueue(new MockResponse().setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(chatResponse("{\"name\":\"阿莫西林胶囊\",\"confidence\":0.9}")));
        mvc.perform(post("/api/v1/admin/secrets/dashscope-api-key/test")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true))
                .andExpect(jsonPath("$.httpStatus").value(200));
        RecordedRequest testRequest = dashScope.takeRequest();
        assertEquals("Bearer " + SECRET_KEY, testRequest.getHeader("Authorization"));

        dashScope.enqueue(new MockResponse().setResponseCode(401).setBody("{}"));
        mvc.perform(post("/api/v1/admin/secrets/dashscope-api-key/test")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(false))
                .andExpect(jsonPath("$.httpStatus").value(401));
        dashScope.takeRequest();

        // 热更新生效到 AI 识别链路：新模型/版本/密钥无需重启
        mvc.perform(put("/api/v1/admin/config/ai.model")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"qwen-hot-model\"}"))
                .andExpect(status().isOk());
        mvc.perform(put("/api/v1/admin/config/ai.promptVersion")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"value\":\"v9\"}"))
                .andExpect(status().isOk());
        dashScope.enqueue(new MockResponse().setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody(chatResponse("{\"name\":\"布洛芬缓释胶囊\",\"confidence\":0.88}")));
        MockMultipartFile photo = new MockMultipartFile(
                "images", "front.jpg", "image/jpeg", new byte[]{1, 2, 3});
        mvc.perform(multipart("/api/v1/ai/recognize")
                        .file(photo)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.model").value("qwen-hot-model"))
                .andExpect(jsonPath("$.promptVersion").value("v9"));
        RecordedRequest aiRequest = dashScope.takeRequest();
        assertEquals("Bearer " + SECRET_KEY, aiRequest.getHeader("Authorization"));
        String aiBody = aiRequest.getBody().readUtf8();
        JsonNode aiJson = objectMapper.readTree(aiBody);
        assertEquals("qwen-hot-model", aiJson.path("model").asText());

        // 审计只记掩码
        MvcResult audit = mvc.perform(get("/api/v1/admin/audit?limit=50")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.action=='SECRET_CREATE')]").isNotEmpty())
                .andReturn();
        String auditBody = body(audit);
        assertTrue(auditBody.contains("sk-****3456"));
        assertFalse(auditBody.contains(SECRET_KEY));

        // 删除密钥：数据库记录消失，回到未配置；旧密钥不能再用
        mvc.perform(delete("/api/v1/admin/secrets/dashscope-api-key")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.configured").value(false))
                .andExpect(jsonPath("$.source").value("none"));
        assertTrue(secretRepository.findById("dashscope-api-key").isEmpty());
        mvc.perform(post("/api/v1/ai/recognize")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("AI_UNAVAILABLE"));
    }
}
