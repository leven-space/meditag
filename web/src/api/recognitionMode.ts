import type { DeviceEvent, DeviceLog, RecognitionMode } from '../types'

/**
 * 设备日志事件 → 识别通道。
 *
 * 契约 §1.5 的 DeviceLog 没有 recognitionMode，§2 也未提供识别记录查询接口
 * （`POST /recognitions` 只能上报），因此网页的通道筛选按事件语义归组：
 * 碰一碰读标签 = nfc，AI 识别 / 扫码取候选 = vision。
 * 事件枚举里没有 fallback，故该通道暂不可筛选。
 */
const EVENT_MODE: Partial<Record<DeviceEvent, RecognitionMode>> = {
  READ_NFC: 'nfc',
  AI_RECOGNIZE: 'vision',
  SCAN: 'vision',
}

/** 网页可筛选的通道（fallback 无对应设备事件，暂不出现）。 */
export const FILTERABLE_MODES: RecognitionMode[] = ['nfc', 'vision']

export const MODE_LABEL: Record<RecognitionMode, string> = {
  nfc: '碰一碰',
  vision: '视觉',
  fallback: '兜底',
}

export function modeOfEvent(event?: string): RecognitionMode | null {
  if (!event) return null
  return EVENT_MODE[event as DeviceEvent] ?? null
}

export function filterLogsByMode(logs: DeviceLog[], mode: '' | RecognitionMode): DeviceLog[] {
  if (!mode) return logs
  return logs.filter((log) => modeOfEvent(log.event) === mode)
}
