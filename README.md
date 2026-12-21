# 家庭药箱 Agent · MediTag（安心药盒）

<img src="docs/assets/brand/meditag-logo.png" alt="MediTag 安心药盒" width="150" />

> 面向家庭的AI药品管理代理系统。老人把药「录进去、贴 NFC 标签」，之后「碰一下」手机经云端认出药名与效期；后台汇聚数据，网页看库存与日志。

## 架构铁律

**云端优先**：识别与 AI 一律实时调云端，不做离线全量缓存、不做待报队列与断网补报。网络失败明确提示重试。

## 仓库结构（monorepo）

| 目录 | 职责 | 技术栈 |
|------|------|--------|
| `device/` | Android 设备侧：录入端 + 识别读取端 | Kotlin + Jetpack Compose，多模块 Clean Architecture |
| `server/` | 后台：接收上报、持久化、查询 API、云端 AI 代理 | Java 17 + Spring Boot 3 |
| `web/` | 网页看板：家庭库存 + 设备日志 | React + Vite + TypeScript |
| `docs/` | 产品规划、选型报告、跨端 API 契约 | Markdown |

## 快速开始

各子目录的构建/测试命令见 [`AGENTS.md`](./AGENTS.md) 或对应子目录的 `AGENTS.md`。

- 后台：`cd server && ./gradlew bootRun`（需 Java 17+）
- 网页：`cd web && pnpm install && pnpm dev`（需 Node 20+）
- 设备侧：`cd device && ./gradlew :app:assembleDebug`（需 Android SDK，目标机 Redmi Note 14 Pro）

## 文档

- `docs/智能药盒_产品规划文档.md` — 产品与技术方案（唯一事实来源）
- `docs/开源项目调研与选型报告.md` — 选型依据与许可证核对
- `docs/contracts/` — 跨端 API 契约

> 给 AI 编码助手的协作规范见 [`AGENTS.md`](./AGENTS.md)。
