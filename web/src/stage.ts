/**
 * UI/UX 开发阶段开关。
 * 开启时网页端关闭后台登录（登录/注册页、退出登录）与设备注册入口（添加设备 / 生成配对码），
 * 由后端开发开关 MEDITAG_UIUX_STAGE=true 以默认管理员身份提供免登录预览上下文。
 * 默认：vite 开发服务器（pnpm dev）开启、生产构建（pnpm build）关闭；可用 VITE_UIUX_STAGE=true|false 显式覆盖。
 */
export function resolveUiUxStage(dev: boolean, flag?: string): boolean {
  if (flag === 'true') return true
  if (flag === 'false') return false
  return dev
}

export const UI_UX_STAGE = resolveUiUxStage(import.meta.env.DEV, import.meta.env.VITE_UIUX_STAGE)
