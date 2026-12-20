import { useEffect, useState } from 'react'
import { authApi, familiesApi, errorMessage, UnauthorizedError } from './api/client'
import { InventoryDashboard } from './pages/InventoryDashboard'
import { DeviceLogTimeline } from './pages/DeviceLogTimeline'
import { DeviceManagement } from './pages/DeviceManagement'
import { AdminConfig } from './pages/AdminConfig'
import { LoginPage } from './pages/LoginPage'
import type { MeResponse } from './types'

type Tab = 'inventory' | 'logs' | 'devices' | 'admin'

export default function App() {
  const [me, setMe] = useState<MeResponse | null>(null)
  const [loading, setLoading] = useState(true)
  const [tab, setTab] = useState<Tab>('inventory')
  const [error, setError] = useState('')

  useEffect(() => {
    authApi
      .me()
      .then(setMe)
      .catch((e) => {
        if (!(e instanceof UnauthorizedError)) setError(errorMessage(e))
        setMe(null)
      })
      .finally(() => setLoading(false))
  }, [])

  if (loading) {
    return (
      <main>
        <p className="muted">正在检查登录状态…</p>
      </main>
    )
  }

  if (!me) {
    return (
      <>
        {error && <p className="error">{error}</p>}
        <LoginPage onLoggedIn={setMe} />
      </>
    )
  }

  const logout = async () => {
    try {
      await authApi.logout()
    } catch {
      // 会话可能已失效，直接回到登录页
    }
    setMe(null)
  }

  const switchFamily = async (id: string) => {
    if (id === me.currentFamilyId) return
    try {
      setMe(await familiesApi.switch(id))
      setError('')
    } catch (e) {
      setError(errorMessage(e))
    }
  }

  const createFamily = async () => {
    const name = window.prompt('新家庭名称', '父母家')
    if (!name || !name.trim()) return
    try {
      await familiesApi.create(name.trim())
      setMe(await authApi.me())
      setError('')
    } catch (e) {
      setError(errorMessage(e))
    }
  }

  return (
    <main>
      <header className="topbar">
        <div>
          <h1>安心药盒 · 家庭药品看板</h1>
          <p>
            {me.user.nickname ?? '家人'}（{me.user.phone}）
          </p>
        </div>
        <button className="btn secondary" onClick={logout}>退出登录</button>
      </header>

      <div className="family-bar">
        <label>
          当前家庭：
          <select value={me.currentFamilyId ?? ''} onChange={(e) => switchFamily(e.target.value)}>
            {me.families.map((f) => (
              <option key={f.id} value={f.id}>{f.name}</option>
            ))}
          </select>
        </label>
        <button className="btn small" onClick={createFamily}>新建家庭</button>
      </div>

      <nav className="tabs">
        <button className={tab === 'inventory' ? 'tab active' : 'tab'} onClick={() => setTab('inventory')}>
          库存
        </button>
        <button className={tab === 'logs' ? 'tab active' : 'tab'} onClick={() => setTab('logs')}>
          设备日志
        </button>
        <button className={tab === 'devices' ? 'tab active' : 'tab'} onClick={() => setTab('devices')}>
          设备管理
        </button>
        {me.user.admin && (
          <button className={tab === 'admin' ? 'tab active' : 'tab'} onClick={() => setTab('admin')}>
            配置中心
          </button>
        )}
      </nav>

      {error && <p className="error">{error}</p>}

      {/* key 用当前家庭，切换后强制重新拉取，避免看到上一个家庭的数据 */}
      {tab === 'inventory' && <InventoryDashboard key={me.currentFamilyId ?? 'none'} />}
      {tab === 'logs' && <DeviceLogTimeline key={me.currentFamilyId ?? 'none'} />}
      {tab === 'devices' && <DeviceManagement key={me.currentFamilyId ?? 'none'} />}
      {tab === 'admin' && me.user.admin && <AdminConfig />}
    </main>
  )
}
