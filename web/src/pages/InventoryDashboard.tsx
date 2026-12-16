import { useEffect, useState } from 'react'
import type { ExpiryStatus, InventoryItem, Stats } from '../types'
import { api } from '../api/client'
import { packLabel, sortInventory } from '../api/inventory'
import { STATUS_LABEL } from '../api/expiry'
import { StatusBadge } from '../components/StatusBadge'

/** 家庭库存看板：按批次展示（共 N 板 / 待补标签），临期/过期高亮置顶。 */
export function InventoryDashboard() {
  const [items, setItems] = useState<InventoryItem[]>([])
  const [stats, setStats] = useState<Stats | null>(null)
  const [status, setStatus] = useState<'' | ExpiryStatus>('')
  const [error, setError] = useState('')

  useEffect(() => {
    setError('')
    Promise.all([
      api.listMedicines({ status: status || undefined }),
      api.getStats(),
    ])
      .then(([list, s]) => {
        setItems(sortInventory(list))
        setStats(s)
      })
      .catch((e) => setError(String(e)))
  }, [status])

  if (error) return <div className="error">加载失败：{error}（请重试）</div>

  return (
    <section>
      <h2>家庭库存（按批次）</h2>
      <div className="overview">
        <span>总计 {stats?.total ?? '—'} 批次</span>
        <span className="warn">临期 {stats?.expiring ?? '—'}</span>
        <span className="danger">过期 {stats?.expired ?? '—'}</span>
        <span>
          板数 {stats?.remainingPacks ?? '—'} / {stats?.totalPacks ?? '—'}
        </span>
      </div>
      <label>
        状态：
        <select
          value={status}
          onChange={(e) => setStatus(e.target.value as '' | ExpiryStatus)}
        >
          <option value="">全部</option>
          {(Object.keys(STATUS_LABEL) as ExpiryStatus[]).map((s) => (
            <option key={s} value={s}>{STATUS_LABEL[s]}</option>
          ))}
        </select>
      </label>
      <table>
        <thead>
          <tr>
            <th>药品</th>
            <th>批次号</th>
            <th>规格</th>
            <th>有效期</th>
            <th>板数</th>
            <th>状态</th>
          </tr>
        </thead>
        <tbody>
          {items.map((item) => (
            <tr key={item.medicine.id}>
              <td>
                {item.medicine.name}
                {item.medicine.needsTag && <span className="needs-tag">待补标签</span>}
              </td>
              <td>{item.medicine.batchNo ?? '—'}</td>
              <td>{item.medicine.spec ?? '—'}</td>
              <td>{item.medicine.expiryDate ?? '—'}</td>
              <td className="pack-count">{packLabel(item)}</td>
              <td><StatusBadge status={item.resultStatus} /></td>
            </tr>
          ))}
          {items.length === 0 && <tr><td colSpan={6}>暂无药品数据</td></tr>}
        </tbody>
      </table>
    </section>
  )
}
