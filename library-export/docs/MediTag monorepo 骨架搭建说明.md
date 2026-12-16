# MediTag monorepo 骨架搭建说明

> 搭建时间：2026-12-16 · 依据根级 `AGENTS.md` 规范（agents.md 开放规范）
> 状态：三端骨架已生成；后台与网页已本地编译验证通过；设备侧因沙箱无 Android SDK 仅验证纯 JVM 的 domain 模块。

## 一、已完成的验证

| 端 | 验证命令 | 结果 |
| --- | --- | --- |
| server | `./gradlew test` | ✅ BUILD SUCCESSFUL，6 测试全绿（1 context + 5 过期逻辑） |
| web | `pnpm install && pnpm build && pnpm test` | ✅ build 成功，4 测试全绿 |
| device | `./gradlew :domain:test` | ✅ BUILD SUCCESSFUL，4 测试全绿（纯 JVM，无需 SDK） |
| device | `./gradlew :app:assembleDebug` | ⏸ 未执行（沙箱无 Android SDK，需在有 SDK 的机器跑） |

## 二、目录结构

```
meditag/
├── AGENTS.md / README.md / .gitignore
├── docs/                     # 产品规划、选型报告、API 契约、本说明
│   └── contracts/api.md      # 跨端唯一契约来源
├── device/                   # Kotlin + Compose，多模块 Clean Architecture
│   ├── domain/               # 纯 Kotlin：模型 + UseCase（含过期计算 + 单测）
│   ├── data/                 # NFC 读写 / 扫码 / Retrofit 实时 API
│   ├── presentation/         # 适老化主题 + ViewModel（UDF）
│   ├── app/                  # MainActivity + Manifest
│   └── gradle/libs.versions.toml
├── server/                   # Java 17 + Spring Boot 3（Gradle）
│   └── controller/service/repository/domain/dto + config + 测试
└── web/                      # React 18 + Vite + TS 严格模式
    └── pages/components/api/types + 单测
```

## 三、关键落地约定（对齐 AGENTS.md）

- **云端优先**：设备标签只写药品 ID，详情/过期判断实时查云端；无离线全量、无补报队列。失败明确提示重试。
- **过期口径统一**：`valid / expiring / expired / unknown`，解析失败一律 `unknown`；server 与 device 两端都有单测。
- **AI Key 安全**：仅通过环境变量 `DASHSCOPE_API_KEY` 注入到 server 的 `AiRecognitionService`，不进代码/日志/仓库；未配置时该接口 503。
- **契约单一来源**：`docs/contracts/api.md`，改动先改文档。
- **嵌套 AGENTS.md**：`device/`、`server/`、`web/` 各有专项约定，覆盖根级。

## 四、D1–D4 进展（2026-12-16）

| 项 | 内容 | 状态 |
| --- | --- | --- |
| D1 | Repository 接口(domain) + Retrofit 实现(data) + Hilt DI 接线 | ✅ 已落地 |
| D2 | 识别端接通云端：UseCase + ViewModel + 单测 | ✅ 已落地 |
| D3 | 录入页适老化 UI + 候选确认 + 入库 UseCase + 单测 | ✅ 已落地 |
| D4 | NFC 写入回读校验（写完比对 ID 一致才成功） | ✅ 已落地 |

- 契约 `docs/contracts/api.md` 已对齐后端 camelCase 命名（字段命名单一来源）。
- domain 测试累计 **14 项全绿**（过期 4 + 识别查询 4 + 候选确认 4 + 入库 2）。

## 五、待办（下一步，非本次范围）

1. 在有 Android SDK 的机器（MacBook M4）跑 `./gradlew :app:assembleDebug` 验证 Android 模块编译。
2. 联调：server `bootRun` + web `pnpm dev`（`/api` 代理已配好）+ 真机 NFC 碰一碰。
3. 接入百炼视觉模型真实调用（当前 `AiRecognitionService` 为占位 501/503，对应 D5/D6）。
4. 补设备侧 API Token 鉴权拦截器、完善扫码采集（BarcodeScanner 当前为骨架）。
