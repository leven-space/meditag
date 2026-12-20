import type {
  AdminConfigSnapshot,
  AuditLog,
  AuthResponse,
  ConfigItem,
  Device,
  DeviceLog,
  MeResponse,
  MedicineSummary,
  PairingCode,
  SecretItem,
  SecretTestResult,
  SmsCodeResponse,
  Stats,
} from '../types'

const BASE = '/api/v1'

/** 会话失效：App 层据此回到登录页。 */
export class UnauthorizedError extends Error {
  constructor() {
    super('登录已失效，请重新登录')
  }
}

export class ApiError extends Error {
  constructor(public status: number, message: string) {
    super(message)
  }
}

/** 把未知异常转成可展示文案。 */
export function errorMessage(e: unknown): string {
  return e instanceof Error ? e.message : '请稍后重试'
}

async function request<T>(path: string, init?: RequestInit, allowRefresh = true): Promise<T> {
  const headers: Record<string, string> = { ...(init?.headers as Record<string, string>) }
  if (init?.body) headers['Content-Type'] = 'application/json'
  const res = await fetch(`${BASE}${path}`, { credentials: 'include', ...init, headers })
  if (res.status === 401) {
    // access 2h 过期是常态：先用 refresh Cookie 静默续期并重试一次；
    // 只有刷新也失败（refresh 过期/被吊销）才回到登录页。
    if (allowRefresh && !path.startsWith('/auth/refresh') && (await refreshSession())) {
      return request<T>(path, init, false)
    }
    throw new UnauthorizedError()
  }
  if (!res.ok) {
    let message = `请求失败（${res.status}）`
    try {
      const body = (await res.json()) as { message?: string }
      if (body.message) message = body.message
    } catch {
      // 非 JSON 错误响应，保留默认提示
    }
    throw new ApiError(res.status, message)
  }
  if (res.status === 204) return undefined as T
  return (await res.json()) as T
}

/** 并发 401 共享同一次刷新，避免同时打出多个 refresh 请求。 */
let refreshing: Promise<boolean> | null = null

function refreshSession(): Promise<boolean> {
  if (!refreshing) {
    refreshing = fetch(`${BASE}/auth/refresh`, { method: 'POST', credentials: 'include' })
      .then((res) => res.ok)
      .catch(() => false)
      .finally(() => {
        refreshing = null
      })
  }
  return refreshing
}

function post<T>(path: string, body?: unknown): Promise<T> {
  return request<T>(path, { method: 'POST', body: body === undefined ? undefined : JSON.stringify(body) })
}

export const authApi = {
  sendCode: (phone: string, scene: 'register' | 'login') =>
    post<SmsCodeResponse>('/auth/sms-code', { phone, scene }),
  register: (phone: string, code: string, nickname: string, familyName: string) =>
    post<AuthResponse>('/auth/register', { phone, code, nickname, familyName }),
  login: (phone: string, code: string) => post<AuthResponse>('/auth/login', { phone, code }),
  me: () => request<MeResponse>('/auth/me'),
  logout: () => post<void>('/auth/logout'),
}

export const familiesApi = {
  list: () => request<MeResponse['families']>('/families'),
  create: (name: string) => post<MeResponse['families'][number]>('/families', { name }),
  switch: (id: string) => post<MeResponse>(`/families/${id}/switch`),
}

export const devicesApi = {
  list: () => request<Device[]>('/devices'),
  createPairingCode: () => post<PairingCode>('/devices/pairing-codes'),
  rename: (id: string, name: string) =>
    request<Device>(`/devices/${id}`, { method: 'PATCH', body: JSON.stringify({ name }) }),
  revoke: (id: string) => request<void>(`/devices/${id}`, { method: 'DELETE' }),
}

export const adminApi = {
  config: () => request<AdminConfigSnapshot>('/admin/config'),
  updateConfig: (key: string, value: string) =>
    request<ConfigItem>(`/admin/config/${encodeURIComponent(key)}`, {
      method: 'PUT',
      body: JSON.stringify({ value }),
    }),
  setSecret: (key: string, value: string) =>
    request<SecretItem>(`/admin/secrets/${encodeURIComponent(key)}`, {
      method: 'PUT',
      body: JSON.stringify({ value }),
    }),
  deleteSecret: (key: string) =>
    request<SecretItem>(`/admin/secrets/${encodeURIComponent(key)}`, { method: 'DELETE' }),
  testSecret: (key: string) =>
    post<SecretTestResult>(`/admin/secrets/${encodeURIComponent(key)}/test`),
  audit: (limit = 50) => request<AuditLog[]>(`/admin/audit?limit=${limit}`),
}

export const api = {
  listMedicines: () => request<MedicineSummary[]>('/medicines'),
  listDeviceLogs: (deviceId?: string, level?: string) => {
    const params = new URLSearchParams()
    if (deviceId) params.set('deviceId', deviceId)
    if (level) params.set('level', level)
    const q = params.toString()
    return request<DeviceLog[]>(`/device-logs${q ? `?${q}` : ''}`)
  },
  getStats: () => request<Stats>('/stats'),
}
