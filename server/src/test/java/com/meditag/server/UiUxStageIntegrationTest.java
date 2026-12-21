package com.meditag.server;

import com.meditag.server.domain.AppUser;
import com.meditag.server.domain.Family;
import com.meditag.server.domain.FamilyMember;
import com.meditag.server.repository.AppUserRepository;
import com.meditag.server.repository.AuthSessionRepository;
import com.meditag.server.repository.DeviceRepository;
import com.meditag.server.repository.FamilyMemberRepository;
import com.meditag.server.repository.FamilyRepository;
import com.meditag.server.repository.MedicinePackRepository;
import com.meditag.server.repository.MedicineRepository;
import com.meditag.server.repository.NfcTagRepository;
import com.meditag.server.repository.PairingCodeRepository;
import com.meditag.server.repository.SmsCodeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * UI/UX 开发阶段开关（meditag.dev.uiux-stage=true）：
 * 网页免登录回退为默认管理员；网页登录/注册与设备注册接口返回 403 FEATURE_DISABLED。
 */
@SpringBootTest(properties = {"meditag.dev.uiux-stage=true"})
@AutoConfigureMockMvc
class UiUxStageIntegrationTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private AppUserRepository userRepository;
    @Autowired
    private FamilyRepository familyRepository;
    @Autowired
    private FamilyMemberRepository memberRepository;
    @Autowired
    private AuthSessionRepository sessionRepository;
    @Autowired
    private SmsCodeRepository smsCodeRepository;
    @Autowired
    private DeviceRepository deviceRepository;
    @Autowired
    private PairingCodeRepository pairingCodeRepository;
    @Autowired
    private NfcTagRepository tagRepository;
    @Autowired
    private MedicinePackRepository packRepository;
    @Autowired
    private MedicineRepository medicineRepository;

    @BeforeEach
    void setUp() {
        tagRepository.deleteAll();
        packRepository.deleteAll();
        medicineRepository.deleteAll();
        deviceRepository.deleteAll();
        pairingCodeRepository.deleteAll();
        sessionRepository.deleteAll();
        memberRepository.deleteAll();
        familyRepository.deleteAll();
        smsCodeRepository.deleteAll();
        userRepository.deleteAll();

        Instant now = Instant.now();
        userRepository.save(AppUser.builder().id("u-preview-admin").phone("13800000000")
                .nickname("管理员").status("active").admin(true).createdAt(now).build());
        familyRepository.save(Family.builder().id("fam-preview").name("默认家庭")
                .createdByUserId("u-preview-admin").createdAt(now).build());
        memberRepository.save(FamilyMember.builder().id("m-preview").familyId("fam-preview")
                .userId("u-preview-admin").joinedAt(now).build());
    }

    @Test
    void me_without_login_returns_default_admin() throws Exception {
        mvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.id").value("u-preview-admin"))
                .andExpect(jsonPath("$.user.admin").value(true))
                .andExpect(jsonPath("$.currentFamilyId").value("fam-preview"))
                .andExpect(jsonPath("$.families.length()").value(1));
    }

    @Test
    void business_api_is_accessible_without_login() throws Exception {
        mvc.perform(get("/api/v1/medicines"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/v1/stats")).andExpect(status().isOk());
    }

    @Test
    void web_login_and_register_are_disabled() throws Exception {
        mvc.perform(post("/api/v1/auth/sms-code")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"13900000001\",\"scene\":\"login\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FEATURE_DISABLED"));
        mvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"13900000001\",\"code\":\"888888\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FEATURE_DISABLED"));
        mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"13900000001\",\"code\":\"888888\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FEATURE_DISABLED"));
    }

    @Test
    void device_registration_is_disabled() throws Exception {
        // 即使处于免登录预览上下文，生成配对码也被阶段开关拒绝
        mvc.perform(post("/api/v1/devices/pairing-codes"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FEATURE_DISABLED"));
        mvc.perform(post("/api/v1/devices/pair")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"123456\",\"name\":\"客厅手机\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FEATURE_DISABLED"));
    }
}
