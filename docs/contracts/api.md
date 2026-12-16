# 跨端 API 契约（MVP · v3.5 三层模型）

> 设备侧 ↔ 后台的唯一契约来源。任何改动先改这里，再改三端代码。
> 对齐产品文档 v3.5（`docs/智能药盒_产品规划文档.md`）：§3.6 多板三层模型、§3.7 视觉上下结构（M1 预留）、§4.2 数据模型、§4.3 接口表。
> 基址：HTTPS（MVP 内网联调允许 HTTP，见 device network_security_config）；鉴权：设备用静态 API Token（请求头 `Authorization: Bearer <token>`，MVP 后置）。
> 全部为**实时请求**，失败即提示重试，无客户端补报队列。
> **字段命名**：后端 Jackson 与设备 kotlinx.serialization 统一使用 camelCase，**查询参数同样 camelCase**（`familyId`/`deviceId`/`from`/`to`；产品文档表格中的 `family_id`/`device_id` 仅为文档书写，线上以本契约为准）。
> **时间格式**：资源字段 `*At` 与 `timestamp` 为 ISO-8601 UTC 字符串；上报入参的 `timestampEpoch` 为 epoch 秒（省略取服务端当前时间）。

## 0. 相对旧契约的变更（v3.5）

- 数据模型由「单药 + `nfcUid` 一对一」改为**三层**：`Medicine`（批次）→ N `MedicinePack`（实物板）→ 1 `NfcTag`（标签）。
- `Medicine` 移除 `nfcUid`，新增 `batchNo`、`identitySource`、`needsTag`。
- `RecognitionLog` 新增 `packId`、`recognitionMode`、`confidence`；`nfcUid` 保留为识别时的标签快照。
- 新增/补齐接口：`GET /resolve?uid=`、`POST /packs`、`PATCH /packs/{id}`、`POST /tags/bind`；预留 `POST /tags/backfill`、`POST /ai/recognize?mode=vision`。
- `POST /medicines` 升级为**多板建档一次事务**（见下）。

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

## 接口总览

| 方法 | 路径 | 用途 | 调用方 |
|------|------|------|--------|
| POST | `/api/v1/medicines` | 上报/新建药品批次（含 N 板一次事务，见 §3.6.2） | 设备 |
| PUT | `/api/v1/medicines/{id}` | 更新药品批次 | 设备 |
| GET | `/api/v1/medicines/{id}` | 查药品批次详情（含其所有板/标签） | 设备/网页 |
| GET | `/api/v1/medicines?familyId=&status=` | 查询库存（按批次，附板数） | 网页 |
| POST | `/api/v1/packs` | 追加实物板（再买同批时） | 设备 |
| PATCH | `/api/v1/packs/{id}` | 标记开封/用完（板级状态） | 设备 |
| POST | `/api/v1/tags/bind` | 绑定/重绑标签 UID → packId（写坏重贴时） | 设备 |
| **GET** | **`/api/v1/resolve?uid=`** | **碰一碰核心**：UID → Pack → Medicine 详情 + 过期判断，一次返回 | 设备 |
| POST | `/api/v1/recognitions` | 上报识别记录 | 设备 |
| POST | `/api/v1/device-logs` | 上报设备日志（可批量） | 设备 |
| GET | `/api/v1/device-logs?deviceId=&level=&from=&to=` | 查询日志 | 网页 |
| GET | `/api/v1/stats` | 库存/临期/过期统计（含板数） | 网页 |
| POST | `/api/v1/ai/recognize` | **云端 AI 识别代理**：上传码数据/照片 → 返回候选字段；`mode=vision` 时为视觉降级认药（M1） | 设备 |
| GET | `/api/v1/drug-lookup?code=` | **云端权威药品查询（未来服务器）** | 设备/网页 |
| 🔮 POST | `/api/v1/tags/backfill` | **视觉建档回填标签**（M1，§3.7.5）：视觉建档的药补写并绑定一张 NFC 标签 | 设备 |

## 关键接口约定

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
    "familyId": "home-01",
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

响应：`200 MedicineDetail`（`createdAt`/`updatedAt` 由服务端生成）。

**多板建档事务语义**：

1. 服务端在一个事务内落库 **1 个 Medicine + N 个 MedicinePack + N 个 NfcTag**；任一校验或写入失败**整体回滚**，绝不出现「药建了、板没建全」。
2. 设备端失败后**整单重试**；以 `medicine.id` 为幂等键，重复上报覆盖或忽略，不重复建板/标签（同 `(medicineId, packIndex)` 覆盖，tag 按 `uid` upsert）。
3. `uid` 全局唯一（一张标签只能属于一块板）；`packIndex` 从 1 起且同一 medicine 内唯一。
4. 去重提示：`batchNo`（或 `traceCode`）命中已有批次时返回 `409`：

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
请求：`multipart/form-data`，`image`（照片）或 `code`（码数据）。

默认模式响应：

```jsonc
{ "fields": { "name": {"value":"阿莫西林胶囊","confidence":0.9},
              "productionDate": {"value":"2025-03","confidence":0.7},
              "expiryDate": {"value":"2027-03","confidence":0.6} },
  "source": "ai_candidate" }
```

视觉模式响应形态（M1 预留）：

```jsonc
{ "mode": "vision",
  "candidates": [ { "name": "阿莫西林胶囊", "confidence": 0.82 } ],
  "source": "vision_candidate" }
```

- AI 结果一律标候选，须经设备大字人工确认后才正式落库；AI 不作药品身份最终来源。
- 视觉模式只返回药名/商品名候选（1–3 个 + `confidence`），**绝不返回 `productionDate`/`expiryDate`/`batchNo`，不参与过期判断**。
- 未配置环境变量 `DASHSCOPE_API_KEY` 时返回 503；`mode=vision` 在 MVP 返回 501。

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

HTTP 状态：`400` 参数校验失败；`404` 资源/UID 不存在；`409` 业务冲突（如批号去重）；`501` 预留能力未实现；`503` AI Key 未配置/依赖不可用。设备端网络失败一律大字提示重试，不排队补报。

## 过期状态枚举（resultStatus）

| 值 | 含义 | 播报 |
|----|------|------|
| `valid` | >90 天 | 放心用 |
| `expiring` | 7–90 天 | 快到期，优先吃 |
| `expired` | 已过期 | 已过期，请勿服用 |
| `unknown` | 日期缺失/解析失败 | 请家人核对（绝不含糊放行） |

- 由服务端结构化计算（`ExpiryStatusCalculator`），设备与网页口径一致；有效期至取月末、失效期取月初。
- 视觉识别结果**绝不参与**过期判断；命中已有药时效期取云端既有记录。
