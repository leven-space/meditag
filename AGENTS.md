# AGENTS.md — MediTag 仓库协作规范

> 这是给 AI 编码助手看的「README for agents」（遵循 https://agents.md 开放规范）。
> 人类可读的项目介绍见 `README.md`；本文件只放让 agent 高效、正确干活所需的约定。
> 仓库形态：**单一大仓库（monorepo）**，设备侧 / 后台 / 网页 / 文档全部放这里。

---

## 1. 项目概览

- **项目**：家庭药品管理智能药箱 Agent；当前 MVP 子系统代号 MediTag（安心药盒）。
- **目标**：老人把药「录进去、贴 NFC 标签」，之后「碰一下」手机认出药名与效期；长期形态为数据汇聚后台、网页看库存与日志。
- **当前阶段（2026-12-20 起）· 设备端单机模式**：**设备端默认不连接后台**，重点打磨设备侧：直连多模态大模型识别照片/条码、本地药品档案、自包含 NFC 标签读写 + 系统 TTS 播报；详见 `docs/设备端单机模式_直连AI与NFC.md`。后台代码保留，切回云端时再恢复绑定。
- **架构铁律（云端优先，面向最终形态）**：识别与 AI 一律**实时调用**（单机模式 = 设备直连模型，云端模式 = 后台代理）；**不做离线全量缓存、不做待报队列与断网补报**。网络失败就明确提示重试。别自作主张加离线同步/补报功能。
- **技术栈**：设备侧 Kotlin + Jetpack Compose；后台 Java 17 + Spring Boot 3；网页 React + Vite + TypeScript。

## 2. 仓库结构（monorepo）

```
meditag/
├── AGENTS.md            # 本文件：根级规范（agent 必读）
├── README.md            # 人类可读概览
├── docs/                # 产品规划、选型报告、接口契约
├── device/              # Android 设备侧（Gradle 多模块：app/presentation/domain/data）
├── server/              # Java 后台（Spring Boot）
└── web/                 # 网页看板（React + Vite）
```

- 每个子目录可放**自己的 AGENTS.md** 写专项约定；agent 以**离目标文件最近的那份为准**（嵌套覆盖根级）。子项目规范按需添加，不为凑数而写。
- 跨端共享的契约（API JSON、数据字典）放 `docs/contracts/`，避免各端各写一份导致漂移。

## 3. 环境与常用命令

> 以各子目录实际构建脚本为准；下列为约定入口。

| 子项目 | 安装 | 开发/启动 | 测试 | 规范检查 |
|--------|------|-----------|------|----------|
| device | `./gradlew sync` | `./gradlew :app:assembleDebug` | `./gradlew test` | `./gradlew ktlintCheck` |
| server | Gradle/Maven 拉依赖 | `./gradlew bootRun` | `./gradlew test` | `./gradlew check` |
| web | `pnpm install` | `pnpm dev` | `pnpm test` | `pnpm lint && pnpm build` |

- 提交前应跑通相关子项目的测试与规范检查，全绿再提交。

## 4. 代码风格

- **通用**：小步提交；改动最小化；不改动无关文件；不提交生成物、密钥、本地配置。
- **Kotlin（device）**：遵循 Kotlin 官方风格；Clean Architecture 分层不越界（domain 不依赖 Android/框架）；Compose 用单向数据流 + 不可变 State；尺寸/字号走适老化主题常量，不写魔法数字。
- **Java（server）**：Java 17+；Controller 只做入参/出参，业务逻辑放 Service；DTO 与实体分离；入参用 Jakarta Validation 校验。
- **TypeScript（web）**：严格模式；组件职责单一；类型优先于 `any`。
- 命名统一、语义清晰；注释解释「为什么」而非「是什么」。

## 5. 测试约定

- 新增或修改逻辑，**顺手补测试**，即便没人要求。
- 过期判断、GS1/日期解析、AI 候选字段确认等关键逻辑**必须有单测**。
- 移动文件/改 import 后，跑 lint 与类型检查确认没破坏引用。
- 测试失败先修到全绿，不要跳过或放宽断言来「过」。

## 6. 安全与隐私

- **AI Key 只在 server 端**，通过环境变量注入；**绝不硬编码、不进仓库、不在输出中回显**。
- 健康/药品数据最小化上报；日志脱敏；通信走 HTTPS + Token。
- 凭据、设备标识等敏感信息一律脱敏后再写入文档或提交信息。
- 发现秘钥疑似泄露，立即报告，不要静默处理。

## 7. Git 协作与提交

- **先本地提交，再单独询问是否 push / 建 PR；不要自动 push。**
- Commit message 格式：`[子项目] 简短祈使句描述`，如 `[server] add AI recognition proxy`。
- 破坏性操作（删除、覆盖、批量重命名）先 `dry-run` / 列出清单并确认，支持回滚；不擅自执行不可逆动作。
- 提交前确认改动范围，只提交本次相关文件。

## 8. 文档维护

- `docs/智能药盒_产品规划文档.md`：产品与技术方案（唯一事实来源）。
- `docs/开源项目调研与选型报告.md`：选型依据与许可证核对。
- 需求或架构变更时**先更新文档再改代码**，保持文档与实现一致。
