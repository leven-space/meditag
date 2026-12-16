# server · 后台专项约定

> 覆盖根级 `AGENTS.md`；仅适用于 `server/` 目录。技术栈：Java 17 + Spring Boot 3.x + Gradle。

## 结构（分层不越界）
- `controller/`：只做入参校验（`@Valid`）与出参，不写业务逻辑。
- `service/`：业务逻辑。纯计算逻辑（如 `ExpiryStatusCalculator`）保持无 Spring 依赖、便于单测。
- `repository/`：Spring Data JPA，只做数据访问。
- `domain/`：JPA 实体；`dto/`：请求/响应 DTO，与实体分离。

## 约定
- 上报幂等以 `id`（UUID）为键，见 `MedicineService.createBatch`（多板建档一次事务）。
- 过期状态口径与 API 契约一致：`valid / expiring / expired / unknown`，解析失败一律 `unknown`，绝不放行。
- **AI Key 只通过环境变量 `DASHSCOPE_API_KEY` 注入**，只能出现在 `AiRecognitionService`；禁止写入代码、日志、响应、仓库。未配置时 AI 接口返回 503，不影响其余接口。
- `/api/v1/drug-lookup` 为未来权威查询占位，MVP 返回 501。
- API 契约改动先改 `docs/contracts/api.md`。

## 命令（在 server/ 目录）
- 启动：`./gradlew bootRun`
- 测试：`./gradlew test`
- 检查：`./gradlew check`
