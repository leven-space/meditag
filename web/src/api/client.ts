import type { Medicine, DeviceLog, Stats } from '../types'

const BASE = '/api/v1'

async function get<T>(path: string): Promise<T> {
  const res = await fetch(`${BASE}${path}`)
  if (!res.ok) throw new Error(`GET ${path} failed: ${res.status}`)
  return res.json() as Promise<T>
}

export const api = {
  listMedicines: (familyId?: string) =>
    get<Medicine[]>(`/medicines${familyId ? `?family_id=${familyId}` : ''}`),
  listDeviceLogs: (deviceId?: string, level?: string) => {
    const params = new URLSearchParams()
    if (deviceId) params.set('device_id', deviceId)
    if (level) params.set('level', level)
    const q = params.toString()
    return get<DeviceLog[]>(`/device-logs${q ? `?${q}` : ''}`)
  },
  getStats: () => get<Stats>('/stats'),
}
