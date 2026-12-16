/** 与 docs/contracts/api.md 保持一致。 */

export type MedicineSource = 'ai_candidate' | 'manual' | 'authoritative'
export type ExpiryStatus = 'valid' | 'expiring' | 'expired' | 'unknown'

export interface Medicine {
  id: string
  name: string
  spec?: string
  producer?: string
  productionDate?: string
  expiryDate?: string
  nfcUid?: string
  familyId?: string
  source?: MedicineSource
  createdAt?: string
  updatedAt?: string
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
}
