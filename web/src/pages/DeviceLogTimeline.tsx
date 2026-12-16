import { useEffect, useState } from 'react'
import type { DeviceLog } from '../types'
import { api } from '../api/client'

/** 设备日志时间线：按级别着色。 */
export function DeviceLogTimeline() {
  const [logs, setLogs] = useState<DeviceLog[]>([])
  const [level, setLevel] = useState('')

  useEffect(() => {
    api.listDeviceLogs(undefined, level || undefined)
      .then(setLogs)
      .catch(() => setLogs([]))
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
    </section>
  )
}
