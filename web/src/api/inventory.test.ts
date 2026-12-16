import { describe, it, expect } from 'vitest'
import type { InventoryItem } from '../types'
import { packLabel, sortInventory } from './inventory'

function item(overrides: Partial<InventoryItem> = {}): InventoryItem {
  return {
    medicine: { id: 'm1', name: '阿莫西林胶囊' },
    packCount: 3,
    remainingPackCount: 3,
    resultStatus: 'valid',
    ...overrides,
  }
}

describe('sortInventory', () => {
  it('过期 → 临期 → 待核对 → 有效，置顶高亮项在前', () => {
    const sorted = sortInventory([
      item({ medicine: { id: 'v', name: '有效药' }, resultStatus: 'valid' }),
      item({ medicine: { id: 'e', name: '过期药' }, resultStatus: 'expired' }),
      item({ medicine: { id: 'u', name: '待核对药' }, resultStatus: 'unknown' }),
      item({ medicine: { id: 'x', name: '临期药' }, resultStatus: 'expiring' }),
    ])

    expect(sorted.map((i) => i.medicine.id)).toEqual(['e', 'x', 'u', 'v'])
  })

  it('同状态保持后台返回顺序，且不改动入参数组', () => {
    const input = [
      item({ medicine: { id: 'a', name: 'A' } }),
      item({ medicine: { id: 'b', name: 'B' } }),
    ]
    const sorted = sortInventory(input)

    expect(sorted.map((i) => i.medicine.id)).toEqual(['a', 'b'])
    expect(input.map((i) => i.medicine.id)).toEqual(['a', 'b'])
  })
})

describe('packLabel（DoD「共 N 板」）', () => {
  it('全部板未用完时只显示共 N 板', () => {
    expect(packLabel(item({ packCount: 3, remainingPackCount: 3 }))).toBe('共 3 板')
  })

  it('有板用完时补剩 M 板', () => {
    expect(packLabel(item({ packCount: 3, remainingPackCount: 2 })))
      .toBe('共 3 板 · 剩 2 板')
  })

  it('视觉建档未贴标签（0 板）仍显示共 0 板，由待补标签标记兜底', () => {
    expect(packLabel(item({ packCount: 0, remainingPackCount: 0 }))).toBe('共 0 板')
  })
})
