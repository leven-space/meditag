import { describe, it, expect, vi, afterEach } from 'vitest'
import type { LogLevel } from '../types'
import { api } from './client'

afterEach(() => {
  vi.unstubAllGlobals()
})

/** 环境无关的 fetch 响应桩（jsdom 下不保证有全局 Response）。 */
function jsonResponse(
  body: unknown,
  headers: Record<string, string> = {},
  status = 200,
): Response {
  return {
    ok: status >= 200 && status < 300,
    status,
    json: () => Promise.resolve(body),
    headers: { get: (key: string) => headers[key] ?? null },
  } as unknown as Response
}

function stubFetch(
  body: unknown = [],
  headers: Record<string, string> = {},
  status = 200,
) {
  const calls: string[] = []
  vi.stubGlobal('fetch', (url: string) => {
    calls.push(url)
    return Promise.resolve(jsonResponse(body, headers, status))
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
    stubFetch({}, {}, 503)

    await expect(api.getStats()).rejects.toThrow('503')
  })
})

describe('api.listRecognitions（识别记录查询）', () => {
  it('recognitionMode / page / size / from / to 都按契约 camelCase 发送', async () => {
    const calls = stubFetch()

    await api.listRecognitions({
      deviceId: 'note14pro-01',
      recognitionMode: 'fallback',
      from: 100,
      to: 200,
      page: 2,
      size: 50,
    })

    expect(calls[0]).toBe(
      '/api/v1/recognitions?deviceId=note14pro-01&recognitionMode=fallback'
        + '&from=100&to=200&page=2&size=50',
    )
  })

  it('page 为 0 时仍显式发送（默认页从 0 开始）', async () => {
    const calls = stubFetch()

    await api.listRecognitions({ page: 0, size: 20 })

    expect(calls[0]).toBe('/api/v1/recognitions?page=0&size=20')
  })

  it('总数取 X-Total-Count（筛选后总数）', async () => {
    stubFetch([], { 'X-Total-Count': '37' })

    const page = await api.listRecognitions({ recognitionMode: 'nfc' })

    expect(page.total).toBe(37)
    expect(page.items).toEqual([])
  })

  it('缺少 X-Total-Count 时退回当前页条数', async () => {
    stubFetch([{ id: 'r1' }, { id: 'r2' }])

    const page = await api.listRecognitions()

    expect(page.total).toBe(2)
    expect(page.items).toHaveLength(2)
  })
})
