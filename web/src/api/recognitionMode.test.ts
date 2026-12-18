import { describe, it, expect } from 'vitest'
import type { RecognitionMode } from '../types'
import { MODE_LABEL, RECOGNITION_MODES } from './recognitionMode'

describe('识别通道枚举（契约 §2 recognitionMode）', () => {
  it('支持 nfc / vision / fallback，顺序即下拉顺序', () => {
    expect(RECOGNITION_MODES).toEqual(['nfc', 'vision', 'fallback'])
  })

  it('每个通道都有中文标签', () => {
    for (const mode of RECOGNITION_MODES) {
      expect(MODE_LABEL[mode]).toBeTruthy()
    }
    expect(Object.keys(MODE_LABEL).sort()).toEqual(
      (['nfc', 'vision', 'fallback'] as RecognitionMode[]).sort(),
    )
  })
})
