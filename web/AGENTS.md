# web · 网页看板专项约定

> 覆盖根级 `AGENTS.md`；仅适用于 `web/` 目录。技术栈：React 18 + Vite + TypeScript 严格模式。

## 结构
- `pages/`：页面级组件（库存看板、设备日志时间线）；`components/`：可复用小组件。
- `api/`：API 客户端与纯计算工具（过期状态）；`types/`：与 `docs/contracts/api.md` 对齐的类型。

## 约定
- TypeScript 严格模式；类型优先于 `any`；组件职责单一。
- 过期状态口径**必须与后台 `ExpiryStatusCalculator` 一致**（`api/expiry.ts` 有对应单测），解析失败一律 `unknown`。
- 网页 MVP **只读**，不写设备数据；写操作留到后续加权限。
- 开发代理 `/api` → `localhost:8080`（见 `vite.config.ts`）；注意 macOS loopback 路由问题。
- API 契约改动先改 `docs/contracts/api.md`。

## 命令（在 web/ 目录）
- 开发：`pnpm dev`
- 测试：`pnpm test`
- 检查：`pnpm lint && pnpm build`
