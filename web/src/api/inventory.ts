import type { ExpiryStatus, InventoryItem } from '../types'

/** 看板排序：过期最前 → 临期 → 待核对 → 有效（同状态保持后台返回顺序）。 */
const STATUS_RANK: Record<ExpiryStatus, number> = {
  expired: 0,
  expiring: 1,
  unknown: 2,
  valid: 3,
}

export function sortInventory(items: InventoryItem[]): InventoryItem[] {
  return [...items].sort(
    (a, b) => STATUS_RANK[a.resultStatus] - STATUS_RANK[b.resultStatus],
  )
}

/** DoD「共 N 板」；有用完的板时补「剩 M 板」（M = status != used_up 的板数）。 */
export function packLabel(item: InventoryItem): string {
  const total = `共 ${item.packCount} 板`
  return item.remainingPackCount < item.packCount
    ? `${total} · 剩 ${item.remainingPackCount} 板`
    : total
}
