import { describe, it, expect } from 'vitest'
import { calcStatus } from './expiry'

describe('calcStatus', () => {
  const today = new Date('2026-12-16T00:00:00Z')

  it('过期：月末早于今天', () => {
    expect(calcStatus('2026-11', today)).toBe('expired')
  })

  it('临期：90 天内', () => {
    expect(calcStatus('2026-12', today)).toBe('expiring')
  })

  it('有效：超过 90 天', () => {
    expect(calcStatus('2027-06', today)).toBe('valid')
  })

  it('日期缺失/异常 → unknown', () => {
    expect(calcStatus(undefined, today)).toBe('unknown')
    expect(calcStatus('bad', today)).toBe('unknown')
  })

  // 契约 §5：yyyy-MM 取月末；yyyy-MM-dd 按当天；边界 90 天为 expiring
  it('yyyy-MM 取月末：当月最后一天仍算临期', () => {
    expect(calcStatus('2026-12', new Date('2026-12-31T00:00:00Z'))).toBe('expiring')
    expect(calcStatus('2026-12', new Date('2027-01-01T00:00:00Z'))).toBe('expired')
  })

  it('yyyy-MM-dd 精确日期：当天到期算临期，次日算过期', () => {
    expect(calcStatus('2026-12-16', today)).toBe('expiring')
    expect(calcStatus('2026-12-15', today)).toBe('expired')
  })

  it('90 天边界：等于 90 天仍为临期，91 天为有效', () => {
    expect(calcStatus('2027-03-16', today)).toBe('expiring')
    expect(calcStatus('2027-03-17', today)).toBe('valid')
  })
})
