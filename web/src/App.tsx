import { useEffect, useState } from 'react'
import { authApi, familiesApi, errorMessage, UnauthorizedError } from './api/client'
import { InventoryDashboard } from './pages/InventoryDashboard'
import { DeviceLogTimeline } from './pages/DeviceLogTimeline'
import { DeviceManagement } from './pages/DeviceManagement'
import { AdminConfig } from './pages/AdminConfig'
import { LoginPage } from './pages/LoginPage'
import { UI_UX_STAGE } from './stage'
import type { MeResponse } from './types'

type Tab = 'inventory' | 'logs' | 'devices' | 'admin'

export default function App() {
  const [me, setMe] = useState<MeResponse | null>(null)
  const [loading, setLoading] = useState(true)
  const [tab, setTab] = useState<Tab>('inventory')
  const [error, setError] = useState('')
  const [reloadKey, setReloadKey] = useState(0)

  useEffect(() => {
    setLoading(true)
    authApi
      .me()
      .then((next) => {
        setMe(next)
        setError('')
      })
      .catch((e) => {
        if (!(e instanceof UnauthorizedError)) setError(errorMessage(e))
        setMe(null)
      })
      .finally(() => setLoading(false))
  }, [reloadKey])

  if (loading) {
    return (
      <main>
        <p className="muted">正在检查登录状态…</p>
      </main>
    )
  }

  if (!me) {
    // UI/UX 开发阶段：登录页已关闭，未拿到后端预览会话时只提示检查后端开关，不展示登录/注册表单
    if (UI_UX_STAGE) {
      return (
        <main>
          <section className="auth-card stage-card">
            <h2>UI/UX 开发阶段 · 登录已关闭</h2>
            <p className="muted">网页端直接以默认管理员身份进入，无需登录；设备注册入口已关闭。</p>
            <p className="muted">
              未获取到预览会话，请确认后端以 <code>MEDITAG_UIUX_STAGE=true</code> 启动后重试。
            </p>
            {error && <p className="error-inline">{error}</p>}
            <div className="row">
              <button className="btn primary" onClick={() => setReloadKey((k) => k + 1)}>重试</button>
            </div>
          </section>
        </main>
      )
    }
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
        <div className="brand">
          <img className="brand-logo" src="/logo-mark.png" alt="" />
          <div>
            <h1>安心药盒 · 家庭药品看板</h1>
            <p>
              {me.user.nickname ?? '家人'}（{me.user.phone}）
            </p>
          </div>
        </div>
        {UI_UX_STAGE ? (
          <span className="stage-badge">UI/UX 开发阶段 · 登录已关闭</span>
        ) : (
          <button className="btn secondary" onClick={logout}>退出登录</button>
        )}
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
