# 跨端 API 契约（MVP · 批次 / 板 / 标签三层模型）

> 设备侧 ↔ 后台 ↔ 网页的**唯一契约来源**。任何改动先改这里，再改三端代码（根级 `AGENTS.md` 铁律）。
> 依据：`docs/智能药盒_产品规划文档.md` **v3.5** §3.6（多板建模）/ §3.7.6（M1 预留字段）/ §4.2（数据模型）/ §4.3（接口）。
> 基址：HTTPS（MVP 内网联调允许 HTTP，见 device network_security_config）；鉴权：设备用静态 API Token（请求头 `Authorization: Bearer <token>`，MVP 后置）。
> 全部为**实时请求**，失败即提示重试，**无客户端补报队列、无离线缓存**。
> **字段命名**：后端 Jackson 与设备 kotlinx.serialization 统一使用 **camelCase**，本契约与之一致（产品文档中的 `snake_case` 仅为库表命名示意）。
> **版本**：v2（2026-12-16）—— 由「单药 + `nfcUid` 一对一」旧模型改为「**1 批次 → N 实物板 → N 标签**」三层模型，**移除 `Medicine.nfcUid`**。

## 0. 模型总览（为什么是三层）

```
Medicine 药品批次（身份 + 效期，一次建档只存一份）
   ├── MedicinePack #1（第 1 板）── NfcTag 04A1B2C3
   ├── MedicinePack #2（第 2 板）── NfcTag 04B2C4D5
   └── MedicinePack #3（第 3 板）── NfcTag 04C3D5E6
碰任一 UID → 反查 NfcTag.packId → MedicinePack.medicineId → 播报同一药名/效期 + 该板序号
```

| 层 | 实体 | 主键 | 关键约束 |
|----|------|------|----------|
| ① 药品批次 | `Medicine` | `id`（UUID） | 药名/效期只在批次层存一份；`batchNo` 是「同药同批」判定锚点 |
| ② 实物板 | `MedicinePack` | `id`（UUID） | 必须挂 `medicineId`；同一药内 `packIndex` 唯一；`status = sealed\|opened\|used_up` |
| ③ 物理标签 | `NfcTag` | `uid`（标签硬件 UID） | 必须挂 `packId`；标签内**只写 UID**，不写业务数据 |

## 1. 数据模型

### 1.1 Medicine 药品批次
```jsonc
{
  "id": "uuid",
  "name": "阿莫西林胶囊",
  "spec": "0.25g*24粒",
  "producer": "xx制药",
  "productionDate": "2025-03",      // 生产日期，yyyy-MM 或 yyyy-MM-dd
  "expiryDate": "2027-03",          // 有效期至，yyyy-MM 或 yyyy-MM-dd
  "batchNo": "B2403",               // 批次号（v3.5 新增）：同药不同批 → 不同 Medicine
  "traceCode": "690...",            // 追溯码；与 batchNo 一起用于重复建档提示
  "photoUrl": null,
  "familyId": "home-01",
  "memberId": null,                 // 未来 Agent：用药人
  "usageNote": null,                // 未来 Agent：剂量用法
  "source": "ai_candidate|manual|authoritative",        // 字段（身份/效期）来源
  "identitySource": "nfc|scan|vision_candidate|manual", // 建档来源（v3.5 预留：区分视觉冷启动建档）
  "needsTag": false,                // 视觉建档未贴标签 → true，网页提示「待补标签」
  "createdAt": "2026-12-16T09:00:00Z",
  "updatedAt": "2026-12-16T09:00:00Z"
  // 注：旧字段 nfcUid 已移除，UID 下移到 NfcTag
}
```

### 1.2 MedicinePack 实物板
```jsonc
{
  "id": "uuid",
  "medicineId": "uuid",
  "packIndex": 1,                  // 第几板，1..N，同一药内唯一
  "openedAt": null,                // 开封日期 yyyy-MM-dd；null = 未开封
  "status": "sealed|opened|used_up",
  "createdAt": "...",
  "updatedAt": "..."
}
```

### 1.3 NfcTag 物理标签
```jsonc
{
  "uid": "04A1B2C3",               // 标签硬件 UID（大写十六进制，无分隔符），作为主键
  "packId": "uuid",
  "writeStatus": "ok|failed",
  "writtenAt": "2026-12-16T09:00:00Z",
  "createdAt": "..."
}
```

### 1.4 RecognitionLog 识别记录
```jsonc
{
  "id": "uuid",
  "medicineId": "uuid",
  "packId": "uuid",                // v3.5 新增：碰的是哪块板
  "nfcUid": "04A1B2C3",
  "recognitionMode": "nfc|vision|fallback", // v3.5 新增：识别通道（§3.7 上下结构）
  "confidence": null,              // 视觉候选置信度；nfc 模式为 null
  "resultStatus": "valid|expiring|expired|unknown",
  "deviceId": "note14pro-01",
  "timestamp": "..."
}
```

### 1.5 DeviceLog 设备日志
```jsonc
{ "id": "uuid", "deviceId": "note14pro-01", "level": "INFO|WARN|ERROR",
  "event": "WRITE_NFC|READ_NFC|AI_RECOGNIZE|SYNC|SCAN", "message": "...", "timestamp": "..." }
```

## 2. 接口一览

| 方法 | 路径 | 用途 | 调用方 | 状态 |
|------|------|------|--------|------|
| POST | `/api/v1/medicines` | 上报/新建药品批次：**1 Medicine + N Pack + N Tag 一次事务** | 设备 | MVP |
| PUT | `/api/v1/medicines/{id}` | 更新药品批次（同样可携带 packs 全量覆盖） | 设备 | MVP |
| GET | `/api/v1/medicines/{id}` | 查批次详情（含其所有板与标签） | 设备/网页 | MVP |
| GET | `/api/v1/medicines?familyId=&status=` | 查询库存（按批次，附板数 `packCount`） | 网页 | MVP |
| **GET** | **`/api/v1/resolve?uid=`** | **碰一碰核心**：UID → Pack → Medicine + 过期判断，一次返回 | 设备 | MVP |
| POST | `/api/v1/packs` | 追加实物板（再买同批时） | 设备 | MVP |
| PATCH | `/api/v1/packs/{id}` | 标记开封 / 用完 | 设备 | MVP |
| POST | `/api/v1/tags/bind` | 绑定 / 重绑标签 UID → packId（写坏重贴） | 设备 | MVP |
| POST | `/api/v1/recognitions` | 上报识别记录 | 设备 | MVP |
| GET | `/api/v1/recognitions?deviceId=&recognitionMode=&from=&to=&page=&size=` | 查询识别记录（按设备/识别通道/时间范围筛选 + 分页） | 网页 | MVP |
| POST | `/api/v1/device-logs` | 上报设备日志（可批量） | 设备 | MVP |
| GET | `/api/v1/device-logs?deviceId=&level=&from=&to=` | 查询日志 | 网页 | MVP |
| GET | `/api/v1/stats` | 库存/临期/过期/板数统计 | 网页 | MVP |
| POST | `/api/v1/ai/recognize?mode=label\|vision` | 云端 AI 识别代理（码数据/照片 → 候选字段） | 设备 | `label` MVP / `vision` 预留 |
| GET | `/api/v1/drug-lookup?code=` | 云端权威药品查询（未来服务器） | 设备/网页 | 占位 501 |
| 🔮 POST | `/api/v1/tags/backfill` | 视觉建档回填标签（§3.7.5） | 设备 | **M1，本版不实现** |

## 3. 接口详情

### 3.1 POST /api/v1/medicines — 多板建档（一次事务）

请求体：`Medicine` 字段 + `packs` 数组（每条含该板的标签 UID）。
```jsonc
{
  "id": "m-uuid",
  "name": "阿莫西林胶囊",
  "spec": "0.25g*24粒",
  "producer": "xx制药",
  "productionDate": "2025-03",
  "expiryDate": "2027-03",
  "batchNo": "B2403",
  "traceCode": "6901234567890",
  "photoUrl": null,
  "familyId": "home-01",
  "memberId": null,
  "usageNote": null,
  "source": "manual",
  "identitySource": "scan",
  "needsTag": false,
  "packs": [
    { "id": "p1", "packIndex": 1, "tagUid": "04A1B2C3", "writeStatus": "ok" },
    { "id": "p2", "packIndex": 2, "tagUid": "04B2C4D5", "writeStatus": "ok" },
    { "id": "p3", "packIndex": 3, "tagUid": "04C3D5E6", "writeStatus": "ok" }
  ]
}
```

**事务语义（必须实现）**
1. 服务端在**单个事务**内落 1 个 `Medicine` + N 个 `MedicinePack` + N 个 `NfcTag`；任一步失败**整体回滚**，不得出现「药建了、板没建全」的半成品。
2. `id` 为幂等键：同 `id` 重复上报视为覆盖更新（该药的旧包/旧标签整体替换为新提交的集合）。
3. `packs` 可为空数组（视觉冷启动建档：先有药、后补标签，此时 `needsTag = true`）。
4. 失败返回 4xx + 结构化错误（见 §4），设备侧据此提示重试或人工核对。

**去重规则**
- 同 `familyId` 下 `batchNo` 非空且已存在**另一** `id` → `409 DUPLICATE_BATCH_NO`，响应带 `existingMedicineId`，设备提示「已建档，是给同一盒追加板吗」。
- 同 `familyId` 下 `traceCode` 非空且已存在另一 `id` → `409 DUPLICATE_TRACE_CODE`。
- `tagUid` 已被**其他药品**的板占用 → `409 UID_ALREADY_BOUND`（写坏重贴走 §3.5 重绑，不在此静默抢占）。
- 同一次请求内 `packIndex` 重复 → `400 VALIDATION_FAILED`。

响应：`MedicineDetailResponse`
```jsonc
{
  "medicine": { /* §1.1 */ },
  "packs": [
    { "pack": { /* §1.2 */ }, "tag": { /* §1.3 */ } },
    { "pack": { /* §1.2 */ }, "tag": null }
  ]
}
```

### 3.2 GET /api/v1/medicines/{id}
返回同上 `MedicineDetailResponse`；不存在 → `404 NOT_FOUND`。

### 3.3 GET /api/v1/medicines?familyId=&status=
`status` 取 `valid|expiring|expired|unknown`，服务端按 `ExpiryStatusCalculator` 口径过滤（与设备端一致）。
响应：数组，每项
```jsonc
{
  "medicine": { /* §1.1 */ },
  "packCount": 3,                 // 共 N 板（DoD「共 N 板」）
  "remainingPackCount": 2,        // status != used_up 的板数
  "resultStatus": "expiring"
}
```

### 3.4 GET /api/v1/resolve?uid= — 碰一碰（核心）
服务端按标签 UID 反查所属板与药品批次，**一次请求**返回身份、效期与过期判断（设备端不再两步查询）。

```jsonc
{
  "tag": { "uid": "04B2C4D5", "packId": "p2", "writeStatus": "ok",
           "writtenAt": "...", "createdAt": "..." },
  "pack": { "id": "p2", "medicineId": "m-uuid", "packIndex": 2,
            "openedAt": null, "status": "sealed", "createdAt": "...", "updatedAt": "..." },
  "medicine": { /* §1.1 */ },
  "resultStatus": "valid|expiring|expired|unknown",
  "packCount": 3
}
```
- `uid` 为空/空白 → `400 VALIDATION_FAILED`。
- 标签不存在，或标签指向的板/药已不存在 → `404 NOT_FOUND`（设备大字提示「没读到/未建档」并引导建档）。
- `expiryDate` 缺失或解析失败 → `resultStatus = unknown`，**绝不默认放行**。

### 3.5 POST /api/v1/packs — 追加板
```jsonc
{ "id": "p4", "medicineId": "m-uuid", "packIndex": 4,
  "tagUid": "04D4E6F7", "writeStatus": "ok" }
```
- 药品不存在 → `404 NOT_FOUND`；`packIndex` 在该药内已存在 → `409 PACK_INDEX_CONFLICT`。
- `tagUid` 可空（先建板、后写标签）；非空时同 §3.1 的 UID 占用规则。
- 响应：`{ "pack": {...}, "tag": {...}|null }`。

### 3.6 PATCH /api/v1/packs/{id} — 开封 / 用完
```jsonc
{ "status": "opened", "openedAt": "2026-12-16" }   // openedAt 可省略，省略时服务端取当天
```
- 仅允许 `sealed|opened|used_up`，其他值 → `400 VALIDATION_FAILED`。
- `status = opened` 且 `openedAt` 为空时，服务端填当前日期；板不存在 → `404 NOT_FOUND`。
- 响应：更新后的 `MedicinePack`。

### 3.7 POST /api/v1/tags/bind — 绑定 / 重绑
```jsonc
{ "uid": "04A1B2C3", "packId": "p2", "writeStatus": "ok" }
```
- 以 `uid` 为主键 upsert：已存在则覆盖 `packId`（重贴/写坏修复），不修改药品身份与其他板。
- `packId` 不存在 → `404 NOT_FOUND`。
- 响应：`NfcTag`。

### 3.8 POST /api/v1/recognitions
```jsonc
{ "id": "uuid", "medicineId": "uuid", "packId": "uuid", "nfcUid": "04A1B2C3",
  "recognitionMode": "nfc", "confidence": null,
  "resultStatus": "valid", "deviceId": "note14pro-01", "timestampEpoch": 1797400000 }
```
`timestampEpoch`（秒）省略时服务端取当前时间；`recognitionMode` 省略时按 `nfc` 处理。

### 3.9 GET /api/v1/recognitions — 识别记录查询（网页日志页）

按设备 / 识别通道 / 时间范围筛选，分页返回识别记录，供网页日志页按 `recognitionMode` 真实筛选（不再只能按事件语义归组）。

| 查询参数 | 必填 | 说明 |
|----------|------|------|
| `deviceId` | 否 | 设备标识，精确匹配；省略/空白 = 不限 |
| `recognitionMode` | 否 | `nfc` / `vision` / `fallback`；省略 = 不限；其他值 → `400 VALIDATION_FAILED` |
| `from` | 否 | 起始时间，**epoch 秒（含）**，与 `/device-logs` 一致 |
| `to` | 否 | 结束时间，**epoch 秒（含）**；`from > to` → `400 VALIDATION_FAILED` |
| `page` | 否 | 页码，**0 起**，默认 `0`；负数 → `400 VALIDATION_FAILED` |
| `size` | 否 | 每页条数，默认 `20`，范围 `1–200`；越界 → `400 VALIDATION_FAILED` |

响应体：`RecognitionLog` 数组（结构见 §1.4），**按 `timestamp` 倒序**（同刻按 `id` 倒序，保证翻页稳定）：
```jsonc
[ { "id": "r1", "medicineId": "m1", "packId": "p2", "nfcUid": "04B2C4D5",
    "recognitionMode": "nfc", "confidence": null,
    "resultStatus": "valid", "deviceId": "note14pro-01",
    "timestamp": "2026-12-16T07:32:16Z" } ]
```
响应头：`X-Total-Count` = 满足筛选条件的总条数（未分页），供日志页显示总数 / 判断是否还有下一页；末页之后返回空数组（`[]`）而非 404。

```bash
# 只看视觉通道、某设备近一天的记录，取第二页
curl "http://localhost:8080/api/v1/recognitions?deviceId=note14pro-01&recognitionMode=vision&from=1797300000&to=1797386400&page=1&size=20"
```

### 3.10 GET /api/v1/stats
```jsonc
{ "total": 12, "expiring": 3, "expired": 1,
  "totalPacks": 30, "remainingPacks": 24 }   // 板数统计（v3.5 新增，remainingPacks = 未用完的板）
```

### 3.11 POST /api/v1/ai/recognize?mode=label|vision
请求：`multipart/form-data`，字段 `image`（照片）或 `code`（码数据）。
响应（候选，**必须人工大字确认后**才落库）：
```jsonc
{ "fields": { "name": {"value":"阿莫西林胶囊","confidence":0.9},
              "productionDate": {"value":"2025-03","confidence":0.7},
              "expiryDate": {"value":"2027-03","confidence":0.6} },
  "source": "ai_candidate" }
```
- `mode` 缺省为 `label`（码/包装识别）；`mode=vision` 为视觉降级认药（M1）：
  - 只返回**药名/厂家/规格**候选，`source = "vision_candidate"`；
  - **不得返回** `productionDate` / `expiryDate` / `batchNo`（视觉不猜效期，§3.7.4 铁律）；
  - 本版未实现，调用返回 `501 NOT_IMPLEMENTED`。
- 服务端未配置 `DASHSCOPE_API_KEY` → `503 AI_KEY_NOT_CONFIGURED`（其余接口不受影响）。
- **AI 不作药品身份数据源**；视觉结果不参与过期判断。

## 4. 错误响应

统一结构（HTTP 状态码语义见各行）：
```jsonc
{ "code": "DUPLICATE_BATCH_NO", "message": "同批号已建档", "existingMedicineId": "m-uuid" }
```

| HTTP | code | 场景 |
|------|------|------|
| 400 | `VALIDATION_FAILED` | 必填缺失、packIndex 重复、status 非法、uid 空白、`recognitionMode` 非法、`page`/`size` 越界、`from > to` |
| 404 | `NOT_FOUND` | 药品/板/标签不存在（含 resolve 反查失败） |
| 409 | `DUPLICATE_BATCH_NO` / `DUPLICATE_TRACE_CODE` | 重复建档（附 `existingMedicineId`） |
| 409 | `UID_ALREADY_BOUND` / `PACK_INDEX_CONFLICT` | 标签被其他药占用 / 板序号冲突 |
| 501 | `NOT_IMPLEMENTED` | `mode=vision`、`/drug-lookup` 等预留能力 |
| 503 | `AI_KEY_NOT_CONFIGURED` | 未注入 `DASHSCOPE_API_KEY` |

## 5. 过期状态枚举（resultStatus）

| 值 | 含义 | 播报 |
|----|------|------|
| `valid` | >90 天 | 放心用 |
| `expiring` | 7–90 天 | 快到期，优先吃 |
| `expired` | 已过期 | 已过期，请勿服用 |
| `unknown` | 日期缺失/解析失败 | 请家人核对（绝不含糊放行） |

## 6. 兼容与迁移说明

- 旧契约的 `Medicine.nfcUid`、`GET /medicines/{id}` 两步识别（先查药再查效期）**作废**；设备端识别改为单次 `GET /resolve?uid=`。
- 旧客户端若仍上报 `nfcUid` 字段：服务端忽略该字段，不报错（迁移期容忍），但新代码不得读取。
- `POST /recognitions` 的 `nfcUid` 保留（标签 UID 是审计事实），新增 `packId` / `recognitionMode` / `confidence` 为可选。
- 新增 `GET /recognitions` 查询接口（§3.9）：网页日志页据此按 `recognitionMode` / `deviceId` / 时间范围筛选并分页；`resultStatus` 暂不作为筛选参数（需要时再扩，不预留空参数）。
