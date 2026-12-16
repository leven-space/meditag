import type {
  DeviceLog,
  ExpiryStatus,
  InventoryItem,
  LogLevel,
  Stats,
} from '../types'

const BASE = '/api/v1'

type Query = Record<string, string | number | undefined>

async function get<T>(path: string, query?: Query): Promise<T> {
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(query ?? {})) {
    if (value !== undefined && value !== '') params.set(key, String(value))
  }
  const q = params.toString()
  const res = await fetch(`${BASE}${path}${q ? `?${q}` : ''}`)
  if (!res.ok) throw new Error(`GET ${path} failed: ${res.status}`)
  return res.json() as Promise<T>
}

/** 查询参数统一 camelCase（契约 §1「字段命名」与后端 Jackson 一致）。 */
export const api = {
  /** §3.3 库存：按批次返回，附 packCount / remainingPackCount / resultStatus。 */
  listMedicines: (query: { familyId?: string; status?: ExpiryStatus } = {}) =>
    get<InventoryItem[]>('/medicines', {
      familyId: query.familyId,
      status: query.status,
    }),
  /** §2 设备日志：deviceId / level / from / to（from、to 为秒级时间戳）。 */
  listDeviceLogs: (
    query: { deviceId?: string; level?: LogLevel; from?: number; to?: number } = {},
  ) =>
    get<DeviceLog[]>('/device-logs', {
      deviceId: query.deviceId,
      level: query.level,
      from: query.from,
      to: query.to,
    }),
  getStats: () => get<Stats>('/stats'),
}
