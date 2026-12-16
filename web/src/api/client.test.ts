import { describe, it, expect, vi, afterEach } from 'vitest'
import type { LogLevel } from '../types'
import { api } from './client'

afterEach(() => {
  vi.unstubAllGlobals()
})

function stubFetch() {
  const calls: string[] = []
  vi.stubGlobal('fetch', (url: string) => {
    calls.push(url)
    return Promise.resolve({ ok: true, json: () => Promise.resolve([]) })
  })
  return calls
}

describe('api 查询参数 camelCase（契约 §1 命名约定）', () => {
  it('库存查询用 familyId / status', async () => {
    const calls = stubFetch()

    await api.listMedicines({ familyId: 'home-01', status: 'expiring' })

    expect(calls[0]).toBe('/api/v1/medicines?familyId=home-01&status=expiring')
    expect(calls[0]).not.toContain('family_id')
  })

  it('库存查询无参数时不带问号', async () => {
    const calls = stubFetch()

    await api.listMedicines()

    expect(calls[0]).toBe('/api/v1/medicines')
  })

  it('设备日志用 deviceId / level / from / to', async () => {
    const calls = stubFetch()

    await api.listDeviceLogs({ deviceId: 'note14pro-01', level: 'WARN', from: 1, to: 2 })

    expect(calls[0]).toBe(
      '/api/v1/device-logs?deviceId=note14pro-01&level=WARN&from=1&to=2',
    )
    expect(calls[0]).not.toContain('device_id')
  })

  it('空字符串参数不发送', async () => {
    const calls = stubFetch()

    await api.listDeviceLogs({ level: '' as LogLevel, deviceId: 'note14pro-01' })

    expect(calls[0]).toBe('/api/v1/device-logs?deviceId=note14pro-01')
  })

  it('HTTP 失败抛出错误，便于页面提示重试', async () => {
    vi.stubGlobal('fetch', () =>
      Promise.resolve({ ok: false, status: 503, json: () => Promise.resolve({}) }))

    await expect(api.getStats()).rejects.toThrow('503')
  })
})
