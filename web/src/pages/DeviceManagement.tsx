import { useEffect, useState } from 'react'
import { devicesApi, errorMessage } from '../api/client'
import { UI_UX_STAGE } from '../stage'
import type { Device, PairingCode } from '../types'

function fmt(value?: string): string {
  if (!value) return '—'
  const d = new Date(value)
  if (Number.isNaN(d.getTime())) return value
  return d.toLocaleString('zh-CN', { hour12: false })
}

/** 设备管理：生成配对码给老人输入、查看在线状态、改名、吊销/解绑。 */
export function DeviceManagement() {
  const [devices, setDevices] = useState<Device[]>([])
  const [pairingCode, setPairingCode] = useState<PairingCode | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  const load = () => {
    setLoading(true)
    devicesApi
      .list()
      .then(setDevices)
      .catch((e) => setError(errorMessage(e)))
      .finally(() => setLoading(false))
  }

  useEffect(() => {
    load()
  }, [])

  const createCode = async () => {
    setError('')
    try {
      setPairingCode(await devicesApi.createPairingCode())
    } catch (e) {
      setError(errorMessage(e))
    }
  }

  const rename = async (device: Device) => {
    const name = window.prompt('给设备起个名字', device.name)
    if (!name || !name.trim()) return
    try {
      await devicesApi.rename(device.id, name.trim())
      load()
    } catch (e) {
      setError(errorMessage(e))
    }
  }

  const revoke = async (device: Device) => {
    if (!window.confirm(`确定解绑「${device.name}」吗？解绑后这台设备需要重新配对。`)) return
    try {
      await devicesApi.revoke(device.id)
      load()
    } catch (e) {
      setError(errorMessage(e))
    }
  }

  return (
    <section>
      <h2>设备管理</h2>
      <p className="muted">
        {UI_UX_STAGE
          ? '老人不需要注册登录；UI/UX 开发阶段已关闭设备注册与配对码生成，仅保留设备列表。'
          : '老人不需要注册登录。点「添加设备」生成 6 位数字，让老人在这台手机上输入一次即可。'}
      </p>

      <div className="row">
        {!UI_UX_STAGE && <button className="btn primary" onClick={createCode}>添加设备</button>}
        <button className="btn secondary" onClick={load}>刷新</button>
      </div>

      {UI_UX_STAGE && (
        <p className="stage-inline-note">UI/UX 开发阶段：设备注册（添加设备 / 生成配对码）已关闭。</p>
      )}

      {!UI_UX_STAGE && pairingCode && (
        <div className="pairing-code">
          <p>把这 6 位数字告诉老人，10 分钟内有效：</p>
          <strong>{pairingCode.code}</strong>
          <p className="muted">过期时间：{fmt(pairingCode.expiresAt)}</p>
        </div>
      )}

      {error && <p className="error">{error}</p>}

      {loading ? (
        <p className="muted">加载中…</p>
      ) : devices.length === 0 ? (
        <p className="muted">还没有绑定设备</p>
      ) : (
        <table>
          <thead>
            <tr>
              <th>设备</th>
              <th>型号</th>
              <th>状态</th>
              <th>最近活跃</th>
              <th>操作</th>
            </tr>
          </thead>
          <tbody>
            {devices.map((d) => (
              <tr key={d.id}>
                <td>{d.name}</td>
                <td>{d.model ?? '—'}</td>
                <td>{d.status === 'active' ? '已绑定' : d.status === 'revoked' ? '已解绑' : d.status}</td>
                <td>{fmt(d.lastSeenAt)}</td>
                <td className="actions">
                  <button className="btn small" onClick={() => rename(d)}>改名</button>
                  <button className="btn small danger" onClick={() => revoke(d)}>解绑</button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
    </section>
  )
}
