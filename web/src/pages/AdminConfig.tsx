import { useEffect, useState } from 'react'
import { adminApi, errorMessage } from '../api/client'
import type {
  AdminConfigSnapshot,
  AuditLog,
  ConfigItem,
  SecretItem,
  SecretTestResult,
} from '../types'

const ACTION_LABELS: Record<string, string> = {
  CONFIG_UPDATE: '修改配置',
  SECRET_CREATE: '录入密钥',
  SECRET_UPDATE: '修改密钥',
  SECRET_DELETE: '删除密钥',
}

const SOURCE_LABELS: Record<string, string> = {
  database: '数据库覆盖',
  environment: '环境变量/默认',
  none: '未配置',
}

function fmt(value?: string): string {
  if (!value) return '—'
  const d = new Date(value)
  if (Number.isNaN(d.getTime())) return value
  return d.toLocaleString('zh-CN', { hour12: false })
}

/** 管理后台配置中心：密钥管理、热更新配置、环境变量只读清单与审计记录。 */
export function AdminConfig() {
  const [snapshot, setSnapshot] = useState<AdminConfigSnapshot | null>(null)
  const [audits, setAudits] = useState<AuditLog[]>([])
  const [drafts, setDrafts] = useState<Record<string, string>>({})
  const [secretInputs, setSecretInputs] = useState<Record<string, string>>({})
  const [testResults, setTestResults] = useState<Record<string, SecretTestResult>>({})
  const [loading, setLoading] = useState(true)
  const [savingKey, setSavingKey] = useState('')
  const [busySecret, setBusySecret] = useState('')
  const [error, setError] = useState('')
  const [notice, setNotice] = useState('')

  const applySnapshot = (config: AdminConfigSnapshot, logs: AuditLog[]) => {
    setSnapshot(config)
    setAudits(logs)
    const nextDrafts: Record<string, string> = {}
    config.items.forEach((item) => {
      nextDrafts[item.key] = item.value
    })
    setDrafts(nextDrafts)
  }

  const refresh = async () => {
    const [config, logs] = await Promise.all([adminApi.config(), adminApi.audit(50)])
    applySnapshot(config, logs)
  }

  useEffect(() => {
    setLoading(true)
    Promise.all([adminApi.config(), adminApi.audit(50)])
      .then(([config, logs]) => applySnapshot(config, logs))
      .catch((e) => setError(errorMessage(e)))
      .finally(() => setLoading(false))
  }, [])

  const saveItem = async (item: ConfigItem) => {
    const value = drafts[item.key] ?? ''
    setSavingKey(item.key)
    setError('')
    setNotice('')
    try {
      const updated = await adminApi.updateConfig(item.key, value)
      await refresh()
      setNotice(`已保存「${item.label}」，立即生效`)
      setDrafts((prev) => ({ ...prev, [updated.key]: updated.value }))
    } catch (e) {
      setError(errorMessage(e))
    } finally {
      setSavingKey('')
    }
  }

  const saveSecret = async (secret: SecretItem) => {
    const value = (secretInputs[secret.key] ?? '').trim()
    if (!value) {
      setError('请输入要保存的密钥值')
      return
    }
    setBusySecret(`${secret.key}:save`)
    setError('')
    setNotice('')
    try {
      const updated = await adminApi.setSecret(secret.key, value)
      setSecretInputs((prev) => ({ ...prev, [secret.key]: '' }))
      await refresh()
      setNotice(`已保存「${secret.label}」，当前掩码 ${updated.masked ?? ''}`)
    } catch (e) {
      setError(errorMessage(e))
    } finally {
      setBusySecret('')
    }
  }

  const deleteSecret = async (secret: SecretItem) => {
    if (!window.confirm(`确定删除「${secret.label}」吗？删除后若环境变量有兜底会回退到环境变量。`)) return
    setBusySecret(`${secret.key}:delete`)
    setError('')
    setNotice('')
    try {
      await adminApi.deleteSecret(secret.key)
      setTestResults((prev) => {
        const next = { ...prev }
        delete next[secret.key]
        return next
      })
      await refresh()
      setNotice(`已删除「${secret.label}」`)
    } catch (e) {
      setError(errorMessage(e))
    } finally {
      setBusySecret('')
    }
  }

  const testSecret = async (secret: SecretItem) => {
    setBusySecret(`${secret.key}:test`)
    setError('')
    setNotice('')
    try {
      const result = await adminApi.testSecret(secret.key)
      setTestResults((prev) => ({ ...prev, [secret.key]: result }))
    } catch (e) {
      setError(errorMessage(e))
    } finally {
      setBusySecret('')
    }
  }

  if (loading) {
    return (
      <section>
        <h2>配置中心</h2>
        <p className="muted">加载中…</p>
      </section>
    )
  }

  if (error && !snapshot) {
    return (
      <section>
        <h2>配置中心</h2>
        <p className="error">加载失败：{error}</p>
      </section>
    )
  }

  if (!snapshot) return null

  const groups = Array.from(new Set(snapshot.items.map((item) => item.group)))

  return (
    <>
      <section>
        <h2>配置中心</h2>
        <p className="muted">
          仅管理员可见。配置改完立即生效；密钥使用 AES-GCM 加密落库，界面与审计只显示掩码，绝不回显明文。
        </p>
        {error && <p className="error-inline">{error}</p>}
        {notice && <p className="hint">{notice}</p>}
      </section>

      <section>
        <h2>密钥管理</h2>
        {snapshot.secrets.map((secret) => {
          const result = testResults[secret.key]
          const sourceClass = secret.source === 'database'
            ? 'badge-valid'
            : secret.source === 'environment' ? 'badge-expiring' : 'badge-unknown'
          return (
            <div className="secret-card" key={secret.key}>
              <div className="secret-head">
                <strong>{secret.label}</strong>
                <span className={`badge ${sourceClass}`}>{SOURCE_LABELS[secret.source] ?? secret.source}</span>
              </div>
              <p className="muted">{secret.description}</p>
              <p>
                当前值：<code>{secret.masked ?? '未配置'}</code>
                {secret.updatedAt && (
                  <span className="muted">
                    （{fmt(secret.updatedAt)} 更新{secret.updatedBy ? `，${secret.updatedBy}` : ''}）
                  </span>
                )}
              </p>
              <div className="inline">
                <input
                  type="password"
                  value={secretInputs[secret.key] ?? ''}
                  onChange={(e) => setSecretInputs((prev) => ({ ...prev, [secret.key]: e.target.value }))}
                  placeholder="输入新的 API Key（保存后不再回显）"
                  autoComplete="new-password"
                />
                <button
                  className="btn primary"
                  onClick={() => saveSecret(secret)}
                  disabled={busySecret === `${secret.key}:save`}
                >
                  {busySecret === `${secret.key}:save` ? '保存中…' : '保存密钥'}
                </button>
                <button
                  className="btn secondary"
                  onClick={() => testSecret(secret)}
                  disabled={!secret.configured || busySecret === `${secret.key}:test`}
                >
                  {busySecret === `${secret.key}:test` ? '测试中…' : '测试连通性'}
                </button>
                <button
                  className="btn danger"
                  onClick={() => deleteSecret(secret)}
                  disabled={secret.source !== 'database' || busySecret === `${secret.key}:delete`}
                >
                  删除
                </button>
              </div>
              {secret.source === 'environment' && (
                <p className="muted">当前来自环境变量 {secret.envVar}；录入后将优先使用加密落库的密钥。</p>
              )}
              {result && (
                <p className={result.ok ? 'hint' : 'error-inline'}>
                  {result.ok ? '连通成功：' : '连通失败：'}{result.message}
                  {`（耗时 ${result.latencyMs} ms${result.httpStatus ? `，HTTP ${result.httpStatus}` : ''}）`}
                </p>
              )}
            </div>
          )
        })}
      </section>

      <section>
        <h2>可改配置（热生效）</h2>
        {groups.map((group) => (
          <div className="config-group" key={group}>
            <h3>{group}</h3>
            {snapshot.items
              .filter((item) => item.group === group)
              .map((item) => (
                <div className="config-row" key={item.key}>
                  <div className="config-meta">
                    <div className="config-title">
                      <strong>{item.label}</strong>
                      <span className="config-key">{item.key}</span>
                      <span className={`badge ${item.source === 'database' ? 'badge-valid' : 'badge-unknown'}`}>
                        {SOURCE_LABELS[item.source] ?? item.source}
                      </span>
                      {item.hotReload && <span className="badge badge-valid">热生效</span>}
                    </div>
                    <p className="muted">
                      {item.description}
                      {item.envVar ? `（环境变量兜底：${item.envVar}）` : ''}
                    </p>
                  </div>
                  <div className="config-control">
                    {item.type === 'BOOLEAN' ? (
                      <select
                        value={drafts[item.key] ?? item.value}
                        onChange={(e) => setDrafts((prev) => ({ ...prev, [item.key]: e.target.value }))}
                      >
                        <option value="true">开启 (true)</option>
                        <option value="false">关闭 (false)</option>
                      </select>
                    ) : (
                      <input
                        type={item.sensitive ? 'password' : 'text'}
                        value={drafts[item.key] ?? item.value}
                        onChange={(e) => setDrafts((prev) => ({ ...prev, [item.key]: e.target.value }))}
                      />
                    )}
                    <button
                      className="btn small primary"
                      onClick={() => saveItem(item)}
                      disabled={
                        savingKey === item.key || (drafts[item.key] ?? item.value) === item.value
                      }
                    >
                      {savingKey === item.key ? '保存中…' : '保存'}
                    </button>
                  </div>
                </div>
              ))}
          </div>
        ))}
      </section>

      <section>
        <h2>仍走环境变量 / 启动配置的项（只读）</h2>
        <p className="muted">这些项涉及启动顺序、主密钥隔离或安全调试开关，故意不开放到界面。</p>
        <table>
          <thead>
            <tr>
              <th>环境变量 / 配置</th>
              <th>说明</th>
              <th>为什么只能走环境变量</th>
            </tr>
          </thead>
          <tbody>
            {snapshot.envOnly.map((item) => (
              <tr key={item.envVar}>
                <td><code>{item.envVar}</code></td>
                <td>{item.label}</td>
                <td>{item.reason}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </section>

      <section>
        <h2>审计记录</h2>
        <p className="muted">记录谁在什么时候改了什么；敏感值只记录掩码。</p>
        {audits.length === 0 ? (
          <p className="muted">暂无审计记录</p>
        ) : (
          <table>
            <thead>
              <tr>
                <th>时间</th>
                <th>操作人</th>
                <th>动作</th>
                <th>目标</th>
                <th>变更前</th>
                <th>变更后</th>
              </tr>
            </thead>
            <tbody>
              {audits.map((log) => (
                <tr key={log.id}>
                  <td>{fmt(log.createdAt)}</td>
                  <td>{log.actorName ?? '—'}（{log.actorPhone ?? log.actorUserId ?? '—'}）</td>
                  <td>{ACTION_LABELS[log.action] ?? log.action}</td>
                  <td><code>{log.target ?? '—'}</code></td>
                  <td><code>{log.oldValueMasked ?? '—'}</code></td>
                  <td><code>{log.newValueMasked ?? '—'}</code></td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </section>
    </>
  )
}
