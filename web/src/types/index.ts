/** 与 docs/contracts/api.md（v4.0）保持一致。 */

export type MedicineSource = 'ai_candidate' | 'vision_candidate' | 'manual' | 'authoritative'
export type ExpiryStatus = 'valid' | 'expiring' | 'expired' | 'unknown'

export interface MedicineSummary {
  id: string
  name: string
  spec?: string
  producer?: string
  productionDate?: string
  expiryDate?: string
  batchNo?: string
  traceCode?: string
  photoUrl?: string
  source?: MedicineSource
  identitySource?: string
  needsTag?: boolean
  createdAt?: string
  updatedAt?: string
  packCount: number
  openedPackCount: number
  usedUpPackCount: number
  resultStatus: ExpiryStatus
}

export interface DeviceLog {
  id: string
  deviceId?: string
  level: 'INFO' | 'WARN' | 'ERROR'
  event?: string
  message?: string
  timestamp?: string
}

export interface Stats {
  total: number
  expiring: number
  expired: number
  packTotal: number
  packOpened: number
  packUsedUp: number
}

export interface AppUser {
  id: string
  phone: string
  nickname?: string
  status?: string
  createdAt?: string
  lastLoginAt?: string
}

export interface Family {
  id: string
  name: string
  createdAt?: string
}

export interface MeResponse {
  user: AppUser
  currentFamilyId: string | null
  families: Family[]
}

/** 注册/登录/刷新只返回会话信息；令牌在 HttpOnly Cookie 中，前端不可见。 */
export type AuthResponse = MeResponse

export interface SmsCodeResponse {
  sent: boolean
  expiresIn: number
  debugCode?: string
}

export interface Device {
  id: string
  familyId: string
  name: string
  model?: string
  status: 'active' | 'revoked' | 'unbound'
  pairedAt?: string
  lastSeenAt?: string
}

export interface PairingCode {
  code: string
  expiresAt: string
}
