# MediTag 跨端 API 契约

# 跨端 API 契约（MVP）

> 设备侧 ↔ 后台的唯一契约来源。任何改动先改这里，再改两端代码。
> 基址：HTTPS（MVP 内网联调允许 HTTP，见 device network\_security\_config）；鉴权：设备用静态 API Token（请求头 `Authorization: Bearer <token>`，MVP 后置）。
> 全部为**实时请求**，失败即提示重试，无客户端补报队列。
> **字段命名**：后端 Jackson 与设备 kotlinx.serialization 统一使用 camelCase，本契约与之一致。

## 数据模型

### Medicine 药品

```jsonc
{
  "id": "uuid",
  "name": "阿莫西林胶囊",
  "spec": "0.25g*24粒",
  "producer": "xx制药",
  "productionDate": "2025-03",
  "expiryDate": "2027-03",
  "traceCode": "690...",
  "photoUrl": null,
  "nfcUid": "04A1...",
  "familyId": "home-01",
  "memberId": null,        // 未来 Agent：用药人
  "usageNote": null,       // 未来 Agent：剂量用法
  "source": "ai_candidate|manual|authoritative",
  "createdAt": "2026-12-16T09:00:00Z",
  "updatedAt": "2026-12-16T09:00:00Z"
}
```

### RecognitionLog 识别记录

```jsonc
{ "id": "uuid", "medicineId": "uuid", "nfcUid": "04A1...",
  "resultStatus": "valid|expiring|expired|unknown",
  "deviceId": "note14pro-01", "timestamp": "..." }
```

### DeviceLog 设备日志

```jsonc
{ "id": "uuid", "deviceId": "note14pro-01", "level": "INFO|WARN|ERROR",
  "event": "WRITE_NFC|READ_NFC|AI_RECOGNIZE|SYNC|SCAN", "message": "...", "timestamp": "..." }
```

## 接口

| 方法 | 路径 | 用途 | 调用方 |
| --- | --- | --- | --- |
| POST | `/api/v1/medicines` | 上报/新建药品 | 设备 |
| PUT | `/api/v1/medicines/{id}` | 更新药品 | 设备 |
| GET | `/api/v1/medicines/{id}` | 查详情（识别时） | 设备 |
| GET | `/api/v1/medicines?familyId=&status=` | 查询库存 | 网页 |
| POST | `/api/v1/recognitions` | 上报识别记录 | 设备 |
| POST | `/api/v1/device-logs` | 上报日志（可批量） | 设备 |
| GET | `/api/v1/device-logs?deviceId=&level=&from=&to=` | 查询日志 | 网页 |
| GET | `/api/v1/stats` | 库存/临期/过期统计 | 网页 |
| POST | `/api/v1/ai/recognize` | 云端 AI 识别代理（上传码/照片→候选字段） | 设备 |
| GET | `/api/v1/drug-lookup?code=` | 云端权威查询（未来服务器，MVP 返回 501） | 设备/网页 |

### POST /api/v1/ai/recognize

请求：`multipart/form-data`，字段 `image`（照片）或 `code`（码数据）。
响应：

```jsonc
{ "fields": { "name": {"value":"阿莫西林胶囊","confidence":0.9},
              "productionDate": {"value":"2025-03","confidence":0.7},
              "expiryDate": {"value":"2027-03","confidence":0.6} },
  "source": "ai_candidate" }
```

> AI 结果标候选，须经设备大字人工确认后才正式落库；AI 不作药品身份数据源。

## 过期状态枚举（resultStatus）

| 值 | 含义 | 播报 |
| --- | --- | --- |
| `valid` | \>90 天 | 放心用 |
| `expiring` | 7–90 天 | 快到期，优先吃 |
| `expired` | 已过期 | 已过期，请勿服用 |
| `unknown` | 日期缺失/解析失败 | 请家人核对（绝不含糊放行） |
