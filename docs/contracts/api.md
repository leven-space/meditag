# 跨端 API 契约（MVP · v4.0 账号与租户）

> 设备侧 ↔ 后台 ↔ 网页的唯一契约来源。任何改动先改这里，再改三端代码。
> 对齐产品文档 v3.5（`docs/智能药盒_产品规划文档.md`）与 `docs/产品完善方案.md` §9 决策。
> 基址：HTTPS（MVP 内网联调允许 HTTP，见 device network_security_config）。
> **全部为实时请求**，失败即提示重试，无客户端补报队列。
> **字段命名**：后端 Jackson 与设备 kotlinx.serialization 统一使用 camelCase，**查询参数同样 camelCase**。
> **时间格式**：资源字段 `*At` 与 `timestamp` 为 ISO-8601 UTC 字符串；上报入参的 `timestampEpoch` 为 epoch 秒（省略取服务端当前时间）。

## 0. v4.0 变更（账号与租户）

1. **新增两类身份**：登录用户（网页，手机号 + 短信验证码）与设备（配对码换长期令牌）。不做 owner/member 角色矩阵；仅增加最小管理员标记 `app_user.is_admin`，用于访问配置中心（见 §0.4）。
2. **新增接口**：`/auth/*`（验证码、注册、登录、刷新、登出、当前用户）、`/families/*`（列表、新建、切换）、`/devices/*`（配对码、配对、列表、改名、吊销）。
3. **租户规则**：`familyId` 不再由客户端传入；业务接口一律按认证上下文中的 `currentFamilyId`（用户）或 `device.familyId`（设备）隔离。跨家庭访问返回 `404`。
4. **设备权限边界**：设备令牌仅可访问「查询 + 录入」白名单接口（见 §0.2），其余返回 `403`。
5. **一人多家庭**：用户与家庭多对多，会话保存 `currentFamilyId`，可切换。
6. **持久化**：`Medicine` / `MedicinePack` / `RecognitionLog` / `DeviceLog` 增加 `familyId`；客户端不再传该字段。

### 0.1 身份凭证

| 身份 | 获取方式 | 请求携带 | 有效期 |
|------|----------|----------|--------|
| 登录用户 | `POST /auth/login`（手机号 + 验证码） | `Cookie: mt_at=<accessToken>`；或 `Authorization: Bearer <accessToken>` | access 2h / refresh 30d |
| 设备 | `POST /devices/pair`（配对码） | `Authorization: Bearer <deviceToken>` | 长期，直至吊销/解绑 |

- Cookie 均为 `HttpOnly` + `SameSite=Lax`；`Secure` 在生产开启。refresh token 存 `mt_rt`。
- 服务端只存令牌哈希；`deviceToken` 仅在配对响应中明文返回一次。
- 所有非白名单接口缺凭证返回 `401 UNAUTHORIZED`；设备访问管理接口返回 `403 FORBIDDEN`。
- 无需鉴权：`POST /auth/sms-code`、`POST /auth/register`、`POST /auth/login`、`POST /auth/refresh`、`POST /devices/pair`、`GET /actuator/health`、`/swagger-ui/**`、`/v3/api-docs/**`。

### 0.2 设备令牌接口白名单

| 方法 | 路径 |
|------|------|
| GET | `/api/v1/resolve?uid=` |
| GET | `/api/v1/speech?text=` |
| POST | `/api/v1/medicines` |
| POST | `/api/v1/packs` |
| POST | `/api/v1/tags/bind` |
| POST | `/api/v1/recognitions` |
| POST | `/api/v1/device-logs` |
| POST | `/api/v1/ai/recognize` |
| POST | `/api/v1/tags/backfill`（M1 预留） |
| GET | `/api/v1/drug-lookup`（M1 预留） |

> 设备**只能查询和录入**；编辑、删除、标记开封/用完、家庭与设备管理均不开放。

### 0.2.1 联调默认值（上线前必须调整）

- **固定验证码**：默认开启，登录/注册统一为 **`888888`**；开关与码值可在后台配置中心修改（热生效），也可用环境变量 `SMS_FIXED_CODE_ENABLED` / `SMS_FIXED_CODE` 作为初始默认值。上线前必须在配置中心关闭或设为 `false`。
- **默认管理员**：手机号 **`13800000000`**，昵称「管理员」，由 Flyway `V2__seed_admin.sql` 写入并归属「默认家庭」，`V3` 迁移为其加上 `is_admin=true`；不做 owner/member 角色矩阵，`is_admin` 只控制配置中心访问。凭固定验证码登录。
- **设备后台地址**：出厂默认 `http://192.168.31.79:8080`；配对页「服务器设置」可在运行期修改并持久化，换 IP 无需改源码或重装。
- **Docker 部署**：`server/` 提供 `Dockerfile` 与 `docker-compose.yml`，默认 `postgres` profile 并由 Flyway 初始化表与管理员。
- **UI/UX 开发阶段开关（仅本地）**：环境变量 `MEDITAG_UIUX_STAGE=true`（对应 `meditag.dev.uiux-stage`）开启后：① 网页业务接口免登录，认证拦截器在无有效凭证时回退为默认管理员（`is_admin=true`）及其第一个家庭的预览会话，`GET /auth/me` 照常返回；② `POST /auth/sms-code`、`/auth/register`、`/auth/login` 与设备注册 `POST /devices/pairing-codes`、`/devices/pair` 返回 `403 FEATURE_DISABLED`（`message` 形如「UI/UX 开发阶段已关闭设备注册」）。默认关闭，`prod`/`production`/`postgres` profile 下开启会启动失败；上线前必须关闭。网页侧对应开关为 `VITE_UIUX_STAGE`（`pnpm dev` 默认开启，`pnpm build` 默认关闭）。

## 0.3 相对 v3.5 的变更（数据模型）

- 数据模型由「单药 + `nfcUid` 一对一」改为**三层**：`Medicine`（批次）→ N `MedicinePack`（实物板）→ 1 `NfcTag`（标签）。
- `Medicine` 移除 `nfcUid`，新增 `batchNo`、`identitySource`、`needsTag`。
- `RecognitionLog` 新增 `packId`、`recognitionMode`、`confidence`；`nfcUid` 保留为识别时的标签快照。
- 新增/补齐接口：`GET /resolve?uid=`、`POST /packs`、`PATCH /packs/{id}`、`POST /tags/bind`；预留 `POST /tags/backfill`、`POST /ai/recognize?mode=vision`。
- `POST /medicines` 升级为**多板建档一次事务**（见下）。

## 0.4 管理后台配置中心（仅管理员）

> 目标：密钥与网络/业务开关在网页后台维护，不再依赖改环境变量重启。
> 权限：`app_user.is_admin=true` 的登录用户才能访问 `/api/v1/admin/**`；设备令牌与其他登录用户一律 `403 FORBIDDEN`（`{"code":"FORBIDDEN","message":"仅管理员可访问配置中心"}`）。

### 0.4.1 密钥管理

- 密钥密文落库表 `system_secret`，使用 **AES-GCM** 加密（`v1:<base64(iv||ciphertext||tag)>`，每次写入随机 12 字节 IV）。
- **主密钥只来自环境变量 `MEDTAG_MASTER_KEY`**（`meditag.security.master-key`），不落库、不进代码/日志；未配置时写密钥返回 `503 MASTER_KEY_MISSING`，读取已有密文返回 `503 SECRET_DECRYPT_FAILED`。
- Key 明文绝不落库、不写日志、不回显前端；所有响应与审计只返回掩码（如 `sk-****cdef`）。
- 生效优先级：数据库密文 > 环境变量 `DASHSCOPE_API_KEY`（兼容旧部署兜底）。
- `GET /api/v1/admin/config` 返回 `secrets` 视图：

```jsonc
{ "key": "dashscope-api-key", "label": "DashScope API Key", "envVar": "DASHSCOPE_API_KEY",
  "configured": true, "masked": "sk-****cdef",
  "source": "database|environment|none",
  "updatedAt": "2026-12-20T09:00:00Z", "updatedBy": "138****0000" }
```

- `PUT /api/v1/admin/secrets/{key}`：请求 `{ "value": "sk-..." }` → 加密落库并返回新视图；`DELETE` 删除数据库记录（若环境变量仍有值则回退到环境变量）。
- `POST /api/v1/admin/secrets/{key}/test`：用当前生效密钥向百炼 chat completions 发 1 token 探测，返回 `{ "ok": true|false, "message": "连接成功…", "latencyMs": 120, "httpStatus": 200 }`；未配置密钥返回 `400 SECRET_NOT_CONFIGURED`。测试不落库、不回显 Key。

### 0.4.2 界面可改配置（数据库覆盖，改完立即生效）

| 配置键 | 环境变量兜底 | 默认 | 校验 | 生效方式 |
|--------|--------------|------|------|----------|
| `ai.baseUrl` | `DASHSCOPE_BASE_URL` | 百炼业务空间 Host | http(s) URL | 立即（每次 AI 调用读取） |
| `ai.model` | `DASHSCOPE_AI_MODEL` | `qwen4-max` | 非空 | 立即 |
| `ai.promptVersion` | `DASHSCOPE_AI_PROMPT_VERSION` | `v2` | 非空 | 立即（响应回带） |
| `ai.timeoutSeconds` | `meditag.ai.timeout-seconds` | `60` | 1–600 | 立即（单次调用超时） |
| `ai.rateLimit.maxRequests` | `meditag.ai.rate-limit.max-requests` | `10` | 1–10000 | 立即 |
| `ai.rateLimit.windowSeconds` | `meditag.ai.rate-limit.window-seconds` | `60` | 1–3600 | 立即 |
| `tts.endpoint` | `DASHSCOPE_TTS_ENDPOINT` | 百炼语音合成地址 | http(s) URL | 立即 |
| `tts.model` | `DASHSCOPE_TTS_MODEL` | `qwen3-tts-flash` | 非空 | 立即 |
| `tts.voice` | `DASHSCOPE_TTS_VOICE` | `Cherry` | 非空 | 立即 |
| `web.allowedOrigins` | `WEB_ALLOWED_ORIGINS` | `http://localhost:5173` | 逗号分隔 http(s) 来源，禁止 `*` | 立即（动态 CORS 过滤） |
| `auth.cookieSecure` | `AUTH_COOKIE_SECURE` | `false` | `true/false` | 立即（下一次写 Cookie） |
| `sms.fixedCodeEnabled` | `SMS_FIXED_CODE_ENABLED` | `true` | `true/false` | 立即（下一次发码） |
| `sms.fixedCode` | `SMS_FIXED_CODE` | `888888` | 6 位数字 | 立即（下一次发码） |

接口：
- `PUT /api/v1/admin/config/{key}` 请求 `{ "value": "..." }`，返回更新后的配置项 `{ key, group, label, description, type, value, source, envVar, sensitive, hotReload }`；非法值 `400 VALIDATION_ERROR`，未知 key `404 NOT_FOUND`。
- `GET /api/v1/admin/config` 返回 `{ "items": [...], "secrets": [...], "envOnly": [...] }`。

### 0.4.3 仍只走环境变量 / 启动配置的项（只读展示原因）

| 环境变量/配置 | 原因 |
|---------------|------|
| `DB_URL` / `DB_USER` / `DB_PASSWORD` | 数据源在 Spring 启动最早阶段就要建立连接；配置存放在数据库里形成先有鸡还是先有蛋，且数据库凭据属部署基础设施 |
| `MEDTAG_MASTER_KEY` | 用于解密数据库中的密钥；把主密钥放在被它加密的数据旁边会使加密失去意义，必须由部署环境注入 |
| `DASHSCOPE_API_KEY` | 仅作旧部署兜底；后台录入的加密密钥优先。保留环境变量便于无数据库配置的本地启动 |
| `SPRING_PROFILES_ACTIVE` / `SERVER_PORT` | 启动期决定加载的 profile 与监听端口，运行期无法热改，需重启 |
| `SMS_EXPOSE_CODE` | 联调期把验证码回显给接口调用方的高风险调试开关，故意禁止在后台打开，只能由部署环境显式开启 |
| `meditag.ai.prompt-template` / `DASHSCOPE_CHAT_PATH` | 提示词正文与上游兼容路径属代码评审范围，保留在 `application.yml`；提示词版本号可在界面热改并在响应回带 |
| `spring.servlet.multipart.*` / `meditag.ai.max-images` / `max-image-bytes` | 上传上限需与容器 multipart 启动配置配合，修改需重启 |

### 0.4.4 审计

配置/密钥变更写入 `admin_audit_log`：记录操作人（`userId` + 掩码手机号 + 昵称）、时间、动作（`CONFIG_UPDATE` / `SECRET_CREATE` / `SECRET_UPDATE` / `SECRET_DELETE`）、目标键、变更前/后值。敏感值只记掩码（密钥记 `sk-****cdef`，固定验证码记 `******`），**绝不记录密钥明文**。`GET /api/v1/admin/audit?limit=50` 按时间倒序返回（`limit` 1–200）。

## 数据模型

> 关系：`Medicine` 1 ── N `MedicinePack` 1 ── 1 `NfcTag`（每板至多一张有效标签）。
> 标签铁律：**标签内只写自身 UID**，不写药品业务数据；服务端按 `uid → packId → medicineId` 反查。

### Medicine 药品批次（身份 + 效期）

```jsonc
{
  "id": "uuid",
  "name": "阿莫西林胶囊",
  "spec": "0.25g*24粒",
  "producer": "xx制药",
  "productionDate": "2025-03",
  "expiryDate": "2027-03",
  "batchNo": "B2403",              // 同药同批判定锚点；不同批次建不同 Medicine
  "traceCode": "690...",
  "photoUrl": null,
  "familyId": "home-01",
  "memberId": null,                // 未来 Agent：用药人
  "usageNote": null,               // 未来 Agent：剂量用法
  "source": "ai_candidate|vision_candidate|manual|authoritative", // 字段来源（vision_candidate 仅 §3.7.5 视觉建档）
  "identitySource": "nfc|scan|vision_candidate|manual",           // 建档来源（v3.5 预留：区分视觉建档）
  "needsTag": false,               // 视觉建档未贴标签 → true，提示回填（§3.7.5）；绑定/回填标签后置 false
  "createdAt": "2026-12-16T09:00:00Z",
  "updatedAt": "2026-12-16T09:00:00Z"
}
```

> 原 `Medicine.nfcUid` 已移除（v3.5）：UID 下移到 `NfcTag`，支持一药多板；药名/效期只存批次层，不复制到每板。

### MedicinePack 实物板

```jsonc
{
  "id": "uuid",
  "medicineId": "uuid",
  "packIndex": 1,                  // 第几板，从 1 起；同一 medicine 内唯一
  "openedAt": null,                // 开封日期（status=opened 后有效；开封后期限 P1 在板层计算）
  "status": "sealed|opened|used_up",
  "createdAt": "2026-12-16T09:00:00Z",
  "updatedAt": "2026-12-16T09:00:00Z"
}
```

### NfcTag 物理标签

```jsonc
{
  "uid": "04A1B2C3",               // 主键；标签内写入的唯一内容
  "packId": "uuid",                // 所属实物板
  "writeStatus": "ok|failed",
  "writtenAt": "2026-12-16T09:00:00Z",
  "createdAt": "2026-12-16T09:00:00Z"
}
```

### RecognitionLog 识别记录

```jsonc
{
  "id": "uuid",
  "medicineId": "uuid",
  "packId": "uuid",                // 视觉/降级通道未绑定板时可为 null
  "nfcUid": "04A1B2C3",            // 识别时的标签快照（v3.5 §4.2 保留）；视觉/降级可空
  "recognitionMode": "nfc|vision|fallback", // 识别通道（v3.5 预留：§3.7 上下结构）；nfc 缺省
  "confidence": null,              // 视觉候选置信度（nfc 模式为 null）
  "resultStatus": "valid|expiring|expired|unknown",
  "deviceId": "note14pro-01",
  "timestamp": "2026-12-16T09:00:00Z"
}
```

### DeviceLog 设备日志

```jsonc
{ "id": "uuid", "deviceId": "note14pro-01", "level": "INFO|WARN|ERROR",
  "event": "WRITE_NFC|READ_NFC|AI_RECOGNIZE|SYNC|SCAN", "message": "...", "timestamp": "..." }
```

### ResolveResponse（`GET /resolve?uid=` 专有响应）

```jsonc
{
  "uid": "04A1B2C3",
  "pack": { ...MedicinePack },
  "medicine": { ...Medicine },
  "resultStatus": "valid|expiring|expired|unknown"
}
```

> 服务端按 `NfcTag.packId → MedicinePack.medicineId` 反查，一次返回该板状态（`packIndex`/`openedAt`/`status`）与共享的药品身份/效期 + 过期判断。`uid` 未绑定返回 404。

### MedicineDetail（`GET /medicines/{id}` 与 `POST /medicines` 响应）

```jsonc
{
  "medicine": { ...Medicine },
  "packs": [
    { ...MedicinePack,
      "tag": { ...NfcTag } }     // 该板未贴标签时为 null
  ]
}
```

### PackWithTag（`POST /packs` 响应项）

```jsonc
{ ...MedicinePack, "tag": { ...NfcTag } /* 或 null */ }
```

### MedicineSummary（`GET /medicines` 列表项）

```jsonc
{
  ...Medicine 字段,
  "packCount": 3,                  // 总板数
  "openedPackCount": 0,
  "usedUpPackCount": 0,
  "resultStatus": "valid|expiring|expired|unknown"
}
```

### AppUser 登录用户

```jsonc
{
  "id": "uuid",
  "phone": "138****8000",   // 响应中脱敏；注册/登录请求传明文
  "nickname": "小王",
  "status": "active",
  "createdAt": "2026-12-20T09:00:00Z",
  "lastLoginAt": "2026-12-20T09:00:00Z",
  "admin": false            // 最小管理员标记，仅 true 可访问 /api/v1/admin/**
}
```

### Family 家庭

```jsonc
{ "id": "uuid", "name": "我的家", "createdAt": "2026-12-20T09:00:00Z" }
```

### Device 设备（响应不含令牌）

```jsonc
{
  "id": "uuid",
  "familyId": "uuid",
  "name": "客厅药盒手机",
  "model": "Redmi Note 14 Pro",
  "status": "active|revoked|unbound",
  "pairedAt": "2026-12-20T09:00:00Z",
  "lastSeenAt": "2026-12-20T10:00:00Z"
}
```

### MeResponse（`GET /auth/me`）

```jsonc
{
  "user": { ...AppUser },
  "currentFamilyId": "uuid",
  "families": [ { ...Family } ]
}
```

## 接口总览

| 方法 | 路径 | 用途 | 调用方 | 身份 |
|------|------|------|--------|------|
| POST | `/api/v1/auth/sms-code` | 发送验证码（scene: register/login） | 网页 | 匿名 |
| POST | `/api/v1/auth/register` | 手机号 + 验证码注册并建家庭 | 网页 | 匿名 |
| POST | `/api/v1/auth/login` | 手机号 + 验证码登录 | 网页 | 匿名 |
| POST | `/api/v1/auth/refresh` | 刷新 access token | 网页 | 持 refresh |
| POST | `/api/v1/auth/logout` | 登出并吊销会话 | 网页 | 登录用户 |
| GET | `/api/v1/auth/me` | 当前用户 + 家庭列表 + 当前家庭 | 网页 | 登录用户 |
| GET | `/api/v1/admin/config` | 配置中心快照：可改配置 + 密钥掩码 + 环境变量只读项 | 网页 | 管理员 |
| PUT | `/api/v1/admin/config/{key}` | 修改单项配置（热生效 + 审计） | 网页 | 管理员 |
| PUT | `/api/v1/admin/secrets/{key}` | 录入/修改密钥（AES-GCM 加密落库） | 网页 | 管理员 |
| DELETE | `/api/v1/admin/secrets/{key}` | 删除数据库中的密钥（回退环境变量兜底） | 网页 | 管理员 |
| POST | `/api/v1/admin/secrets/{key}/test` | 一键测试密钥连通性 | 网页 | 管理员 |
| GET | `/api/v1/admin/audit?limit=` | 配置/密钥变更审计记录 | 网页 | 管理员 |
| GET | `/api/v1/families` | 我的家庭列表 | 网页 | 登录用户 |
| POST | `/api/v1/families` | 新建家庭 | 网页 | 登录用户 |
| GET | `/api/v1/families/{id}` | 家庭信息（须为成员） | 网页 | 登录用户 |
| POST | `/api/v1/families/{id}/switch` | 切换当前家庭 | 网页 | 登录用户 |
| POST | `/api/v1/devices/pairing-codes` | 生成配对码（10 分钟） | 网页 | 登录用户 |
| POST | `/api/v1/devices/pair` | 设备配对换长期令牌 | 设备 | 匿名（凭码） |
| GET | `/api/v1/devices` | 当前家庭设备列表 | 网页 | 登录用户 |
| PATCH | `/api/v1/devices/{id}` | 设备改名 | 网页 | 登录用户 |
| DELETE | `/api/v1/devices/{id}` | 吊销并解绑设备 | 网页 | 登录用户 |
| POST | `/api/v1/medicines` | 上报/新建药品批次（含 N 板一次事务，见 §3.6.2） | 设备/网页 | 登录用户/设备 |
| PUT | `/api/v1/medicines/{id}` | 更新药品批次 | 网页 | 登录用户 |
| GET | `/api/v1/medicines/{id}` | 查药品批次详情（含其所有板/标签） | 网页 | 登录用户 |
| GET | `/api/v1/medicines?status=` | 查询当前家庭库存（按批次，附板数） | 网页 | 登录用户 |
| POST | `/api/v1/packs` | 追加实物板（再买同批时） | 设备/网页 | 登录用户/设备 |
| PATCH | `/api/v1/packs/{id}` | 标记开封/用完（板级状态） | 网页 | 登录用户 |
| POST | `/api/v1/tags/bind` | 绑定/重绑标签 UID → packId（写坏重贴时） | 设备/网页 | 登录用户/设备 |
| **GET** | **`/api/v1/resolve?uid=`** | **碰一碰核心**：UID → Pack → Medicine 详情 + 过期判断，一次返回 | 设备 | 登录用户/设备 |
| POST | `/api/v1/recognitions` | 上报识别记录 | 设备 | 登录用户/设备 |
| POST | `/api/v1/device-logs` | 上报设备日志（可批量） | 设备 | 登录用户/设备 |
| GET | `/api/v1/device-logs?deviceId=&level=&from=&to=` | 查询当前家庭日志 | 网页 | 登录用户 |
| GET | `/api/v1/stats` | 当前家庭库存/临期/过期统计（含板数） | 网页 | 登录用户 |
| POST | `/api/v1/ai/recognize` | **云端 AI 识别代理**：多图/码数据 → 返回候选字段；`mode=vision` 时为视觉降级认药（M1） | 设备/网页 | 登录用户/设备 |
| GET | `/api/v1/drug-lookup?code=` | **云端权威药品查询（未来服务器）** | 设备/网页 | 登录用户/设备 |
| 🔮 POST | `/api/v1/tags/backfill` | **视觉建档回填标签**（M1，§3.7.5）：视觉建档的药补写并绑定一张 NFC 标签 | 设备 | 登录用户/设备 |

## 关键接口约定

### 鉴权与租户规则

1. 业务接口必须带登录用户 access token 或设备令牌；缺凭证 `401`。
2. `Medicine` / `MedicinePack` / `RecognitionLog` / `DeviceLog` 的 `familyId` **由服务端写入**，请求体中的同名字段一律忽略。
3. 用户请求按会话 `currentFamilyId` 过滤；设备请求按 `device.familyId` 过滤。
4. 访问不属于当前家庭的资源（药/板/标签/设备）返回 `404`，不暴露资源是否存在。
5. 设备令牌越权访问管理接口返回 `403 FORBIDDEN`（不登出，仅拒绝本次请求）。
6. 令牌吊销/解绑后，设备继续请求返回 `401 DEVICE_REVOKED`。

### POST /api/v1/auth/sms-code

```jsonc
{ "phone": "13800138000", "scene": "register|login" }
```

响应：`200 { "sent": true, "expiresIn": 300 }`。开发/联调环境可配置 `meditag.sms.expose-code=true`，此时额外返回 `"debugCode": "123456"`；**生产必须关闭**。
限流：同一手机号 60 秒一次；返回 `429 SMS_TOO_FREQUENT`。

### POST /api/v1/auth/register

```jsonc
{ "phone": "13800138000", "code": "123456", "nickname": "小王", "familyName": "我的家" }
```

响应：`200 { "user": {...AppUser}, "currentFamilyId": "uuid", "families": [...] }`，令牌只通过 `mt_at` / `mt_rt` HttpOnly Cookie 下发，不在响应体回显。`familyName` 省略时默认「{nickname}的家」。
手机号已注册返回 `409 PHONE_ALREADY_REGISTERED`；验证码错误 `400 INVALID_SMS_CODE`。

### POST /api/v1/auth/login

```jsonc
{ "phone": "13800138000", "code": "123456" }
```

响应同上（不含注册信息）；未注册手机号返回 `404 USER_NOT_FOUND`。

### POST /api/v1/auth/refresh

无请求体，读取 `mt_rt` Cookie（或 body `{ "refreshToken": "..." }`）。成功轮换并下发新 Cookie；失败 `401 INVALID_REFRESH_TOKEN`。

### POST /api/v1/auth/logout

吊销当前会话并清除 Cookie，响应 `204`。幂等：access 已过期时也允许调用（按 refresh Cookie 吊销），避免残留失效 Cookie。

### GET /api/v1/auth/me

响应 `MeResponse`（见数据模型）。会话中 `currentFamilyId` 无效时，服务端自动回退为所属第一个家庭。

### GET/POST /api/v1/families

- `GET`：返回当前用户所属家庭数组。
- `POST`：`{ "name": "父母家" }` → 创建家庭并建立成员关系，同时把会话 `currentFamilyId` 切到新家庭。响应 `201 Family`。

### POST /api/v1/families/{id}/switch

将当前会话 `currentFamilyId` 切到指定家庭；非成员返回 `404`。响应 `200 MeResponse`。

### POST /api/v1/devices/pairing-codes

当前家庭生成 6 位数字配对码，有效期 10 分钟：

```jsonc
{ "code": "482913", "expiresAt": "2026-12-20T09:10:00Z" }
```

### POST /api/v1/devices/pair

```jsonc
{ "code": "482913", "name": "客厅药盒手机", "model": "Redmi Note 14 Pro" }
```

响应（令牌仅此一次明文）：

```jsonc
{ "deviceId": "uuid", "deviceToken": "opaque-token", "familyId": "uuid", "name": "客厅药盒手机" }
```

配对码无效/过期/已用返回 `400 PAIRING_CODE_INVALID`。同一来源 1 分钟内失败 8 次返回 `429 TOO_MANY_PAIR_ATTEMPTS`；同一配对码只可成功消费一次。

### GET/PATCH/DELETE /api/v1/devices

- `GET`：当前家庭设备列表（不含令牌）。
- `PATCH /{id}`：`{ "name": "..." }`。
- `DELETE /{id}`：吊销并解绑；设备旧令牌立即失效。跨家庭 `404`。

### POST /api/v1/medicines — 多板建档（一次事务）

请求：

```jsonc
{
  "medicine": {
    "id": "uuid",                  // 必填，设备生成 UUID，幂等键
    "name": "阿莫西林胶囊",
    "spec": "0.25g*24粒",
    "producer": "xx制药",
    "productionDate": "2025-03",
    "expiryDate": "2027-03",
    "batchNo": "B2403",
    "traceCode": "690...",
    "source": "ai_candidate",
    "identitySource": "scan"
  },
  "packs": [                       // N 个实物板；视觉建档未贴标签时允许空数组 []
    {
      "id": "uuid",                // 板 id，设备生成
      "packIndex": 1,              // 从 1 起，同一 medicine 内唯一
      "tag": {                     // 每板至多一张；未贴标签时为 null；packId 由所在板推导
        "uid": "04A1B2C3",         // 写入标签的唯一内容，全局唯一
        "writeStatus": "ok",
        "writtenAt": "2026-12-16T09:00:00Z"
      }
    }
  ]
}
```

响应：`200 MedicineDetail`（`createdAt`/`updatedAt` 由服务端生成；`familyId` 由认证上下文写入，请求体传了也忽略）。

**多板建档事务语义**：

1. 服务端在一个事务内落库 **1 个 Medicine + N 个 MedicinePack + N 个 NfcTag**；任一校验或写入失败**整体回滚**，绝不出现「药建了、板没建全」。
2. 设备端失败后**整单重试**；以 `medicine.id` 为幂等键，重复上报覆盖或忽略，不重复建板/标签（同 `(medicineId, packIndex)` 覆盖，tag 按 `uid` upsert）。
3. `uid` 全局唯一（一张标签只能属于一块板）；`packIndex` 从 1 起且同一 medicine 内唯一。
4. 去重提示：`batchNo`（或 `traceCode`）在**同一家庭内**命中已有批次时返回 `409`：

```jsonc
{ "code": "DUPLICATE_BATCH", "message": "已建档，是给同一盒追加板吗", "existingMedicineId": "uuid" }
```

设备据此提示用户是否走 `POST /api/v1/packs` 追加板；不同批次不自动合并（`batchNo` 为身份锚点）。同药同批追加板走 `POST /packs`。

### PUT /api/v1/medicines/{id}

请求体为 `Medicine`（`id` 必须与路径一致）。仅更新批次层的身份/效期字段，**不动 Pack/Tag**（板与标签分别走 `/packs`、`/tags/bind`）。响应：`200 Medicine`。

### POST /api/v1/packs — 追加实物板

```jsonc
{
  "medicineId": "uuid",
  "packs": [
    { "id": "uuid", "packIndex": 4,
      "tag": { "uid": "04D4B5C6", "writeStatus": "ok", "writtenAt": "2026-12-16T09:00:00Z" } }
  ]
}
```

响应：`200 PackWithTag[]`。同样整体事务、失败回滚；`packIndex` 在既有批次内继续递增且唯一。

### PATCH /api/v1/packs/{id}

```jsonc
{ "status": "opened|used_up", "openedAt": "2026-12-16T09:00:00Z" }
```

`status` 必填；`openedAt` 可省，`status=opened` 且省略时取服务端当前时间。响应：`200 MedicinePack`。只改板状态，不动药品效期与其他板；板不存在返回 404。

### POST /api/v1/tags/bind — 绑定/重绑标签

```jsonc
{ "uid": "04A1B2C3", "packId": "uuid", "writeStatus": "ok", "writtenAt": "2026-12-16T09:00:00Z" }
```

响应：`200 NfcTag`。

- 一个 Pack 至多一张有效标签：重绑时替换该 Pack 原绑定，不影响药品身份与其他板。
- 一个 `uid` 只能绑定一个 Pack：若 `uid` 已绑其他板，以本次覆盖（旧绑定解除）。
- `packId` 不存在返回 404。

### GET /api/v1/resolve?uid=

响应：`200 ResolveResponse`（见上）。`uid` 未绑定返回 404。过期判断在服务端结构化计算，规则见「过期状态枚举」。该接口不写识别日志，设备随后按流程实时 `POST /recognitions`。

### GET /api/v1/speech?text=

碰一碰语音播报：设备把要念的一句话交给后台，后台调百炼（DashScope）同步语音合成后直接回传音频字节。

- 响应：`200`，`Content-Type` 为上游音频类型（通常 `audio/wav`），响应体为音频二进制，`Cache-Control: no-store`。
- `text` 为空或超过 200 字返回 `400 VALIDATION_ERROR`；上游失败/无音频返回 `502 SPEECH_FAILED`。
- 未配置环境变量 `DASHSCOPE_API_KEY` 返回 `503 SPEECH_UNAVAILABLE`，设备应降级为只显示大字，不阻断识别结果。
- **AI Key 只在服务端**，设备永远拿不到 Key 与上游地址；音频不落库、不缓存，播报内容由设备按 `结果 + 效期 + 状态` 生成。

### POST /api/v1/recognitions

```jsonc
{
  "id": "uuid",
  "medicineId": "uuid",
  "packId": "uuid",
  "nfcUid": "04A1B2C3",
  "recognitionMode": "nfc|vision|fallback",
  "confidence": null,
  "resultStatus": "valid|expiring|expired|unknown",
  "deviceId": "note14pro-01",
  "timestampEpoch": 1797396400
}
```

响应：`200 RecognitionLog`（`timestamp` 为 ISO-8601）。幂等键 `id`。视觉/降级模式：`packId`/`nfcUid` 可为 `null`，`confidence` 为候选置信度；`resultStatus` 只取自云端既有 Medicine 效期（未命中/效期缺失时为 `unknown`），**视觉结果不产出效期**。

### POST /api/v1/device-logs

请求体同 `DeviceLog`（`timestampEpoch` 为 epoch 秒，可省略）；支持数组批量上报。字段含义不变。

### GET /api/v1/stats

```jsonc
{ "total": 12,          // 药品批次数
  "expiring": 2, "expired": 1,
  "packTotal": 30, "packOpened": 4, "packUsedUp": 6 }
```

### POST /api/v1/ai/recognize

查询参数 `mode`：省略 = 药盒字段识别（默认）；`mode=vision` = 视觉降级认药（M1 预留，MVP 返回 501）。
请求：`multipart/form-data`。

| 字段 | 必填 | 说明 |
|------|------|------|
| `images` | 否 | 可重复传多张照片（药盒 6 个面），最多 6 张；支持 jpeg/png/webp/bmp，单张 ≤ 8MB |
| `image` | 否 | 单图兼容字段，等价于一张 `images` |
| `code` | 否 | 包装码数据（条码/追溯码），可单独使用或与图片同时传 |

> `images`/`image` 与 `code` 至少提供一个；都没有返回 `400 VALIDATION_ERROR`。
> 模型与提示词均在服务端配置：`qwen4-max` + `meditag.ai.prompt-version`；响应回带模型名与提示词版本，便于追溯。
> 超过限流阈值返回 `429 AI_RATE_LIMITED`（默认每身份 60 秒 10 次）。

默认模式响应：

```jsonc
{ "fields": { "name": {"value":"阿莫西林胶囊","confidence":0.95},
              "spec": {"value":"0.25g×24粒","confidence":0.95},
              "producer": {"value":"安宁制药有限公司","confidence":0.95},
              "batchNo": {"value":"B2403","confidence":0.95},
              "productionDate": {"value":"2025-03","confidence":0.95},
              "expiryDate": {"value":"2027-03","confidence":0.95} },
  "source": "ai_candidate",
  "mode": "fields",
  "model": "qwen4-max",
  "promptVersion": "v2",
  "imageCount": 2 }
```

视觉模式响应形态（M1 预留）：

```jsonc
{ "mode": "vision",
  "candidates": [ { "name": "阿莫西林胶囊", "confidence": 0.82 } ],
  "source": "vision_candidate" }
```

- AI 结果一律标候选，须经设备大字人工确认后才正式落库；AI 不作药品身份最终来源。
- 字段只允许 `name/spec/producer/batchNo/productionDate/expiryDate/traceCode`；日期必须是 `YYYY-MM`，否则整次响应判为非法（`502 AI_RESPONSE_INVALID`），绝不把脏日期写进候选。
- 视觉模式只返回药名/商品名候选（1–3 个 + `confidence`），**绝不返回 `productionDate`/`expiryDate`/`batchNo`，不参与过期判断**。
- 未配置环境变量 `DASHSCOPE_API_KEY` 时返回 `503 AI_UNAVAILABLE`；上游超时返回 `504 AI_TIMEOUT`；上游异常/非 200 返回 `502 AI_UPSTREAM_ERROR`；`mode=vision` 在 MVP 返回 501。
- 服务端只记录模型名、耗时、图片张数与响应码，**不记录图片内容、不记录 Key**。

### 🔮 POST /api/v1/tags/backfill（M1 预留，MVP 返回 501）

视觉建档（`needsTag=true`）的药补写并绑定一张 NFC 标签（§3.7.5）。

```jsonc
{ "medicineId": "uuid", "packId": null,   // packId 为空时服务端为该药新建一块板
  "uid": "04A1B2C3", "writeStatus": "ok", "writtenAt": "2026-12-16T09:00:00Z" }
```

响应：`200 MedicineDetail`（`needsTag` 置 `false`）。不改动药品效期；效期补全仍走包装扫码 + `PUT /medicines/{id}`。

### GET /api/v1/drug-lookup?code=

云端权威药品查询（未来服务器），MVP 返回 501。

### 通用错误响应

```jsonc
{ "code": "DUPLICATE_BATCH", "message": "给用户看的中文提示", "existingMedicineId": "uuid" }
```

HTTP 状态：`400` 参数校验失败；`401` 未登录/令牌无效（`UNAUTHORIZED`/`INVALID_REFRESH_TOKEN`/`DEVICE_REVOKED`）；`403` 设备令牌访问管理接口（`FORBIDDEN`）或 UI/UX 开发阶段关闭的功能（`FEATURE_DISABLED`）；`404` 资源/UID 不存在或跨家庭不可见；`409` 业务冲突（如批号去重、手机号已注册）；`429` 验证码发送过频（`SMS_TOO_FREQUENT`）或 AI 调用超限（`AI_RATE_LIMITED`）；`501` 预留能力未实现；`502` 上游 AI 异常/响应非法（`AI_UPSTREAM_ERROR`/`AI_RESPONSE_INVALID`）；`503` AI Key 未配置/依赖不可用（`AI_UNAVAILABLE`/`SPEECH_UNAVAILABLE`）；`504` AI 调用超时（`AI_TIMEOUT`）。设备端网络失败一律大字提示重试，不排队补报。

**通用错误码**：`UNAUTHORIZED`、`FORBIDDEN`、`FEATURE_DISABLED`、`INVALID_SMS_CODE`、`SMS_TOO_FREQUENT`、`PHONE_ALREADY_REGISTERED`、`USER_NOT_FOUND`、`INVALID_REFRESH_TOKEN`、`PAIRING_CODE_INVALID`、`DEVICE_REVOKED`、`NOT_FOUND`、`DUPLICATE_BATCH`、`VALIDATION_ERROR`、`SPEECH_FAILED`、`SPEECH_UNAVAILABLE`、`AI_UNAVAILABLE`、`AI_RATE_LIMITED`、`AI_TIMEOUT`、`AI_UPSTREAM_ERROR`、`AI_RESPONSE_INVALID`。

## 过期状态枚举（resultStatus）

| 值 | 含义 | 播报 |
|----|------|------|
| `valid` | >90 天 | 放心用 |
| `expiring` | 7–90 天 | 快到期，优先吃 |
| `expired` | 已过期 | 已过期，请勿服用 |
| `unknown` | 日期缺失/解析失败 | 请家人核对（绝不含糊放行） |

- 由服务端结构化计算（`ExpiryStatusCalculator`），设备与网页口径一致；有效期至取月末、失效期取月初。
- 视觉识别结果**绝不参与**过期判断；命中已有药时效期取云端既有记录。
