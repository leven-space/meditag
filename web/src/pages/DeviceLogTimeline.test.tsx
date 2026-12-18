import { describe, it, expect, vi, afterEach } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import type { RecognitionLog } from '../types'
import { DeviceLogTimeline } from './DeviceLogTimeline'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
})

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

function texts(root: HTMLElement, selector: string): string[] {
  return Array.from(root.querySelectorAll(selector)).map((el) => el.textContent ?? '')
}

const records: RecognitionLog[] = [
  {
    id: 'r2', deviceId: 'note14pro-01', packId: 'p2', nfcUid: '04B2C4D5',
    recognitionMode: 'vision', confidence: 0.82, resultStatus: 'valid',
    timestamp: '2026-12-17T09:05:00Z',
  },
  {
    id: 'r1', deviceId: 'note14pro-01', packId: 'p2', nfcUid: '04A1B2C3',
    recognitionMode: 'nfc', confidence: null, resultStatus: 'expiring',
    timestamp: '2026-12-16T09:05:00Z',
  },
]

describe('DeviceLogTimeline（识别记录查询）', () => {
  it('首屏请求识别记录：默认 page=0&size=20，不带 recognitionMode', async () => {
    const calls = stubFetch(records, { 'X-Total-Count': '2' })

    render(<DeviceLogTimeline />)
    await screen.findAllByText('04B2C4D5')

    expect(calls[0]).toBe('/api/v1/recognitions?page=0&size=20')
  })

  it('渲染通道标签、置信度、结果状态与总数', async () => {
    stubFetch(records, { 'X-Total-Count': '2' })
    const { container } = render(<DeviceLogTimeline />)

    await screen.findAllByText('04B2C4D5')
    expect(texts(container, '.log-mode')).toEqual(['视觉', '碰一碰'])
    expect(texts(container, '.badge')).toEqual(['放心用', '快到期'])
    expect(screen.getByText('置信 0.82')).toBeTruthy()
    expect(screen.getByText('共 2 条')).toBeTruthy()
  })

  it('切换识别通道即按 recognitionMode 重新请求，fallback 也可筛', async () => {
    const calls = stubFetch([])

    render(<DeviceLogTimeline />)
    await waitFor(() => expect(calls).toHaveLength(1))

    fireEvent.change(screen.getByLabelText('识别通道：'), { target: { value: 'fallback' } })

    await waitFor(() => expect(calls).toHaveLength(2))
    expect(calls[1]).toBe('/api/v1/recognitions?recognitionMode=fallback&page=0&size=20')
    expect(await screen.findByText('暂无识别记录')).toBeTruthy()
  })

  it('无记录时提示暂无识别记录', async () => {
    stubFetch([], { 'X-Total-Count': '0' })

    render(<DeviceLogTimeline />)

    expect(await screen.findByText('暂无识别记录')).toBeTruthy()
    expect(screen.getByText('共 0 条')).toBeTruthy()
  })

  it('请求失败提示重试，点击重试后重新请求', async () => {
    const calls = stubFetch({}, {}, 503)

    render(<DeviceLogTimeline />)
    await screen.findByText(/加载失败/)

    fireEvent.click(screen.getByText('重试'))

    await waitFor(() => expect(calls).toHaveLength(2))
  })

  it('按 X-Total-Count 分页：超过一页时可翻到下一页', async () => {
    const calls = stubFetch(records, { 'X-Total-Count': '25' })

    render(<DeviceLogTimeline />)
    await screen.findByText('共 25 条')

    fireEvent.click(screen.getByText('下一页'))

    await waitFor(() => expect(calls).toHaveLength(2))
    expect(calls[1]).toBe('/api/v1/recognitions?page=1&size=20')
    expect(screen.getByText('第 2 页')).toBeTruthy()
  })
})
