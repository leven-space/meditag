import type { RecognitionMode } from '../types'

/** 契约 §2：recognitionMode 支持 nfc / vision / fallback（其他值 400）。 */
export const RECOGNITION_MODES: RecognitionMode[] = ['nfc', 'vision', 'fallback']

export const MODE_LABEL: Record<RecognitionMode, string> = {
  nfc: '碰一碰',
  vision: '视觉',
  fallback: '兜底',
}
