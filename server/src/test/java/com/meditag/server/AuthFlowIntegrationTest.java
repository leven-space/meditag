package com.meditag.server;

import com.jayway.jsonpath.JsonPath;
import com.meditag.server.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * P0 端到端：注册 → 登录态访问 → 生成配对码 → 设备换令牌 → 设备查询/越权。
 * 覆盖认证拦截器、租户上下文与设备白名单在真实 MVC 链路上的行为。
 */
@SpringBootTest(properties = {"meditag.sms.expose-code=true", "meditag.sms.fixed-code-enabled=true"})
@AutoConfigureMockMvc
class AuthFlowIntegrationTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private AuthSessionRepository sessionRepository;
    @Autowired
    private FamilyMemberRepository memberRepository;
    @Autowired
    private FamilyRepository familyRepository;
    @Autowired
    private AppUserRepository userRepository;
    @Autowired
    private DeviceRepository deviceRepository;
    @Autowired
    private PairingCodeRepository pairingCodeRepository;
    @Autowired
    private SmsCodeRepository smsCodeRepository;
    @Autowired
    private NfcTagRepository tagRepository;
    @Autowired
    private MedicinePackRepository packRepository;
    @Autowired
    private MedicineRepository medicineRepository;

    @BeforeEach
    void clean() {
        tagRepository.deleteAll();
        packRepository.deleteAll();
        medicineRepository.deleteAll();
        deviceRepository.deleteAll();
        pairingCodeRepository.deleteAll();
        sessionRepository.deleteAll();
        memberRepository.deleteAll();
        familyRepository.deleteAll();
        userRepository.deleteAll();
        smsCodeRepository.deleteAll();
    }

    @Test
    void register_login_access_pair_device_whitelist() throws Exception {
        String phone = "13900000001";
        MvcResult sms = mvc.perform(post("/api/v1/auth/sms-code")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + phone + "\",\"scene\":\"register\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.debugCode").value("888888"))
                .andReturn();
        String code = JsonPath.read(sms.getResponse().getContentAsString(), "$.debugCode");

        MvcResult register = mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"" + phone + "\",\"code\":\"" + code
                                + "\",\"nickname\":\"小王\",\"familyName\":\"我的家\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.families.length()").value(1))
                .andExpect(jsonPath("$.currentFamilyId").isNotEmpty())
                .andExpect(jsonPath("$.accessToken").doesNotExist())
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andReturn();
        String accessToken = cookieValue(register, "mt_at");

        // 未带凭证 → 401
        mvc.perform(get("/api/v1/medicines")).andExpect(status().isUnauthorized());
        // 登录用户 → 200，且只看到当前家庭（空）
        mvc.perform(get("/api/v1/medicines")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        // 生成配对码 → 设备换长期令牌（匿名）
        MvcResult pairing = mvc.perform(post("/api/v1/devices/pairing-codes")
                        .header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").isNotEmpty())
                .andReturn();
        String pairingCode = JsonPath.read(
                pairing.getResponse().getContentAsString(), "$.code");

        MvcResult paired = mvc.perform(post("/api/v1/devices/pair")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + pairingCode + "\",\"name\":\"客厅手机\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deviceToken").isNotEmpty())
                .andReturn();
        String deviceToken = JsonPath.read(
                paired.getResponse().getContentAsString(), "$.deviceToken");

        // 设备可查询（未绑定 UID → 404 TAG_NOT_FOUND），但不可访问管理接口（403）
        mvc.perform(get("/api/v1/resolve?uid=UNKNOWN")
                        .header("Authorization", "Bearer " + deviceToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TAG_NOT_FOUND"));
        mvc.perform(get("/api/v1/medicines")
                        .header("Authorization", "Bearer " + deviceToken))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    /** 令牌只走 HttpOnly Cookie；从 Set-Cookie 头取回用于 Bearer 断言。 */
    private String cookieValue(MvcResult result, String name) {
        for (String header : result.getResponse().getHeaders("Set-Cookie")) {
            if (header.startsWith(name + "=")) {
                return header.substring(name.length() + 1, header.indexOf(';'));
            }
        }
        throw new IllegalStateException("缺少 Cookie: " + name);
    }
}
