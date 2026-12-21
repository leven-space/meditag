import { useState } from 'react'
import type { FormEvent } from 'react'
import { authApi, errorMessage } from '../api/client'
import type { MeResponse } from '../types'

type Mode = 'login' | 'register'

/** 家属登录/注册：手机号 + 短信验证码，无密码。 */
export function LoginPage({ onLoggedIn }: { onLoggedIn: (me: MeResponse) => void }) {
  const [mode, setMode] = useState<Mode>('login')
  const [phone, setPhone] = useState('')
  const [code, setCode] = useState('')
  const [nickname, setNickname] = useState('')
  const [familyName, setFamilyName] = useState('')
  const [sending, setSending] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [hint, setHint] = useState('')
  const [error, setError] = useState('')

  const switchMode = (next: Mode) => {
    setMode(next)
    setError('')
    setHint('')
  }

  const sendCode = async () => {
    if (!/^1[3-9]\d{9}$/.test(phone)) {
      setError('请输入正确的手机号')
      return
    }
    setSending(true)
    setError('')
    try {
      const res = await authApi.sendCode(phone, mode === 'register' ? 'register' : 'login')
      if (res.debugCode) {
        setCode(res.debugCode)
        setHint(`联调环境验证码：${res.debugCode}`)
      } else {
        setHint('验证码已发送，请查看短信')
      }
    } catch (e) {
      setError(errorMessage(e))
    } finally {
      setSending(false)
    }
  }

  const submit = async (event: FormEvent) => {
    event.preventDefault()
    if (!code.trim()) {
      setError('请输入验证码')
      return
    }
    setSubmitting(true)
    setError('')
    try {
      const me = mode === 'register'
        ? await authApi.register(phone, code.trim(), nickname.trim(), familyName.trim())
        : await authApi.login(phone, code.trim())
      onLoggedIn(me)
    } catch (e) {
      setError(errorMessage(e))
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <main>
      <header>
        <div className="brand">
          <img className="brand-logo" src="/logo-mark.png" alt="" />
          <div>
            <h1>安心药盒 · 家庭药品看板</h1>
            <p>用手机号登录，查看和管理家里的药品与设备</p>
          </div>
        </div>
      </header>

      <section className="auth-card">
        <div className="tabs">
          <button className={mode === 'login' ? 'tab active' : 'tab'} onClick={() => switchMode('login')}>
            登录
          </button>
          <button className={mode === 'register' ? 'tab active' : 'tab'} onClick={() => switchMode('register')}>
            注册
          </button>
        </div>

        <form onSubmit={submit} className="auth-form">
          <label className="field">
            <span>手机号</span>
            <input
              value={phone}
              onChange={(e) => setPhone(e.target.value.trim())}
              placeholder="11 位手机号"
              inputMode="numeric"
              maxLength={11}
              autoComplete="tel"
            />
          </label>

          {mode === 'register' && (
            <>
              <label className="field">
                <span>您的称呼</span>
                <input value={nickname} onChange={(e) => setNickname(e.target.value)} placeholder="如：小王" maxLength={20} />
              </label>
              <label className="field">
                <span>家庭名称</span>
                <input
                  value={familyName}
                  onChange={(e) => setFamilyName(e.target.value)}
                  placeholder="如：我的家（可不填）"
                  maxLength={30}
                />
              </label>
            </>
          )}

          <label className="field">
            <span>短信验证码</span>
            <div className="inline">
              <input
                value={code}
                onChange={(e) => setCode(e.target.value.replace(/\D/g, '').slice(0, 6))}
                placeholder="6 位数字"
                inputMode="numeric"
                maxLength={6}
              />
              <button type="button" className="btn secondary" onClick={sendCode} disabled={sending}>
                {sending ? '发送中…' : '获取验证码'}
              </button>
            </div>
          </label>

          {hint && <p className="hint">{hint}</p>}
          {error && <p className="error">{error}</p>}

          <button type="submit" className="btn primary" disabled={submitting}>
            {submitting ? '请稍候…' : mode === 'register' ? '注册并创建家庭' : '登录'}
          </button>
        </form>
      </section>
    </main>
  )
}
