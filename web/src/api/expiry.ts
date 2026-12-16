import type { ExpiryStatus } from '../types'

/** 与后台 ExpiryStatusCalculator 口径一致：有效期取月末，解析失败 unknown。 */
export function calcStatus(expiryDate: string | undefined, today: Date): ExpiryStatus {
  if (!expiryDate) return 'unknown'
  const end = parseMonthEnd(expiryDate)
  if (!end) return 'unknown'
  const days = Math.ceil((end.getTime() - today.getTime()) / 86_400_000)
  if (days < 0) return 'expired'
  if (days <= 90) return 'expiring'
  return 'valid'
}

function parseMonthEnd(value: string): Date | null {
  if (/^\d{4}-\d{2}$/.test(value)) {
    const [y, m] = value.split('-').map(Number)
    return new Date(Date.UTC(y, m, 0)) // 当月最后一天
  }
  const d = new Date(`${value}T00:00:00Z`)
  return Number.isNaN(d.getTime()) ? null : d
}

export const STATUS_LABEL: Record<ExpiryStatus, string> = {
  valid: '放心用',
  expiring: '快到期',
  expired: '已过期',
  unknown: '请核对',
}
