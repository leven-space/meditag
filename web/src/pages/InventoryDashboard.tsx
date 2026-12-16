import { useEffect, useState } from 'react'
import type { Medicine, Stats } from '../types'
import { api } from '../api/client'
import { calcStatus } from '../api/expiry'
import { StatusBadge } from '../components/StatusBadge'

/** 家庭库存看板：临期/过期高亮置顶。 */
export function InventoryDashboard() {
  const [medicines, setMedicines] = useState<Medicine[]>([])
  const [stats, setStats] = useState<Stats | null>(null)
  const [error, setError] = useState('')

  useEffect(() => {
    Promise.all([api.listMedicines(), api.getStats()])
      .then(([list, s]) => {
        // 临期/过期排前面
        const rank = { expired: 0, expiring: 1, unknown: 2, valid: 3 }
        list.sort((a, b) =>
          rank[calcStatus(a.expiryDate, new Date())] - rank[calcStatus(b.expiryDate, new Date())])
        setMedicines(list)
        setStats(s)
      })
      .catch((e) => setError(String(e)))
  }, [])

  if (error) return <div className="error">加载失败：{error}（请重试）</div>

  return (
    <section>
      <h2>家庭库存</h2>
      <div className="overview">
        <span>总计 {stats?.total ?? '—'}</span>
        <span className="warn">临期 {stats?.expiring ?? '—'}</span>
        <span className="danger">过期 {stats?.expired ?? '—'}</span>
      </div>
      <table>
        <thead><tr><th>药品</th><th>规格</th><th>有效期</th><th>状态</th></tr></thead>
        <tbody>
          {medicines.map((m) => (
            <tr key={m.id}>
              <td>{m.name}</td>
              <td>{m.spec ?? '—'}</td>
              <td>{m.expiryDate ?? '—'}</td>
              <td><StatusBadge status={calcStatus(m.expiryDate, new Date())} /></td>
            </tr>
          ))}
          {medicines.length === 0 && <tr><td colSpan={4}>暂无药品数据</td></tr>}
        </tbody>
      </table>
    </section>
  )
}
