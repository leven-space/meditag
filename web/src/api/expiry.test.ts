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
})
