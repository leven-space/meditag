# server · 后台专项约定

> 覆盖根级 `AGENTS.md`；仅适用于 `server/` 目录。技术栈：Java 17 + Spring Boot 3.x + Gradle。

## 结构（分层不越界）
- `controller/`：只做入参校验（`@Valid`）与出参，不写业务逻辑。
- `service/`：业务逻辑。纯计算逻辑（如 `ExpiryStatusCalculator`）保持无 Spring 依赖、便于单测。
- `repository/`：Spring Data JPA，只做数据访问。
- `domain/`：JPA 实体；`dto/`：请求/响应 DTO，与实体分离。

## 约定
- UI/UX 开发阶段开关 `meditag.dev.uiux-stage`（环境变量 `MEDITAG_UIUX_STAGE`，默认 `false`）：开启时 `AuthInterceptor` 对无凭证请求回退为默认管理员预览会话，`UiUxStageGate` 关闭 `/auth/sms-code|register|login` 与 `/devices/pairing-codes|pair`（403 `FEATURE_DISABLED`）。`prod`/`production`/`postgres` profile 下禁止开启，上线前必须关闭。
- 上报幂等以 `id`（UUID）为键，见 `MedicineService.createBatch`（多板建档一次事务）。
- 过期状态口径与 API 契约一致：`valid / expiring / expired / unknown`，解析失败一律 `unknown`，绝不放行。
- **AI Key 只在服务端**：优先读取后台配置中心录入的密钥（`system_secret` 表 AES-GCM 密文，主密钥只来自环境变量 `MEDTAG_MASTER_KEY`），未录入时回退环境变量 `DASHSCOPE_API_KEY`；明文只允许在 `SecretStore`/`RuntimeConfigService` 与 `AiRecognitionService`/`SpeechService` 调用中使用，禁止落库、写日志、响应回显或提交仓库。未配置时 AI 接口返回 503，不影响其余接口。
- 百炼地址/模型/提示词版本/超时/限流等走配置中心（数据库覆盖，热生效），环境变量/`meditag.ai.*` 为初始兜底；提示词模板改动必须同时升级 `prompt-version`，响应会回带版本。
- 配置中心 `/api/v1/admin/**` 仅 `app_user.is_admin=true` 的登录用户可访问，其他用户/设备返回 403；所有配置与密钥变更必须写 `admin_audit_log`（敏感值只记掩码）。
- 服务端外部 HTTP 一律走 OkHttp：普通调用用默认 client，AI/视觉/TTS 长耗时调用用 `aiOkHttpClient`（带独立超时），**禁止再引入 RestTemplate/WebClient**。
- `/api/v1/drug-lookup` 为未来权威查询占位，MVP 返回 501。
- API 契约改动先改 `docs/contracts/api.md`。

## 命令（在 server/ 目录）
- 启动：`./gradlew bootRun`
- 测试：`./gradlew test`
- 检查：`./gradlew check`
