import { useEffect, useState } from 'react'
import type { MedicineSummary, Stats } from '../types'
import { api, errorMessage } from '../api/client'
import { calcStatus } from '../api/expiry'
import { StatusBadge } from '../components/StatusBadge'

/** 家庭库存看板：按批次展示板数，临期/过期高亮置顶。 */
export function InventoryDashboard() {
  const [medicines, setMedicines] = useState<MedicineSummary[]>([])
  const [stats, setStats] = useState<Stats | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  useEffect(() => {
    Promise.all([api.listMedicines(), api.getStats()])
      .then(([list, s]) => {
        const rank = { expired: 0, expiring: 1, unknown: 2, valid: 3 }
        list.sort((a, b) =>
          rank[statusOf(a)] - rank[statusOf(b)])
        setMedicines(list)
        setStats(s)
      })
      .catch((e) => setError(errorMessage(e)))
      .finally(() => setLoading(false))
  }, [])

  if (loading) return <section><p className="muted">加载中…</p></section>
  if (error) return <section><p className="error">加载失败：{error}（请重试）</p></section>

  return (
    <section>
      <h2>家庭库存</h2>
      <div className="overview">
        <span>批次 {stats?.total ?? '—'}</span>
        <span className="warn">临期 {stats?.expiring ?? '—'}</span>
        <span className="danger">过期 {stats?.expired ?? '—'}</span>
        <span>药板 {stats?.packTotal ?? '—'}</span>
      </div>
      <table>
        <thead>
          <tr>
            <th>药品</th>
            <th>规格</th>
            <th>有效期</th>
            <th>板数</th>
            <th>已开封</th>
            <th>状态</th>
          </tr>
        </thead>
        <tbody>
          {medicines.map((m) => (
            <tr key={m.id}>
              <td>
                {m.name}
                {m.needsTag && <span className="tag-hint">待补标签</span>}
              </td>
              <td>{m.spec ?? '—'}</td>
              <td>{m.expiryDate ?? '—'}</td>
              <td>共 {m.packCount} 板</td>
              <td>{m.openedPackCount}</td>
              <td><StatusBadge status={statusOf(m)} /></td>
            </tr>
          ))}
          {medicines.length === 0 && <tr><td colSpan={6}>暂无药品数据</td></tr>}
        </tbody>
      </table>
    </section>
  )
}

/** 服务端已按统一口径计算 resultStatus；缺失时前端按同一口径兜底。 */
function statusOf(m: MedicineSummary) {
  return m.resultStatus ?? calcStatus(m.expiryDate, new Date())
}
