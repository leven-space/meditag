import { useEffect, useMemo, useState } from 'react'
import type { DeviceLog, LogLevel, RecognitionMode } from '../types'
import { api } from '../api/client'
import {
  FILTERABLE_MODES,
  MODE_LABEL,
  filterLogsByMode,
  modeOfEvent,
} from '../api/recognitionMode'

/** 设备日志时间线：按级别着色，并可按识别通道（nfc / vision）筛选。 */
export function DeviceLogTimeline() {
  const [logs, setLogs] = useState<DeviceLog[]>([])
  const [level, setLevel] = useState<'' | LogLevel>('')
  const [mode, setMode] = useState<'' | RecognitionMode>('')

  useEffect(() => {
    api.listDeviceLogs({ level: level || undefined })
      .then(setLogs)
      .catch(() => setLogs([]))
  }, [level])

  const visible = useMemo(() => filterLogsByMode(logs, mode), [logs, mode])

  return (
    <section>
      <h2>设备日志</h2>
      <label>
        级别：
        <select
          value={level}
          onChange={(e) => setLevel(e.target.value as '' | LogLevel)}
        >
          <option value="">全部</option>
          <option value="INFO">INFO</option>
          <option value="WARN">WARN</option>
          <option value="ERROR">ERROR</option>
        </select>
      </label>
      <label>
        识别通道：
        <select
          value={mode}
          onChange={(e) => setMode(e.target.value as '' | RecognitionMode)}
        >
          <option value="">全部</option>
          {FILTERABLE_MODES.map((m) => (
            <option key={m} value={m}>{MODE_LABEL[m]}</option>
          ))}
        </select>
      </label>
      <ul className="timeline">
        {visible.map((log) => {
          const logMode = modeOfEvent(log.event)
          return (
            <li key={log.id} className={`log-${log.level.toLowerCase()}`}>
              <span className="log-time">{log.timestamp ?? '—'}</span>
              <span className="log-tag">{log.event ?? log.level}</span>
              {logMode && (
                <span className={`log-mode log-mode-${logMode}`}>
                  {MODE_LABEL[logMode]}
                </span>
              )}
              <span>{log.message ?? ''}</span>
            </li>
          )
        })}
        {visible.length === 0 && <li>暂无日志</li>}
      </ul>
    </section>
  )
}
