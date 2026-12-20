import { useEffect, useState } from 'react'
import type { DeviceLog } from '../types'
import { api, errorMessage } from '../api/client'

/** 设备日志时间线：按级别着色，筛选参数与契约 camelCase 一致。 */
export function DeviceLogTimeline() {
  const [logs, setLogs] = useState<DeviceLog[]>([])
  const [level, setLevel] = useState('')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  useEffect(() => {
    setLoading(true)
    setError('')
    api.listDeviceLogs(undefined, level || undefined)
      .then(setLogs)
      .catch((e) => setError(errorMessage(e)))
      .finally(() => setLoading(false))
  }, [level])

  return (
    <section>
      <h2>设备日志</h2>
      <label>
        级别：
        <select value={level} onChange={(e) => setLevel(e.target.value)}>
          <option value="">全部</option>
          <option value="INFO">INFO</option>
          <option value="WARN">WARN</option>
          <option value="ERROR">ERROR</option>
        </select>
      </label>
      {loading ? (
        <p className="muted">加载中…</p>
      ) : error ? (
        <p className="error">加载失败：{error}</p>
      ) : (
        <ul className="timeline">
          {logs.map((log) => (
            <li key={log.id} className={`log-${log.level.toLowerCase()}`}>
              <span className="log-time">{log.timestamp ?? '—'}</span>
              <span className="log-tag">{log.event ?? log.level}</span>
              <span>{log.message ?? ''}</span>
            </li>
          ))}
          {logs.length === 0 && <li>暂无日志</li>}
        </ul>
      )}
    </section>
  )
}
