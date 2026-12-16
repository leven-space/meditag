import { describe, it, expect } from 'vitest'
import type { DeviceLog } from '../types'
import { FILTERABLE_MODES, filterLogsByMode, modeOfEvent } from './recognitionMode'

function log(id: string, event: DeviceLog['event']): DeviceLog {
  return { id, level: 'INFO', event }
}

const logs: DeviceLog[] = [
  log('l1', 'READ_NFC'),
  log('l2', 'AI_RECOGNIZE'),
  log('l3', 'SYNC'),
  log('l4', 'SCAN'),
  log('l5', 'WRITE_NFC'),
]

describe('modeOfEvent', () => {
  it('碰一碰读标签 → nfc', () => {
    expect(modeOfEvent('READ_NFC')).toBe('nfc')
  })

  it('AI 识别 / 扫码取候选 → vision', () => {
    expect(modeOfEvent('AI_RECOGNIZE')).toBe('vision')
    expect(modeOfEvent('SCAN')).toBe('vision')
  })

  it('与识别通道无关的事件返回 null', () => {
    expect(modeOfEvent('SYNC')).toBeNull()
    expect(modeOfEvent('WRITE_NFC')).toBeNull()
    expect(modeOfEvent(undefined)).toBeNull()
    expect(modeOfEvent('UNKNOWN_EVENT')).toBeNull()
  })
})

describe('filterLogsByMode', () => {
  it('全部：原样返回', () => {
    expect(filterLogsByMode(logs, '')).toBe(logs)
  })

  it('按 nfc / vision 筛选', () => {
    expect(filterLogsByMode(logs, 'nfc').map((l) => l.id)).toEqual(['l1'])
    expect(filterLogsByMode(logs, 'vision').map((l) => l.id)).toEqual(['l2', 'l4'])
  })

  it('fallback 暂无对应设备事件，筛选结果为空', () => {
    expect(filterLogsByMode(logs, 'fallback')).toEqual([])
  })

  it('可筛选通道即界面下拉项（不含 fallback）', () => {
    expect(FILTERABLE_MODES).toEqual(['nfc', 'vision'])
  })
})
