# 设备端单机模式（不依赖后台）：直连 AI + 本地档案 + 自包含 NFC 标签

> 日期：2026-12-20 · 状态：已实现（设备端） · 范围：`device/` 全部模块
> 关联：`AGENTS.md`（根级规范）· `device/AGENTS.md`（设备侧约定）· `docs/智能药盒_产品规划文档.md`（v3.5 三层模型）
> 说明：本阶段**不连接后台**（`server/` / 网页看板不参与设备端运行）。后台与云端代理代码保留在仓库中，但设备端默认装配切到单机实现。
> 2026-12-21 更新：录入采集已从「六面自动拍照」改为「360° 视频引导录制 + 抽帧识别」，识别成功后自动进入「识别结果」页（关键信息加粗、逐字段 AI 标注来源关键帧、语音播报，并支持系统 ASR + 直连大模型 + 系统 TTS 的药品知识语音问答），提示词升至 `v5`；详见 `docs/设备端_视频引导采集与识别.md`。本文件其余单机架构、NFC 与存储说明仍适用（存储已升级 v2，见 `docs/设备端_存储方案设计.md`）。
> 2026-12-21 追加：补齐「我的药箱」库存查询（全部药品 / 已过期 / 快到期 / 放心用 / 日期不明），首页三入口卡之一并直接显示过期/临期数量摘要，见 §5.1。

---

## 1. 背景与目标

原设备端强依赖后台：配对换令牌、`resolve?uid=` 反查、`/ai/recognize` 代理识别、云端 TTS。后台未就绪时设备端无法独立演示与验证。本轮把以下四项能力全部下沉到设备端本地：

| # | 能力 | 单机实现 | 不依赖后台的原因 |
|---|------|----------|------------------|
| 1 | **AI 照片/条码识别** | 设备端直接调多模态大模型（OpenAI 兼容 Chat Completions）+ 照片内 ZXing 条码解码 + 手动输入条码 | 识别请求从设备直发模型服务；条码在端侧解码，LLM 只做字段归纳 |
| 2 | **NFC 写入/读取/播报** | 标签写入**自包含药品载荷**（名称、生产日期、有效期、追溯码）；读取后本地判定过期并用系统 TTS 自动播报 | 标签内容自解释，换机/清数据后仍可读；播报走系统 TextToSpeech |
| 3 | **直连 AI 大模型** | 设备端配置 API Key / 接口地址 / 模型名，HTTPS 直连 | 无需后台代持密钥；密钥加密存储在本机 |
| 4 | **提示词优化** | 提示词升级为 `v3`：逐字段置信度、日期规范化、禁止推算、条码溯源、照片面标注、整合多面 | 设备端提示词纯 Kotlin 可单测，改动不依赖后台发版 |

**非目标（本阶段不做）**：与后台同步/迁移数据、家庭共享、多设备一致性、音频缓存/离线待报队列、后台配置中心热更新（均留给后续切回云端模式）。

---

## 2. 架构总览

依赖方向保持 Clean Architecture 不变：`app → presentation → domain ← data → app`，`domain` 仍为纯 Kotlin。

```
┌────────────────────────── app (MainActivity / SystemTtsVoiceGuide) ──────────────────────────┐
│  NFC 前台调度：写 = NfcTagWriter.writeText(载荷)；读 = 读 NDEF 文本 → RecognitionViewModel     │
└───────────────┬───────────────────────────────────────────────────────────────┬──────────────┘
                ▼                                                               ▼
     presentation (Compose + ViewModel UDF)                         speech: SystemTtsVoiceGuide
     EntryViewModel / RecognitionViewModel / AiSettingsViewModel
                │ 依赖 domain 接口
                ▼
     domain（纯 Kotlin，可单测）
     RecognizeMedicine / ReadTaggedMedicine / RegisterMedicine / BindTag
     ai: RecognitionPrompt(v3) · RecognitionResponseParser · OpenAiResponseParser
     model: MedicinePhoto / Medicine(traceCode) · config: AiSettings · nfc: NfcMedicinePayload
                ▲ 实现
                │
     data（单机实现，Hilt StandaloneModule 装配）
     DirectAiRecognitionRepository（OkHttp 直连）+ ZxingBarcodeScanner
     AiSettingsStore（EncryptedSharedPreferences）· LocalMedicineRepository + LocalMedicineStore（JSON 文件）
     NfcTagWriter（NDEF 写 + 容量检查 + 回读校验）
```

**装配**：`data/di/StandaloneModule.kt` 统一提供单机仓储、LLM OkHttpClient、条码解码器绑定。单机模式下不可达的云端/配对遗留实现（`NetworkModule`、Retrofit API、云端仓储、配对页与 `DeviceAuthRepository`）已移除以降低耦合与包体，需要切回云端时从 Git 历史恢复。

---

## 3. 直连 AI 大模型

### 3.1 配置项（设备端「AI 设置」弹窗，首页右上角齿轮进入）

| 字段 | 默认值 | 说明 |
|------|--------|------|
| `apiKey` | 空（未配置） | 必填；存 `EncryptedSharedPreferences`（Android Keystore 主密钥 AES-256-GCM），界面以密码掩码显示，不写日志、不进仓库 |
| `baseUrl` | `https://dashscope.aliyuncs.com/compatible-mode/v1` | OpenAI 兼容接口前缀；保存时规范化（`http(s)://`、去尾斜杠、禁止查询/片段）；也允许直接填完整的 `.../chat/completions` |
| `model` | `qwen4-max` | 任意支持图像输入与 `response_format=json_object` 的 OpenAI 兼容模型 |

`AiSettings.chatEndpoint()` = `baseUrl` 不以 `/chat/completions` 结尾时补 `/chat/completions`。领域层规范化规则由 `AiSettingsTest` 守门。

未配置 API Key 时：首页显示醒目提示条「还没有填写 AI 密钥，点右上角设置，填好才能拍照识别」；识别入口返回 `AiRecognitionException("请先在设置里填写 AI 密钥")` 并语音播报。

### 3.2 请求协议（OpenAI 兼容）

```
POST {endpoint}
Authorization: Bearer <apiKey>
Content-Type: application/json

{
  "model": "<model>",
  "messages": [{
    "role": "user",
    "content": [
      { "type": "image_url", "image_url": { "url": "data:image/jpeg;base64,<第1张>" } },
      ... 最多 6 张 ...,
      { "type": "text", "text": "<RecognitionPrompt v3>" }
    ]
  }],
  "temperature": 0,
  "max_tokens": 1200,
  "response_format": { "type": "json_object" }
}
```

- 超时：connect 15s / write 30s / read 60s / call 90s（`@Named("llm") OkHttpClient`）。
- 取消：使用可取消的协程挂起（`call.cancel()` 随协程取消）。
- 识别请求期间图片不落盘、不上传第三方存储，仅 base64 内联到当次请求；**用户确认入库后**，最近一次识别照片（拍照/相册）会与药品档案关联落本机私有目录（见 §5 与 `docs/设备端_存储方案设计.md`）。

### 3.3 错误语义（统一抛 `AiRecognitionException`，界面大字 + 语音提示）

| 情况 | 提示文案 |
|------|----------|
| 未配置 API Key | 请先在设置里填写 AI 密钥 |
| 接口地址非法 | AI 接口地址不正确，请到设置里检查 |
| HTTP 401/403 | AI 密钥无效，请到设置里检查 |
| HTTP 404 | AI 模型或接口地址不对，请到设置里检查 |
| HTTP 429 | 识别次数过多，请稍后重试 |
| HTTP 5xx / 其他 | 识别服务暂时不可用，请重试 |
| 连接/读超时 | 识别超时，请检查网络后重试 |
| 网络异常 | 网络异常，请检查网络后重试 |
| 响应不是合法 JSON/缺少 choices | AI 返回内容异常，请重试 |
| 解析后没有任何可用字段 | 没有识别出药品信息，请重拍清晰照片或手动填写 |

---

## 4. 提示词优化（`v3`）

实现：`domain/src/main/java/com/meditag/domain/ai/RecognitionPrompt.kt`（纯 Kotlin，`VERSION = "v3"`，单测锁定关键约束）。

相对后台 `v2` 的改动：

| 优化点 | v2（后台） | v3（设备端） |
|--------|-----------|--------------|
| 置信度粒度 | 全局单一 `confidence` | **逐字段** `{value, confidence}`，低置信字段由 `RecognizeMedicine` 单独丢弃（阈值 0.5） |
| 照片顺序 | 只说「最多 6 面」 | 按实际采集面标注「第 N 张：正面/背面/…」，缺面自动跳过 |
| 日期规则 | 只要求 `YYYY-MM` | 明确 `有效期至/失效日期→expiryDate`、`生产日期→productionDate`；兼容 `YYYY-MM-DD` 并规范化为 `YYYY-MM`；**禁止用生产日期 + 有效期月数推算**；相对年份参考 `今天是 YYYY-MM-DD` |
| 名称规则 | 「药品名称」 | 只取包装上的**通用名**（去规格/厂家/批准文号），不按常识补全 |
| 追溯码 | 与其它字段混在一起 | 只取条形码/追溯码/GS1 中可读串，明确不得用批准文号/批号冒充 |
| 清晰度校准 | 「模糊时 ≤0.5」 | 区分整体模糊（全部 ≤0.3）与局部清晰（清晰印刷 ≥0.8、推断 ≤0.5） |
| 条码模式 | 仅作为提示词附加文本 | 无照片时追加「仅凭包装码判断」子句：不确定必须 null/0，`traceCode` 原样回填 |
| 输出稳定性 | JSON 对象 | 保持 `response_format=json_object`，解析端再去 Markdown 代码围栏并做白名单校验 |

**响应解析（`RecognitionResponseParser`）**：容忍模型不守 schema 的常见情况但仍保证安全——
- 支持 `{"name":{"value":"...","confidence":0.9}, ...}`；字段写成纯字符串时按 `confidence=0` 处理（等于不预填）；
- 置信度非 `[0,1]` 数值视为 0（不做百分比换算，避免把 95 当 100%）；
- 日期兼容 `2027-03`、`2027/3`、`2027年3月`、`2027-03-15` → 统一 `YYYY-MM`；非法日期/非法月份整字段丢弃；
- 文本超长、traceCode 超长整字段丢弃；
- 全空结果由仓储抛「没有识别出药品信息…」。

**端侧条码协同**：上传照片时先在本机用 ZXing 从各张照片解码一维/二维码（CODE_128、EAN-13/8、UPC-A、QR、DataMatrix、CODE_39、ITF），把命中的码作为「可信包装码数据」附在提示词里；识别结果若模型未给出 `traceCode`，用端侧解码值补全（优先端侧精确值）。

**条码识别入口**：录入页「扫码」→ 拍照取码或手动输入包装码 → `LookupDrugByCode`（端侧解析 GS1 码内日期 + 实时查药品信息/说明书要点 → 候选预填 + 说明书面板）。
> 2026-12-21 修订：早期实现把纯码文本交给「字段抽取」提示词，码里不含药名，模型按规则只能返回全空，界面却播「信息已经填好」。
> 现改为「码内确定性字段 + 药品信息查询」一条链路；查不出药名时明确提示补填/拍照识别，不再假报成功。详见 `docs/设备端_扫码预填·补光灯·药品说明书查询.md`。

---

## 5. 本地药品档案与识别照片（替代后台入库与 resolve）

> 完整存储方案（三层模型、目录、新 schema、写入事务、容量策略、服务端预留）见 `docs/设备端_存储方案设计.md`。

- **三层模型（一药多板）**：
  - `Drug` 药组：药名、规格、厂家；同名 + 同规格 + 同厂家归入同一药组；
  - `Pack` 批次（一盒）：生产日期、有效期、追溯码、来源、创建时间、入库照片、内嵌 `boards[]`；
  - `Board` 药板：`id`、`index`（1 起连续）、`nfcUid`（可空）；一板一个 NFC 标签槽位。
- 索引：`filesDir/meditag/medicines.json`（临时文件写入后原子重命名，`Mutex` 串行化读写），新 schema `version=1`：
  - `drugs[]`：`id / name / spec / producer`；
  - `packs[]`：`id / drugId / productionDate / expiryDate / traceCode / source / createdAtEpochMs / photos[] / boards[]`；
  - 旧格式（`records[]`）读取时按空档案处理，不做迁移（APP 尚未上线）。
- 照片：`filesDir/meditag/media/medicines/<packId>/<face>_<photoId>.jpg`（按 `pack.id` 分目录），与 `packs[].photos[]` 元数据关联；只存确认入库时关联的最近一次识别照片，AI 请求期间的临时图仍不落盘。
- 仓储实现 `MedicineRepository`：
  - `loadLibrary()` → 读取全部药组与批次；
  - `registerPack(input, photos)` → 同药组自动并入为新的一盒，否则新建药组；写照片与索引并回滚失败；
  - `updatePack(drug, pack)` / `deletePack(packId)` → 修改药组+批次字段 / 删除一盒（清照片目录、清药板标签绑定，药组无盒时一并删除）；
  - `setBoardCount(packId, count)` → 写标签前按板数生成/裁剪药板槽位（已贴标签的板不可被裁掉）；
  - `bindBoardTag(packId, boardId, uid)` → 把标签 UID 绑到指定药板；同一 UID 全局只属于一块板，重写替换旧 UID；
  - `resolveByTagUid(uid)` → 按 UID 定位 药板 → 批次 → 药组，未找到返回 null。
- 读写失败统一抛 `MedicineRepositoryException("本机保存失败，请检查存储空间后重试")` 等可读文案；校验错误保留可读原因。
- 领域规则不变：AI 候选**只预填不落库**，必须点「确认入库」；`ConfirmCandidate` 同时保留 `traceCode`。
- 录入查重：只对「相同追溯码」提示可能重复扫同一盒，确认后才强制再新增一盒；同名同效期允许，直接并入同药组作为新的一盒。
- 3D 药盒效果图展示已于 2026-12-21 移除（见 `docs/设备端_拍照扫码自动对焦与3D效果图.md` 顶部说明）；识别照片保留用于入库关联存储。

### 5.1 药箱库存查询（「我的药箱」）

- **入口**：首页三张入口卡之一「我的药箱」，卡片副标题直接显示摘要——有过期/临期时优先提示「过期 X · 快到期 Y」，无风险时显示「共 N 种，都在有效期」；返回首页或进入药箱时重新读取本地档案，录入/绑定标签后摘要即时更新。
- **领域用例** `QueryMedicineInventory`：`repository.loadLibrary()` → 每盒统一用 `CalculateExpiryStatus` 判定 `EXPIRED/EXPIRING/VALID/UNKNOWN`（解析失败 `UNKNOWN`，绝不放行）→ 按药组聚合，组内按「已过期 → 快到期（有效期升序）→ 放心用 → 日期不明」排序 → 药组状态取组内最紧急一盒的状态，组间同样按紧急程度排序 → 汇总 `InventorySummary(total/expired/expiring/valid/unknown)`，**按药组计数**。
- **列表卡片**：按药组展示，显示药名、规格/厂家、「×N 盒」与「最紧急效期」+ 状态徽章。
- **详情**：列出该药组下每个批次（盒）的日期/追溯码/状态与「已贴 X/Y 板」；每块药板可单独「补写标签 / 重写标签」；删除某盒会清除该盒药板绑定与照片，药组无盒时一并消失。写标签前未生成药板时可填写板数（默认 1 板）生成槽位。
- **仓储**：`LocalMedicineRepository` 读 `LocalMedicineStore.loadLibrary()`（失败包装为 `MedicineRepositoryException("药箱读取失败，请重试")`）。
- **页面** `InventoryScreen` + `InventoryViewModel`：
  - 顶部过期红色告警条 / 临期橙色告警条；
  - 状态筛选胶囊（全部 / 已过期 / 快到期 / 放心用 / 日期不明）均带药组数量，64dp 高满足适老化触控；
  - 搜索支持药名、规格、厂家或任一盒追溯码；空态引导「去录入药品」，读取失败提供「重新读取」。
- **单测**：`QueryMedicineInventoryTest`（药组聚合/组内排序/最紧急效期/汇总/筛选/空档案/异常透传）、`LocalMedicineRepositoryTest`（读取与损坏索引包装）、`InventoryViewModelTest`（分组加载、筛选不重读盘、详情多板操作、删批次、失败恢复）。

---

## 6. NFC 标签：写入 / 读取 / 播报

### 6.1 标签载荷（自包含，`NfcMedicinePayload`）

NDEF 文本记录，UTF-8 紧凑 JSON（**只保留最新协议，不再兼容旧版解码或纯 UID 标签**）：

```json
{"v":1,"n":"阿托伐他汀钙片","s":"20mg","m":"辉瑞制药","p":"2025-03","e":"2027-03","t":"6901234567890","b":"1/3"}
```

| 键 | 含义 | 约束 |
|----|------|------|
| `v` | 版本号 | 恒为 1；不为 1 视为非 MediTag 标签 |
| `n` | 药品名称 | 必填，≤120 字符 |
| `s` | 规格 | 可选，≤80 字符 |
| `m` | 生产厂家 | 可选，≤80 字符（容量不足时优先省略） |
| `p` | 生产日期 | 可选，`YYYY-MM`/`YYYY-MM-DD` |
| `e` | 有效期至 | 可选，`YYYY-MM`/`YYYY-MM-DD` |
| `t` | 追溯码/条码 | 可选，≤64 字符 |
| `b` | 药板号 | 可选，`当前板/总板数`，如 `1/3`（容量不足时优先省略） |

- **每板写完整信息**：同一盒每块药板的标签都写完整药品信息 + 板号；药盒丢失或换机/清档案后，碰任意一板仍能准确展示与播报。
- **解码**：只认 `v=1` 且字段合法的载荷；空标签、其它 NDEF 文本、旧版载荷、解析失败统一提示「这不是 MediTag 药品标签」，不做 UID 反查兜底。
- **容量降级**：写入前按实际 NDEF 消息字节数对比 `Ndef.maxSize`，超限时按顺序降级：完整载荷 → 省略 `m` → 省略 `m` 和 `b`；`n/s/p/e/t` 始终保留；仍放不下提示「标签容量不够，请换大容量标签（NTAG215/216）」。推荐 NTAG215（约 492 字节）/ NTAG216。

### 6.2 写入（录入页与药箱详情）

1. 确认入库后进入「已保存」卡：填写药板数量（默认 1 板，上限 20 板），点「写入标签」→ `EntryViewModel.startTagWrite()` 先按板数生成药板槽位，再进入等待写标签状态；
2. 下一次 NFC 前台调度触发 `MainActivity.writeTagAndBind`：`EntryViewModel.buildTagPayload()` 生成含 `boardLabel`（如 `1/3`）的 `NfcMedicinePayload` → `NfcTagWriter.writePayload(tag, payload)` 按容量选择版本写入并立即回读校验；不支持 NDEF / 只读 / 容量不足 / 写入异常 / 回读不一致 → `NfcWriteOutcome.Failed(原因)`；
3. 写入成功 → `EntryViewModel.onTagWritten(uid, true)` → `BindTag(uid, packId, boardId)` 绑定该板 → 自动推进到下一块未贴板并继续等待碰下一张标签（提示「第 1 板写入成功…再把第 2 板标签靠近手机」）；全部写完提示「全部 N 板标签写入成功」；中途可点「暂停写标签」，未写药板可在药箱详情里补写；
4. 写入失败 → 大字显示具体原因（容量/只读/回读失败/缺药品信息）；
5. 药箱详情支持对单块药板「补写标签 / 重写标签」，重写时替换该板旧 UID，同一 UID 全局只属于一块板。

### 6.3 读取与播报（碰一碰）

1. 非写标签状态下碰标签：`MainActivity.readTagAndRecognize` 读取 NDEF 首条文本与标签硬件 UID；
2. `RecognitionViewModel.loadByTagContent(raw, tagUid)` → `ReadTaggedMedicine`：
   - 解码 `NfcMedicinePayload` 成功 → 先按载荷展示药名、规格、厂家、有效期、追溯码与板号（如「第 1/3 板」）；解码失败提示「这不是 MediTag 药品标签」，不再按 UID 反查；
   - 用标签 UID 在本地档案 `resolveByTagUid` 定位 药板 → 批次 → 药组：展示同药其他盒数与总板数/已贴板数；若本机档案字段（药名/规格/厂家/日期/追溯码/板号）与标签载荷不一致，提示「本机档案和这张标签内容不一致，建议重新写入标签」；本机无记录时仅按标签内容展示并提示未找到本机档案；
3. `CalculateExpiryStatus` 按统一口径算 `VALID/EXPIRING/EXPIRED/UNKNOWN`（解析失败绝不放行）；
4. 零点击自动播报：`BuildMedicineAnnouncement` 生成口语化文案（药名 + 有效期 + 能不能吃），交 `VoiceGuide`（系统 `TextToSpeech`）朗读；「再听一遍」直接重念同一句（不再合成音频、不联网）；离开页面停止朗读。

> 后台 `SpeechRepository` / 云端 TTS 不再被识别播报使用；`VoiceGuide.speak` 新增 `onDone` 回调，用于把「正在为您朗读…」状态在朗读结束后收起。取景引导仍优先播 `app/src/main/assets/voice` 预渲染片段（`AssetVoiceGuide`），未收录的动态播报文案（含碰一碰播报）回退系统 TTS（`SystemTtsVoiceGuide`），两者都会回调 `onDone`。

---

## 7. 文件清单（本轮新增/修改）

| 模块 | 文件 | 变更 |
|------|------|------|
| domain | `model/MedicinePhoto.kt` | 新增：照片 + 所属面 |
| domain | `model/Medicine.kt` | 增加 `traceCode` |
| domain | `ai/RecognitionPrompt.kt` | 新增：提示词 v3 |
| domain | `ai/RecognitionResponseParser.kt` | 新增：逐字段解析与日期规范化 |
| domain | `ai/OpenAiResponseParser.kt` | 新增：提取 `choices[0].message.content` |
| domain | `config/AiSettings.kt` + `repository/AiSettingsRepository.kt` | 新增：AI 配置模型与仓储端口 |
| domain | `nfc/NfcMedicinePayload.kt` | 新增：标签载荷编解码 |
| domain | `usecase/ReadTaggedMedicine.kt` | 新增：碰一碰读取用例（载荷优先、UID 反查兜底） |
| domain | `usecase/RecognizeMedicine.kt` / `usecase/ConfirmCandidate.kt` / `repository/AiRecognitionRepository.kt` | 传入 `MedicinePhoto`、保留 `traceCode` |
| data | `ai/OpenAiCompatibleChatClient.kt` / `repository/DirectAiRecognitionRepository.kt` | 新增：直连 LLM 识别 |
| data | `scan/BarcodeScanner.kt` / `scan/ZxingBarcodeScanner.kt` | 改为照片解码接口并实现 |
| data | `ai/AiSettingsStore.kt` | 新增：加密配置存储 |
| data | `local/LocalMedicineStore.kt` / `repository/LocalMedicineRepository.kt` | 新增：本地档案 |
| data | `nfc/NfcTagWriter.kt` | 通用 NDEF 文本写入 + 容量检查 + 结果语义 |
| data | `di/StandaloneModule.kt` | 单机装配（云端/配对遗留代码已移除） |
| presentation | `RecognitionViewModel.kt` / `RecognitionScreen.kt` | 本地读取 + 系统 TTS；入参改为标签原文 |
| presentation | `EntryViewModel.kt` / `EntryScreen.kt` | 条码识别入口、标签载荷、写入失败原因；去配对态 |
| presentation | `AiSettingsViewModel.kt` / `AiSettingsDialog.kt` / `BarcodeInputDialog.kt` | 新增：AI 设置与条码输入弹窗 |
| presentation | `HomeScreen.kt` / `speech/VoiceGuide.kt` | 设置入口与未配置提示；`speak` 增加 `onDone` |
| app | `MainActivity.kt` / `speech/SystemTtsVoiceGuide.kt` / `di/UseCaseModule.kt` | 去掉配对页，默认 HOME；NFC 写载荷；TTS 完成回调；用例装配 |

---

## 8. 验证

| 范围 | 方式 | 结果 |
|------|------|------|
| domain 单测 | `device ./gradlew :domain:test` | 105 tests / 0 failures：提示词 v3、响应解析（逐字段/日期/容错）、OpenAI 响应信封、AI 配置规范化、NFC 载荷编解码、`ReadTaggedMedicine`、AI 识别用例 |
| presentation 单测 | `device ./gradlew :presentation:testDebugUnitTest` | 49 tests / 0 failures：识别播报（8）、录入页单机流程（10：条码识别/标签载荷/写入失败原因/面标注上传）、AI 设置校验（7）、既有取景状态机（18）、语音文案（4）、适老化尺寸（2） |
| 构建 | `device ./gradlew :app:assembleDebug` | BUILD SUCCESSFUL（`app/build/outputs/apk/debug/app-debug.apk`，含 Hilt 依赖图校验） |
| 规范 | `./gradlew ktlintCheck` | 仓库未引入 ktlint 插件（无可执行任务），本次以编译 + 单测为准 |

**真机验收清单（需用户执行）**：设置页填入可用 API Key → 录入页拍 6 面/单面 → 候选预填且低置信不预填 → 确认入库 → 写入 NTAG215 标签 → 碰一碰播报药名与有效期状态 → 「再听一遍」。

**已知限制**：
- 标签容量受 NDEF 大小限制，长药名在 NTAG213 上会提示容量不足；
- 条码模式识别效果取决于模型对编码的知识，识别不出时需手动填写（候选不自动落库，老人可改）；
- 不连后台时后台看板无数据；切回云端模式需从 Git 历史恢复设备端云端仓储与配对实现，并调整 `StandaloneModule` 绑定。

---

## 9. 核心场景补齐（2026-12-21）

| 场景 | 已实现能力 |
|------|-----------|
| 药箱管理闭环 | 库存页按药组卡片「×N 盒 + 最紧急效期」展示，支持药名/规格/厂家/追溯码搜索；详情列每个批次（盒）及「已贴 X/Y 板」：展示入库照片、编辑药组与批次字段（`MedicineFormValidator` 校验药名与日期）、二次确认删除某盒（清照片与药板绑定）、单板补写/重写 NFC 标签 |
| 一药多板 | 写标签前填写药板数量（默认 1）生成槽位；连续写第 1 板 → 回读校验 → 绑定 → 自动推进下一板，中途可暂停，未写板详情可补写；同一 UID 全局只属一板，重写替换旧 UID；每板标签写完整药品信息 + 板号，药盒丢失仍可识别 |
| 重复录入防护 | 入库前只对「相同追溯码」提示可能重复扫同一盒，再点「仍然新增一盒」才强制入库；同名同效期直接并入同药组作为新的一盒 |
| 碰一碰识别页 | 按新版载荷展示（药名/规格/厂家/效期/追溯码/板号），按 UID 定位本地 板→Pack→Drug，显示同药其他盒/板数，本地档案与标签不一致时提示重写；后台预取说明书要点、说明书全屏面板与语音问答（与录入结果页共用 `QaController` + `HealthQaAssistantCard`） |
| 主动提醒 | `reminder/ExpiryReminder.kt`：每天 9 点 AlarmManager 检查本地药箱，有已过期/快到期药品时发本地通知（按药组计数，点开直达药箱）；Android 13+ 申请通知权限；开机重建闹钟 |
| 成本与稳定性 | `LocalInstructionCache` 按追溯码优先/药名兜底缓存说明书 30 天，离线可读、减少重复模型请求；入库与编辑日期格式即时校验 |
| 共享组件 | `HealthQaAssistantCard`、`HealthInstructionSections`、`HealthOverlayPanel` 等复用，避免页面重复实现 |

**仍待后续**：数据导出/导入（换机迁移）、ASR 系统语音兜底。
