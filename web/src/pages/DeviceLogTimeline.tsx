import { useEffect, useState } from 'react'
import type { RecognitionLog, RecognitionMode } from '../types'
import { api } from '../api/client'
import { MODE_LABEL, RECOGNITION_MODES } from '../api/recognitionMode'
import { StatusBadge } from '../components/StatusBadge'

const PAGE_SIZE = 20

/** 识别记录时间线：按 recognitionMode（nfc / vision / fallback）请求与筛选。 */
export function DeviceLogTimeline() {
  const [items, setItems] = useState<RecognitionLog[]>([])
  const [total, setTotal] = useState(0)
  const [mode, setMode] = useState<'' | RecognitionMode>('')
  const [page, setPage] = useState(0)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [reloadKey, setReloadKey] = useState(0)

  useEffect(() => {
    let cancelled = false
    setLoading(true)
    setError('')
    api
      .listRecognitions({
        recognitionMode: mode || undefined,
        page,
        size: PAGE_SIZE,
      })
      .then((res) => {
        if (cancelled) return
        setItems(res.items)
        setTotal(res.total)
      })
      .catch((e) => {
        if (cancelled) return
        setItems([])
        setTotal(0)
        setError(String(e))
      })
      .finally(() => {
        if (!cancelled) setLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [mode, page, reloadKey])

  const hasNext = (page + 1) * PAGE_SIZE < total

  return (
    <section>
      <h2>识别记录</h2>
      <label>
        识别通道：
        <select
          value={mode}
          onChange={(e) => {
            setMode(e.target.value as '' | RecognitionMode)
            setPage(0)
          }}
        >
          <option value="">全部</option>
          {RECOGNITION_MODES.map((m) => (
            <option key={m} value={m}>{MODE_LABEL[m]}</option>
          ))}
        </select>
      </label>
      {error ? (
        <div className="error">
          加载失败：{error}（请重试）
          <button type="button" onClick={() => setReloadKey((k) => k + 1)}>重试</button>
        </div>
      ) : (
        <>
          <ul className="timeline">
            {items.map((log) => (
              <li key={log.id}>
                <span className="log-time">{log.timestamp ?? '—'}</span>
                {log.recognitionMode && (
                  <span className={`log-mode log-mode-${log.recognitionMode}`}>
                    {MODE_LABEL[log.recognitionMode]}
                  </span>
                )}
                <span className="log-tag">{log.nfcUid ?? '—'}</span>
                <span>{log.packId ? `板 ${log.packId}` : ''}</span>
                {log.confidence !== null && log.confidence !== undefined && (
                  <span className="log-conf">置信 {log.confidence.toFixed(2)}</span>
                )}
                {log.resultStatus && <StatusBadge status={log.resultStatus} />}
              </li>
            ))}
            {items.length === 0 && !loading && <li>暂无识别记录</li>}
            {loading && <li>正在加载…</li>}
          </ul>
          <div className="pager">
            <span>共 {total} 条</span>
            <button
              type="button"
              disabled={page === 0}
              onClick={() => setPage((p) => Math.max(0, p - 1))}
            >
              上一页
            </button>
            <span>第 {page + 1} 页</span>
            <button type="button" disabled={!hasNext} onClick={() => setPage((p) => p + 1)}>
              下一页
            </button>
          </div>
        </>
      )}
    </section>
  )
}
