# device · 设备侧专项约定

> 覆盖根级 `AGENTS.md`；仅适用于 `device/` 目录。技术栈：Kotlin + Jetpack Compose，多模块 Clean Architecture。

## 模块与依赖方向（不越界）
```
app → presentation → domain ← data → app
domain：纯 Kotlin，绝不依赖 Android / 框架
```
- `domain/`：模型 + UseCase（含 `CalculateExpiryStatus` 过期计算，纯 JVM 可单测）。
- `data/`：NFC 读写、扫码采集、Retrofit 实时 API。
- `presentation/`：Compose 适老化主题 + ViewModel（UDF + 不可变 State）。
- `app/`：MainActivity + Manifest + 导航装配。

## 铁律
- **云端优先**：标签只写自身 UID，碰一碰走 `GET /api/v1/resolve?uid=` 实时反查（uid → pack → medicine）；**不做离线全量、不做待报队列、不做断网补报**。失败明确提示重试。
- 过期判断口径与后台一致（`valid/expiring/expired/unknown`），解析失败 `unknown` 绝不放行；关键逻辑必须有单测。
- 适老化：字号 ≥24sp、按钮 ≥64dp，尺寸/字号走 `ElderlyTheme` 常量，不写魔法数字。
- 依赖版本统一在 `gradle/libs.versions.toml`，模块 build 用 `libs.*` 别名。

## 环境提醒
- 本沙箱无 Android SDK，完整 `:app:assembleDebug` 需在装有 SDK 的机器执行。
- `domain` 为纯 JVM 模块，可独立跑 `gradle :domain:test` 验证过期逻辑。

## 命令（在 device/ 目录）
- 构建：`./gradlew :app:assembleDebug`
- 测试：`./gradlew test`（或仅 `:domain:test`）
- 规范：`./gradlew ktlintCheck`
