# MediTag 项目交付快照与索引

# MediTag 项目空间 · 交付快照与索引

> 更新时间：2026-12-16 ｜ 项目：家庭药品管理智能药箱 Agent（MediTag / 安心药盒）
> 本文件是「家庭药箱Agent（MediTag）」项目空间的入口索引，汇总成果、状态与后续推进入口。

## 1. 项目定位

老人把药「录进去、贴 NFC 标签」，之后「碰一下」手机经云端认出药名与效期；后台汇聚数据，网页看库存与日志。

**架构铁律（云端优先）**：识别与 AI 一律实时调云端；不做离线全量缓存、不做待报队列与断网补报；网络失败明确提示重试。

## 2. 本次存入项目空间的内容

| 类型 | 内容 | 说明 |
| --- | --- | --- |
| 全量代码包 | `meditag-monorepo-20261216.zip` | 96 个受版本控制文件、222 KB；含 `device/` `server/` `web/` `docs/` `prototype/` 与根级 `AGENTS.md`；不含 `.git`、构建产物、依赖目录与任何凭据 |
| 交互原型页 | `meditag-device-prototype.html` | 可在线预览：认药流 +「一碰两自动分流」交互范式 |
| 在线文档 | 7 份 | 见下节链接清单 |

代码包按 `git ls-files` 清单打包，不含 `.git`，解压后为 `meditag/` 目录；本地 `/workspace/meditag` 保留完整 git 历史（分支 `main`、9 个提交）。

## 3. 文档链接清单

| 文档 | 状态 |
| --- | --- |
| [MediTag 开发推进计划](https://www.workbuddy.cn/space/d/EL7mWcYWlyTmwVZw32x86a) | 新建；superpowers 流程产出，后续持续推进的唯一执行依据 |
| [MediTag 跨端 API 契约](https://www.workbuddy.cn/space/d/fLbKi3e2R3oPsy263SpY1l) | 新建；契约单一来源（当前仍为老模型，见 §6） |
| [MediTag monorepo 骨架搭建说明](https://www.workbuddy.cn/space/d/dPl1uUCn9VVUXtBk1O1vRt) | 新建 |
| [MediTag README 项目说明](https://www.workbuddy.cn/space/d/wIdzuHBRyRNtiLUXb5hEre) | 新建 |
| [智能药盒_产品规划文档](https://www.workbuddy.cn/space/d/SH4J4qMWO3c7qzguay0gfg) | 已同步至 **v3.5**（含 §3.6 多板、§3.7 NFC-视觉分层） |
| [开源项目调研与选型报告](https://www.workbuddy.cn/space/d/4Pf6Qa2BH8qUuKcrEJocRA) | 已同步至最新 |
| [AGENTS](https://www.workbuddy.cn/space/d/47q9vGZXIW5TRmdR1d3QZY) | 已同步至最新仓库协作规范 |
| [全量代码包](https://www.workbuddy.cn/space/d/2fXZefpwRt5RKgIb8M4ahp) | 下载/预览 |
| [交互原型页](https://www.workbuddy.cn/space/d/ylvJKwh1MZRzzh6ZOkA6VQ) | 在线预览 |

> 已有 3 份文档采用「全文覆盖」同步到最新版，旧内容可通过资料库文档历史恢复。

## 4. 代码基线

**本地提交（9 个，均未 push）**

| 提交 | 内容 |
| --- | --- |
| `a051f18` | \[repo\] initialize monorepo skeleton (device/server/web) |
| `5537728` | \[device\] add repository layer and Hilt DI wiring |
| `ec9f0b0` | \[device\] wire recognition to cloud via use case |
| `4bb9e8a` | \[device\] add elderly entry screen and candidate confirmation |
| `873042a` | \[device\] verify NFC tag write with read-back check |
| `65cbe8a` | \[device\] add interactive recognition-flow prototype |
| `4d1de41` | \[docs\] specify multi-pack medicine enrollment model |
| `6b4de07` | \[docs\] specify NFC-vision tiered recognition and tag backfill |
| `042304b` | \[docs\] add superpowers-based development plan (v3.5 gap analysis) |

**技术栈**：设备侧 Kotlin + Jetpack Compose（多模块 Clean Architecture + Hilt）；后台 Java 17 + Spring Boot 3；网页 React + Vite + TypeScript（严格模式）。

**测试基线**：server 6 ✅ ｜ web 4 ✅ ｜ device-domain 14 ✅ ｜ device app ⏸（沙箱无 Android SDK，需 MacBook M4 编译）。

## 5. GitHub 状态（未推送，如实记录）

- 连接器 Token 有效（账号 `leven-space`），但为 **GitHub App 安装级 Token**，仓库权限为「仅选定仓库」，可见 23 个 public 仓库，**无创建仓库权限**（`POST /user/repos` 返回 `403 Resource not accessible by integration`）。
- 已在 GitHub 网页创建私有仓库 `meditag`，但 App 授权范围未包含它，`GET /repos/leven-space/meditag` 与推送预演均为 `Repository not found`（GitHub 对无权限私有仓库统一返回 404）。
- 因此**未执行 push，也未声称推送成功**。本地 `origin` 已配置为干净 URL，分支已规范为 `main`。
- 后续若把该 App 的 Repository access 改为包含 `meditag`（或 All repositories），即可直接推送 9 个提交。

## 6. 下一步推进入口

按《MediTag 开发推进计划》执行，首个任务为 **Phase 0 / T0.1：重写 **`docs/contracts/api.md`，消除头号差距 G1（契约文档仍是「单药 + nfcUid 一对一」老模型，与 v3.5「批次 / 实物板 / 标签」三层模型漂移）。

执行规约：契约先行 → TDD（Red-Green）→ 分层不越界 → 小步 `[子项目]` 本地提交 → push/PR 单独确认。差距矩阵 G1–G10 与验收命令详见开发推进计划。
