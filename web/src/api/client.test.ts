import { afterEach, describe, expect, it, vi } from 'vitest'
import { adminApi, api, authApi, UnauthorizedError } from './client'

describe('api client', () => {
  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('查询日志使用 camelCase 参数并携带 Cookie', async () => {
    const fetchMock = vi.fn().mockResolvedValue({
      ok: true,
      status: 200,
      json: async () => [],
    })
    vi.stubGlobal('fetch', fetchMock)

    await api.listDeviceLogs('dev-1', 'WARN')

    const [url, init] = fetchMock.mock.calls[0]
    expect(url).toBe('/api/v1/device-logs?deviceId=dev-1&level=WARN')
    expect(init.credentials).toBe('include')
  })

  it('401 后自动刷新并重试一次', async () => {
    const fetchMock = vi.fn()
      .mockResolvedValueOnce({ ok: false, status: 401 })
      .mockResolvedValueOnce({ ok: true, status: 200 })
      .mockResolvedValueOnce({ ok: true, status: 200, json: async () => [] })
    vi.stubGlobal('fetch', fetchMock)

    await expect(api.listMedicines()).resolves.toEqual([])

    expect(fetchMock).toHaveBeenCalledTimes(3)
    expect(fetchMock.mock.calls[1][0]).toBe('/api/v1/auth/refresh')
  })

  it('401 统一抛 UnauthorizedError，供 App 回到登录页', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue({ ok: false, status: 401 }))

    await expect(authApi.me()).rejects.toBeInstanceOf(UnauthorizedError)
  })

  it('配置中心接口使用 PUT/DELETE 与编码后的键', async () => {
    const fetchMock = vi.fn().mockResolvedValue({ ok: true, status: 200, json: async () => ({}) })
    vi.stubGlobal('fetch', fetchMock)

    await adminApi.updateConfig('ai.model', 'qwen-test')
    await adminApi.testSecret('dashscope-api-key')
    await adminApi.deleteSecret('dashscope-api-key')

    expect(fetchMock.mock.calls[0][0]).toBe('/api/v1/admin/config/ai.model')
    expect(fetchMock.mock.calls[0][1].method).toBe('PUT')
    expect(fetchMock.mock.calls[0][1].body).toBe('{"value":"qwen-test"}')
    expect(fetchMock.mock.calls[1][0]).toBe('/api/v1/admin/secrets/dashscope-api-key/test')
    expect(fetchMock.mock.calls[1][1].method).toBe('POST')
    expect(fetchMock.mock.calls[2][0]).toBe('/api/v1/admin/secrets/dashscope-api-key')
    expect(fetchMock.mock.calls[2][1].method).toBe('DELETE')
  })
})
