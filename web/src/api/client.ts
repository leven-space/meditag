import type {
  DeviceLog,
  ExpiryStatus,
  InventoryItem,
  LogLevel,
  RecognitionLog,
  RecognitionMode,
  Stats,
} from '../types'

const BASE = '/api/v1'

type Query = Record<string, string | number | undefined>

async function request<T>(
  path: string,
  query?: Query,
): Promise<{ data: T; res: Response }> {
  const params = new URLSearchParams()
  for (const [key, value] of Object.entries(query ?? {})) {
    if (value !== undefined && value !== '') params.set(key, String(value))
  }
  const q = params.toString()
  const res = await fetch(`${BASE}${path}${q ? `?${q}` : ''}`)
  if (!res.ok) throw new Error(`GET ${path} failed: ${res.status}`)
  return { data: (await res.json()) as T, res }
}

async function get<T>(path: string, query?: Query): Promise<T> {
  const { data } = await request<T>(path, query)
  return data
}

/** 分页响应：总数取 X-Total-Count（筛选后的总数，越界页 items 为空）。 */
export interface Page<T> {
  items: T[]
  total: number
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
  /** §2 识别记录：recognitionMode 支持 nfc / vision / fallback，page 从 0 开始。 */
  listRecognitions: async (
    query: {
      deviceId?: string
      recognitionMode?: RecognitionMode
      from?: number
      to?: number
      page?: number
      size?: number
    } = {},
  ): Promise<Page<RecognitionLog>> => {
    const { data, res } = await request<RecognitionLog[]>('/recognitions', {
      deviceId: query.deviceId,
      recognitionMode: query.recognitionMode,
      from: query.from,
      to: query.to,
      page: query.page,
      size: query.size,
    })
    const header = res.headers.get('X-Total-Count')
    const parsed = header === null ? Number.NaN : Number(header)
    return { items: data, total: Number.isFinite(parsed) ? parsed : data.length }
  },
  getStats: () => get<Stats>('/stats'),
}
