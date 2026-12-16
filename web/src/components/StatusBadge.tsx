import type { ExpiryStatus } from '../types'
import { STATUS_LABEL } from '../api/expiry'

export function StatusBadge({ status }: { status: ExpiryStatus }) {
  return <span className={`badge badge-${status}`}>{STATUS_LABEL[status]}</span>
}
