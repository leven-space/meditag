# MediTag 开发推进计划

# MediTag 开发推进计划（plan.md）

> - 生成：2026-12-16 · 方法论：**superpowers**（7 阶段工作流）
> - 依据：`docs/智能药盒_产品规划文档.md` **v3.5**（已定稿 design）+ 当前代码基线（本地 `master`，8 commits）
> - 用途：**后续持续推进开发的唯一执行依据**；每轮对话按本计划认领任务、勾选进度
> - 约束：遵循根级 `AGENTS.md`（云端优先、契约单一来源、先本地提交不 push、补单测）

---

## 0. 本计划在 superpowers 流程中的位置

| 阶段 | 产物 | 本项目状态 |
| --- | --- | --- |
| 1 Brainstorming | `design.md` | ✅ **已定稿** = 产品规划文档 v3.5（用户多轮评审确认） |
| 2 Design Validation | 设计核验结论 | ✅ **本轮完成** = 本文 §1 差距分析 |
| 3 Implementation Planning | `plan.md` | ✅ **本文件**（核心交付） |
| 4 TDD | 测试先行 | ⏳ 后续每任务执行（见 §2 执行规约） |
| 5 Subagent-Driven Dev | 并行/串行执行 | ⏳ 逐任务推进，人工检查点在每个 Phase 末 |
| 6 Code Review | `review.md` | ⏳ 每 Phase 结束按 Critical/Major/Minor 审查 |
| 7 Finishing | `final_report.md` | ⏳ Phase 7 收尾 |

> **适配说明**：superpowers 建议 plan 含「完整代码」，但本项目是**多轮持续推进**，代码会随 TDD 演进；计划内锁定**精确文件、契约、验收命令**，具体代码在任务进入 Red-Green 时产出，避免计划与实现漂移（符合 DRY / YAGNI）。任务粒度设为「一轮对话可完成、有明确验收」，而非 2–5 分钟。

---

## 1. 基线与差距分析（Design Validation 结论）

### 1.1 已完成基线（不要重做）

| 项 | 证据 |
| --- | --- |
| P0-0 仓库规范 + monorepo 骨架 | `AGENTS.md` + 3 份嵌套规范 + `.gitignore` + `docs/contracts/` |
| 三端骨架 + Clean 分层 + Hilt DI | `device/{domain,data,presentation,app}`、`server`、`web` |
| 过期判断两端单测 | `ExpiryStatusCalculatorTest`(5) + `CalculateExpiryStatusTest`(4) + `expiry.test.ts`(4) |
| D1–D4 | Repository/DI、识别端 UseCase、录入页 UI、NFC 回读校验，domain 累计 **14 测试全绿** |
| 后台 CRUD + 网页看板/日志 | `server` 3 实体/5 Controller；`web` 库存看板 + 日志时间线 |
| 交互原型（已定稿交互范式） | `prototype/device-prototype.html`：认药流 + 一碰两自动分流 |

**测试基线**：server 6 ✅ ｜ web 4 ✅ ｜ device-domain 14 ✅ ｜ device app ⏸（无 SDK）

### 1.2 核心差距矩阵（Design vs Code）

> **头号问题**：产品文档 v3.5 已把数据模型改为「批次 / 实物板 / 标签」**三层**，但**三端代码 + 契约文档仍是「单药 + **`nfcUid`** 一对一」老模型**。这不是加字段，是全链路重构，且 `docs/contracts/api.md` 已发生**契约漂移**（违反 AGENTS.md「契约单一来源」）。

| # | 差距 | 文档依据 | 代码现状 | 严重度 |
| --- | --- | --- | --- | --- |
| **G1** | 契约文档漂移 | v3.5 §4.2/§4.3 | `api.md` 仍为 `nfcUid` 一对一，缺 resolve/packs/tags 接口 | 🔴 阻断（必须先修） |
| **G2** | 后台数据模型三层化 | §3.6.1 / §4.2 | `Medicine.java` 单实体带 `nfcUid`；无 Pack/Tag 实体 | 🔴 高 |
| **G3** | 识别核心链路 | §4.3 `/resolve?uid=` | 设备 `getMedicine(id)` + `GetMedicineForRecognition(medicineId)` | 🔴 高 |
| **G4** | 多板建档 | §3.6.2 / §5.1b | 无「选板数 / 逐板写 / 事务上报 / 抽检」 | 🔴 高 |
| **G5** | 云端 AI 识别代理（P0 核心） | §4.6 | `AiRecognitionService` 占位 503/501 | 🔴 高 |
| **G6** | M1 预留字段 | §3.7.6 / §8.1 | 无 `identitySource`/`needsTag`/`recognitionMode`/`confidence` | 🟠 中（M0 须留位） |
| **G7** | 一碰两自动分流 | 原型 v2 | `MainActivity` 仍是「首页双入口」选择题 | 🟠 中（用户已定：后面同步） |
| **G8** | 录入采集与 AI 候选 | §3.2 | `BarcodeScanner.kt` 7 行骨架；`applyCandidate` 有桩未接 | 🟠 中 |
| **G9** | 网页对齐三层 | §4.4 / DoD「共 N 板」 | `types/index.ts` 老模型，看板无板数/批次 | 🟠 中 |
| **G10** | 工程化 | §4.3 鉴权 / DoD | 无 API Token 拦截器；Android 模块未编译；未端到端联调 | 🟡 中低 |

**已完成无需动**：过期口径统一 `valid/expiring/expired/unknown`、云端优先无补报队列、AI Key 仅环境变量、UDF 不可变 State、适老化常量 `ElderlyTheme`。

### 1.3 验证能力边界（诚实声明）

| 能验证（沙箱） | 不能验证（需外部条件） |
| --- | --- |
| `server ./gradlew test` | `:app:assembleDebug`（无 Android SDK → MacBook M4） |
| `web pnpm build && pnpm test` | 真机 NFC 碰一碰（需 Redmi Note 14 Pro） |
| `device ./gradlew :domain:test` | 百炼真实调用（需 `DASHSCOPE_API_KEY`） |
| `curl` 模拟设备端到端 | GitHub push（**当前 OAuth 401 失效**） |

---

## 2. 执行规约（每轮推进必须遵守）

1. **契约先行**：任何接口/字段变更，**先改 **`docs/contracts/api.md`**，再改三端代码**（AGENTS.md 铁律）。
2. **TDD**：每任务先写失败测试（Red）→ 最小实现（Green）→ 重构；关键逻辑（resolve 反查、多板事务、日期解析、AI 候选确认）**必须有单测**，不放宽断言求过。
3. **分层不越界**：domain 纯 Kotlin 不依赖 Android/Hilt；Hilt 装配仅在 `app/di`；Controller 只做入参出参，逻辑在 Service。
4. **云端优先**：不引入离线全量缓存、待报表、断网补报；失败一律大字提示重试。
5. **视觉红线**：`vision_candidate` 绝不做过期判断、不产出效期/批次；认不准就明说（§3.7.4）。
6. **适老化**：字号 ≥24sp、按钮 ≥64dp，尺寸走 `ElderlyTheme` 常量，禁魔法数字。
7. **小步提交**：每个 Phase 一个 `[子项目]` 语义化 commit；**先本地提交，push/PR 单独确认**；提交前扫敏感信息、确认生成物未被跟踪。
8. **证据优于声明**：只认命令行实测结果（测试全绿 / build 成功 / curl 响应），不认「应该可以」。
9. **阻塞即上报**：无 SDK、AI Key 缺失、GitHub 授权失效、真机不在手，立即说明，不虚假声称成功。
10. **每 Phase 末检查点**：跑全量测试 → Code Review（Critical 必修）→ 更新本文 §5 进度 → 本地提交。

---

## 3. 分阶段任务清单

> 顺序原则：**契约 → 后台 → 领域 → 数据层 → UI → AI → 网页 → 联调**。理由：后台三层模型与 resolve 接口是设备侧与网页的共同依赖，先落地才能让两端并行。

### Phase 0 · 契约对齐（Design Validation 收尾）🔴 最先

- [ ] **T0.1** 重写 `docs/contracts/api.md` 到 v3.5 三层模型：`Medicine`（含 `batchNo`/`identitySource`/`needsTag`）、`MedicinePack`、`NfcTag`、`RecognitionLog`（含 `packId`/`recognitionMode`/`confidence`）；接口表补齐 `GET /resolve?uid=`、`POST /packs`、`PATCH /packs/{id}`、`POST /tags/bind`、`POST /tags/backfill`(🔮)、`ai/recognize?mode=vision`(🔮)；移除 `nfcUid` 字段。
- [ ] **T0.2** 在契约中写明**多板建档事务语义**（一次 POST 携带 1 Medicine + N Pack + N UID，失败整体回滚）与 **camelCase** 命名不变。
- [ ] **T0.3** 更新 `docs/骨架搭建说明.md` 待办状态，标注本计划为推进依据。

**验收**：`git diff` 仅文档；契约接口表与产品文档 §4.3 逐行一致；无 `nfcUid` 残留。

---

### Phase 1 · 后台三层模型与核心接口（server）🔴 最大重构

- [ ] **T1.1** 新增 `domain/MedicinePack.java`、`domain/NfcTag.java` + 对应 `repository/`；`MedicinePack` 含 `medicineId`/`packIndex`/`openedAt`/`status`，`NfcTag` 以 `uid` 为主键含 `packId`/`writeStatus`。
- [ ] **T1.2** 改造 `domain/Medicine.java`：加 `batchNo`、`identitySource`、`needsTag`；**移除 **`nfcUid`；`RecognitionLog.java` 加 `packId`/`recognitionMode`/`confidence`。同步 `dto/MedicineRequest.java`（Jakarta Validation）。
- [ ] **T1.3** 新增 `service/ResolveService.java` + `controller/ResolveController.java`：`GET /api/v1/resolve?uid=` → `NfcTag → MedicinePack → Medicine` + `ExpiryStatusCalculator` 过期判断，一次返回；未找到 404。
- [ ] **T1.4** 改造 `MedicineService.upsert` 为**多板事务**：`@Transactional` 下落 1 Medicine + N Pack + N Tag；批号/追溯码去重提示；失败整体回滚。
- [ ] **T1.5** 新增 `PackController`（`POST /packs` 追加板、`PATCH /packs/{id}` 开封/用完）与 `TagController`（`POST /tags/bind` 重绑）；`StatsController` 增加板数统计。
- [ ] **T1.6** 补单测（TDD）：`ResolveServiceTest`（三层反查各分支/404）、`MedicineServiceTest`（多板事务成功与回滚、批号去重）、`ExpiryStatusCalculatorTest` 回归。

**验收**：`./gradlew test` 全绿且测试数递增；`/swagger-ui.html` 可见新接口；OpenAPI 与 `api.md` 一致。

---

### Phase 2 · 设备侧领域层三层化（domain，纯 JVM 可验）

- [ ] **T2.1** `domain/model/` 新增 `MedicinePack.kt`、`NfcTag.kt`；`Medicine.kt` 移除 `nfcUid`、加 `batchNo`/`identitySource`/`needsTag`；`RecognitionResult` 扩展 `packIndex`/`recognitionMode`。
- [ ] **T2.2** `repository/MedicineRepository.kt` 改为 `resolveByUid(uid): RecognitionResult?`、`registerBatch(medicine, packs, tags)`；保留 `MedicineRepositoryException` 语义。
- [ ] **T2.3** 新增 `usecase/ResolveByUid.kt`（取代 `GetMedicineForRecognition` 的按 ID 查询，云端反查 + 过期口径）；新增 `usecase/RegisterMedicineBatch.kt`（编排 `ConfirmCandidate` + 一次事务上报）。
- [ ] **T2.4** 新增 `usecase/WritePackTags.kt`（纯逻辑：给定 N 板生成逐板写入步骤与校验规则，不碰 Android API）。
- [ ] **T2.5** 补/改单测（TDD）：`ResolveByUidTest`、`RegisterMedicineBatchTest`、`WritePackTagsTest`；迁移 `GetMedicineForRecognitionTest` 与 `RegisterMedicineTest` 到新语义。

**验收**：`./gradlew :domain:test` 全绿（\>14 项）；domain 模块仍不依赖 Android/框架（静态核查 import）。

---

### Phase 3 · 设备侧数据/网络层接线（data）

- [ ] **T3.1** `remote/MeditagApi.kt`：DTO 对齐新契约（`MedicineDto`/`PackDto`/`TagDto`/`ResolveResponse`），接口改 `resolve(uid)`、`registerBatch(...)`、`reportRecognition(...)`；删除 `getMedicine(id)`。
- [ ] **T3.2** `repository/MedicineRepositoryImpl.kt` 实现 `resolveByUid`/`registerBatch`，用 `HttpException` 区分 404 与网络失败；`di/NetworkModule.kt` 补新依赖。
- [ ] **T3.3** `nfc/NfcTagWriter.kt`：**改写内容由 **`medicineId`** 改为标签自身 **`uid`（§4.2 铁律：标签只写 UID，服务端反查），保留 `write()` 回读校验；`buildIdRecord` 更名语义化。
- [ ] **T3.4** `scan/BarcodeScanner.kt` 从 7 行骨架补为可采集（zxing-android-embedded / CameraX 取码数据），输出供 AI 候选。
- [ ] **T3.5** 新增 OkHttp `Interceptor` 注入静态 API Token（请求头 `Authorization: Bearer`），Token 走 BuildConfig/环境变量，不硬编码。

**验收**：`domain:test` 不破；静态核查所有 Retrofit 路径与 `api.md` 一致；无敏感信息硬编码。

---

### Phase 4 · 设备侧 UI 与认药流（presentation + app）

> 依原型 v2 固化交互范式（用户已确认「同步到 Kotlin 代码后面再说」→ 本 Phase 执行）。

- [ ] **T4.1** `app/MainActivity.kt` 重构为**认药流**：默认「待碰页」全屏提示「把药贴上来」，取消首页「录入/识别」选择题；建档降为角落备用入口；NFC 前台调度 `handleIntent` 保留并改为 `resolveByUid(uid)`。
- [ ] **T4.2** 实现**一碰两自动分流**：读到已建档 UID → 播报流程；读到空白/裸标签 → 自动进入建档流程（拍照 → AI 候选 → 大字确认 → 写标签 → 碰一下验证）。状态机落 `RecognitionViewModel`/`EntryViewModel`。
- [ ] **T4.3** 录入流程多板化（§3.6.2）：采集一次 → 大按钮选板数 N → 逐板「贴+碰」写 N 个 UID（各自回读）→ 一次事务上报 → 抽检；`EntryScreen.kt` 增加板数选择与「第 N 板」大字引导。
- [ ] **T4.4** `applyCandidate` 接真实 `/ai/recognize` 候选；候选字段带 `confidence`，**必须人工大字确认**（AI 不作身份数据源）。
- [ ] **T4.5** 适老化加载/失败态完善（大字「正在识别，请稍候」/「网络异常，请重试」+ 大重试按钮）；可选 TTS 朗读走 `ElderlyTheme` 常量，无魔法数字。
- [ ] **T4.6** 新增 `docs/交互规范.md`，把原型认药流固化为设备侧 Compose 实现规范（文档先行）。

**验收**：MacBook `./gradlew :app:assembleDebug` 编译通过（沙箱无 SDK，此步必须如实上报由用户执行）；交互与原型逐屏核对一致。

---

### Phase 5 · 云端 AI 识别代理（P0 核心）

- [ ] **T5.1** `service/AiRecognitionService.java` 接百炼 Qwen-VL/OCR 真实调用：构造 multipart、注入 `${meditag.ai.api-key}`、解析 JSON；无 Key 仍返回 503。
- [ ] **T5.2** 返回结构严格为 `fields{field:{value,confidence}}` + `source=ai_candidate`；**不产出身份断言**，设备侧确认后才落库。
- [ ] **T5.3** 单测（TDD，mock HTTP）：正常候选、低置信度、模型报错降级；Key 不进日志/响应。

**验收**：`./gradlew test` 全绿；有 Key 时 `POST /ai/recognize` 返回候选字段；无 Key 时 503 且不影响其余接口。

---

### Phase 6 · 网页对齐三层（web）

- [ ] **T6.1** `src/types/index.ts` 补 `MedicinePack`/`NfcTag`/`batchNo`/`needsTag`/`identitySource`/`recognitionMode`；移除 `nfcUid`。
- [ ] **T6.2** `pages/InventoryDashboard.tsx`：按**批次**展示并附「共 N 板」，临期/过期高亮置顶不变；标 `needsTag` 的药提示「待补标签」。
- [ ] **T6.3** `pages/DeviceLogTimeline.tsx` 支持 `recognitionMode` 着色/筛选（nfc / vision / fallback）。
- [ ] **T6.4** `src/api/client.ts` 查询参数统一 camelCase（现为 `family_id`/`device_id`，与契约 camelCase 不一致，**顺手修**）；补 `expiry.test.ts` 回归。

**验收**：`pnpm build && pnpm test` 全绿；看板能显示板数与待补标签标记。

---

### Phase 7 · 端到端联调与收尾（Finishing）

- [ ] **T7.1** 联调脚本：`server bootRun` + `web pnpm dev`（`/api` 代理已配），用 `curl` 模拟设备完成「多板建档 → `GET /resolve?uid=` → 上报识别记录 → 网页可见」全链路。
- [ ] **T7.2** 真机：MacBook + Redmi Note 14 Pro 跑 `:app:assembleDebug`，真 NFC 碰一碰验证（用户侧执行，如实上报结果）。
- [ ] **T7.3** 安全核查：API Token 生效、HTTPS 规划、日志脱敏、`git diff` 扫描无密钥/生成物。
- [ ] **T7.4** 逐条勾选产品文档 §8.1 **MVP DoD**（含「预留校验」：`identitySource`/`needsTag`/`recognitionMode`/`confidence` 与 `mode` 语义）。
- [ ] **T7.5** Code Review + 全量测试 + 更新本文 §5 进度 + 产出 `final_report.md` 收尾报告。

**验收**：DoD 全部勾选；三端测试全绿；端到端闭环证据（curl 响应 + 网页截图/日志）。

---

### Phase 8 · M1 未来能力（本轮 **不执行**，仅登记顺序）

> 依 v3.5 §3.7 / §8.2，M0 已预留字段与接口形态；下列在 M0 收尾后另起计划。

| 序 | 能力 | 依赖 |
| --- | --- | --- |
| 8.1 | AI 视觉降级识别（NFC 读不到自动下沉、语音引导翻转、药名候选） | Phase 5 AI 代理 + `mode=vision` |
| 8.2 | 视觉建档回填 NFC 标签（`POST /tags/backfill`，双向闭环） | Phase 1 三层模型 + 8.1 |
| 8.3 | 云端权威药品查询（未来服务器对接 NMPA/医保） | 独立服务器 |
| 8.4 | 语音播报开关 / 语音唤醒回归（M2） | M0 数据基座 |
| 8.5 | 家属小程序、服药提醒、智能药箱硬件（M2–M4） | Agent 演进 |

---

## 4. MVP DoD 对照（产品文档 §8.1 → 本计划）

| DoD 条目 | 覆盖任务 |
| --- | --- |
| 扫码/拍照 → AI 候选 → 大字确认 → 写 NFC（仅 UID）回读校验 | T3.3 / T3.4 / T4.4 / T5.x |
| 碰一碰 → `GET /resolve?uid=` → 大字药名/日期/状态 | T1.3 / T2.3 / T3.1 / T4.1 |
| **多板**：1 Medicine + N UID 逐板回读；碰任一板播报同一药名/效期；网页「共 N 板」 | T1.4 / T4.3 / T6.2 |
| 云端失败大字提示重试 | T4.5（已有 + 补齐） |
| 后台三层记录落库；AI 代理可用（OpenAPI 可查） | T1.x / T5.x |
| 网页库存（临期/过期高亮、板数）与日志时间线 | T6.2 / T6.3 |
| 端到端：录入→网页可见；碰一碰→网页日志可见 | T7.1 |
| **预留校验**：`identitySource`/`needsTag`/`recognitionMode`/`confidence` + `mode` 语义 | T1.2 / T2.1 / T3.1 / T6.1 |

---

## 5. 进度追踪表（每轮推进后更新）

| Phase | 主题 | 状态 | 覆盖差距 | 提交 |
| --- | --- | --- | --- | --- |
| 0 | 契约对齐 | ⬜ 待开始 | G1 | — |
| 1 | 后台三层模型 | ⬜ 待开始 | G2 G3 G4 G6 | — |
| 2 | 设备侧领域层 | ⬜ 待开始 | G2 G3 G4 G6 | — |
| 3 | 设备侧数据层 | ⬜ 待开始 | G3 G8 G10 | — |
| 4 | UI 与认药流 | ⬜ 待开始 | G4 G7 G8 | — |
| 5 | 云端 AI 代理 | ⬜ 待开始 | G5 | — |
| 6 | 网页对齐 | ⬜ 待开始 | G9 | — |
| 7 | 联调收尾 | ⬜ 待开始 | G10 + DoD | — |
| 8 | M1 未来 | ⏸ 暂缓 | — | — |

> 状态标记：⬜ 待开始 / 🟦 进行中 / ✅ 完成（附 commit）/ ⏸ 暂缓 / 🔴 阻塞

---

## 6. 风险与阻塞登记

| # | 事项 | 影响 | 处理 |
| --- | --- | --- | --- |
| B1 | **GitHub OAuth 401 失效** | 无法 push / 建仓 | 用户到 CodeBuddy 设置→连接器重新授权；授权前仅本地提交 |
| B2 | 沙箱无 Android SDK | Phase 4 无法编译验证 | 由 MacBook M4 跑 `:app:assembleDebug`，如实上报 |
| B3 | `DASHSCOPE_API_KEY` 未提供 | Phase 5 无法真实调用 | 环境变量注入；未配置时 503 + mock 单测覆盖 |
| B4 | 契约漂移（G1） | 三端各自实现会互相打架 | Phase 0 必须先完成并冻结 |
| B5 | 三层模型重构面大 | 可能波及已绿测试 | 分 Phase 1→2→3 逐步迁移，每 Phase 全量回归 |
| B6 | 真机 NFC / 老人实测 | DoD 最终验收 | Phase 7 用户侧执行 |

---

> **下一步**：从 **Phase 0 / T0.1**（契约对齐）开始。按 §2 执行规约：先改文档、TDD、小步提交、每 Phase 末检查点。
