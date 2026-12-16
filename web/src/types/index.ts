/** 与 docs/contracts/api.md（v2「批次 / 板 / 标签」三层模型）保持一致。 */

export type MedicineSource = 'ai_candidate' | 'manual' | 'authoritative'
/** 建档来源（v3.5 预留：区分视觉冷启动建档）。 */
export type IdentitySource = 'nfc' | 'scan' | 'vision_candidate' | 'manual'
export type ExpiryStatus = 'valid' | 'expiring' | 'expired' | 'unknown'
/** 识别通道：碰一碰 / 视觉降级 / 兜底。 */
export type RecognitionMode = 'nfc' | 'vision' | 'fallback'
export type PackStatus = 'sealed' | 'opened' | 'used_up'
export type TagWriteStatus = 'ok' | 'failed'
export type DeviceEvent = 'WRITE_NFC' | 'READ_NFC' | 'AI_RECOGNIZE' | 'SYNC' | 'SCAN'
export type LogLevel = 'INFO' | 'WARN' | 'ERROR'

/** §1.1 药品批次：药名/效期只在批次层存一份；旧字段 nfcUid 已移除（UID 下移到 NfcTag）。 */
export interface Medicine {
  id: string
  name: string
  spec?: string
  producer?: string
  productionDate?: string
  expiryDate?: string
  /** 批次号：同药同批的判定锚点。 */
  batchNo?: string
  traceCode?: string
  photoUrl?: string | null
  familyId?: string
  memberId?: string | null
  usageNote?: string | null
  source?: MedicineSource
  identitySource?: IdentitySource
  /** 视觉建档尚未贴标签 → 网页提示「待补标签」。 */
  needsTag?: boolean
  createdAt?: string
  updatedAt?: string
}

/** §1.2 实物板：一盒里的每块铝板，可独立开封/用完。 */
export interface MedicinePack {
  id: string
  medicineId: string
  /** 第几板，1..N，同一药内唯一。 */
  packIndex: number
  openedAt?: string | null
  status: PackStatus
  createdAt?: string
  updatedAt?: string
}

/** §1.3 物理标签：主键即标签硬件 UID，标签内只写 UID。 */
export interface NfcTag {
  uid: string
  packId: string
  writeStatus: TagWriteStatus
  writtenAt?: string | null
  createdAt?: string
}

export interface PackWithTag {
  pack: MedicinePack
  tag: NfcTag | null
}

/** §3.1 / §3.2 批次详情（含其所有板与标签）。 */
export interface MedicineDetail {
  medicine: Medicine
  packs: PackWithTag[]
}

/** §3.3 库存列表项：按批次，附「共 N 板」。 */
export interface InventoryItem {
  medicine: Medicine
  packCount: number
  remainingPackCount: number
  resultStatus: ExpiryStatus
}

/** §1.4 识别记录（v3.5 新增 packId / recognitionMode / confidence）。 */
export interface RecognitionLog {
  id: string
  medicineId?: string
  packId?: string
  nfcUid?: string
  recognitionMode?: RecognitionMode
  confidence?: number | null
  resultStatus?: ExpiryStatus
  deviceId?: string
  timestamp?: string
}

/** §1.5 设备日志。 */
export interface DeviceLog {
  id: string
  deviceId?: string
  level: LogLevel
  event?: DeviceEvent
  message?: string
  timestamp?: string
}

/** §3.9 统计：v3.5 新增板数统计。 */
export interface Stats {
  total: number
  expiring: number
  expired: number
  totalPacks: number
  remainingPacks: number
}
