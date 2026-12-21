import { describe, expect, it } from 'vitest'
import { resolveUiUxStage } from './stage'

describe('UI/UX 开发阶段开关', () => {
  it('开发服务器默认开启', () => {
    expect(resolveUiUxStage(true, undefined)).toBe(true)
  })

  it('生产构建默认关闭', () => {
    expect(resolveUiUxStage(false, undefined)).toBe(false)
  })

  it('显式环境变量优先于默认值', () => {
    expect(resolveUiUxStage(true, 'false')).toBe(false)
    expect(resolveUiUxStage(false, 'true')).toBe(true)
    expect(resolveUiUxStage(false, '')).toBe(false)
  })
})
