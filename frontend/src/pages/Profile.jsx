import { useEffect, useRef, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { api } from '../api'
import { useAuth } from '../auth'
import { PASSWORD_RULES } from './Register'
import { Avatar, btn, btnGhost, Card, Emoji, ErrorText, fmtDateTime, input } from '../ui'

export default function Profile() {
  const { user, setUser, logout } = useAuth()
  const navigate = useNavigate()
  const fileInputRef = useRef(null)

  const [msg, setMsg] = useState('')
  const [error, setError] = useState('')
  const [photoBusy, setPhotoBusy] = useState(false)
  const [posts, setPosts] = useState([])

  // Change password flow state
  const [showPasswordSection, setShowPasswordSection] = useState(false)
  const [step, setStep] = useState('passwords') // 'passwords' | 'otp'
  const [currentPassword, setCurrentPassword] = useState('')
  const [newPassword, setNewPassword] = useState('')
  const [confirmPassword, setConfirmPassword] = useState('')
  const [otp, setOtp] = useState('')
  const [showCurrentPassword, setShowCurrentPassword] = useState(false)
  const [showNewPassword, setShowNewPassword] = useState(false)
  const [showConfirmPassword, setShowConfirmPassword] = useState(false)
  const [pwError, setPwError] = useState('')
  const [pwMsg, setPwMsg] = useState('')
  const [pwBusy, setPwBusy] = useState(false)
  const [successModal, setSuccessModal] = useState(false)

  useEffect(() => {
    if (user?.id) {
      api.get(`/api/posts?userId=${user.id}&size=10`).then((r) => setPosts(r.items)).catch(() => {})
    }
  }, [user?.id])

  // Profile photo upload
  async function onPhotoSelected(e) {
    const file = e.target.files?.[0]
    if (!file) return
    setError('')
    setMsg('')
    setPhotoBusy(true)
    try {
      const fd = new FormData()
      fd.append('image', file)
      const updated = await api.upload('/api/users/me/photo', fd)
      setUser(updated)
      setMsg('Profile photo updated.')
    } catch (err) {
      setError(err.message)
    } finally {
      setPhotoBusy(false)
      if (fileInputRef.current) fileInputRef.current.value = ''
    }
  }

  // Profile photo removal
  async function removePhoto() {
    setError('')
    setMsg('')
    setPhotoBusy(true)
    try {
      const updated = await api.del('/api/users/me/photo')
      setUser(updated)
      setMsg('Profile photo removed.')
    } catch (err) {
      setError(err.message)
    } finally {
      setPhotoBusy(false)
    }
  }

  const newPasswordRulesPass = PASSWORD_RULES.every((r) => r.test(newPassword))
  const passwordsMatch = newPassword.length > 0 && newPassword === confirmPassword
  const canRequestOtp = currentPassword.length > 0 && newPasswordRulesPass && passwordsMatch

  // Step 1: Request OTP
  async function handleRequestOtp(e) {
    e.preventDefault()
    if (!canRequestOtp) return
    setPwError('')
    setPwMsg('')
    setPwBusy(true)
    try {
      const res = await api.post('/api/users/me/password/request-otp', {
        currentPassword,
        newPassword,
      })
      setPwMsg(res.message || 'A 6-digit verification code has been sent to your email.')
      setStep('otp')
    } catch (err) {
      setPwError(err.message)
    } finally {
      setPwBusy(false)
    }
  }

  // Step 2: Confirm OTP & Change Password
  async function handleConfirmPassword(e) {
    e.preventDefault()
    if (!/^[0-9]{6}$/.test(otp.trim())) {
      setPwError('Please enter a valid 6-digit verification code.')
      return
    }
    setPwError('')
    setPwMsg('')
    setPwBusy(true)
    try {
      await api.put('/api/users/me/password', {
        currentPassword,
        newPassword,
        otp: otp.trim(),
      })
      setSuccessModal(true)
      setTimeout(async () => {
        await logout()
        navigate('/login', {
          replace: true,
          state: { notice: 'Password changed successfully. Please sign in with your new password.' },
        })
      }, 3500)
    } catch (err) {
      setPwError(err.message)
      setPwBusy(false)
    }
  }

  function resetPasswordForm() {
    setShowPasswordSection(false)
    setStep('passwords')
    setCurrentPassword('')
    setNewPassword('')
    setConfirmPassword('')
    setOtp('')
    setPwError('')
    setPwMsg('')
  }

  return (
    <div className="max-w-2xl mx-auto space-y-6">
      <h1 className="text-2xl font-bold">👤 Profile</h1>

      {/* Success Popup Modal */}
      {successModal && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 px-4">
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="success-popup-title"
            className="w-full max-w-sm rounded-xl bg-white p-6 shadow-2xl text-center space-y-4"
          >
            <div className="mx-auto flex h-14 w-14 items-center justify-center rounded-full bg-emerald-100 text-3xl text-emerald-600 font-bold">
              ✓
            </div>
            <div>
              <h2 id="success-popup-title" className="text-lg font-bold text-slate-900">
                Password Changed Successfully!
              </h2>
              <p className="mt-1 text-sm text-slate-600">
                Your verification code has been confirmed and your new password is set.
              </p>
            </div>
            <div className="rounded-lg bg-emerald-50 border border-emerald-200 p-2.5 text-xs font-medium text-emerald-800">
              Signing out and redirecting to sign in page…
            </div>
          </div>
        </div>
      )}
      {msg && <p role="status" className="text-sm text-emerald-700 bg-emerald-50 border border-emerald-200 rounded p-2.5">{msg}</p>}
      <ErrorText>{error}</ErrorText>

      {/* User Details & Photo Card */}
      <Card title="Account Details">
        <div className="flex flex-col sm:flex-row items-center sm:items-start gap-6 py-2">
          {/* Avatar and photo actions */}
          <div className="flex flex-col items-center gap-2 shrink-0">
            <Avatar
              userId={user.id}
              hasProfileImage={user.hasProfileImage}
              name={user.fullName}
              className="h-24 w-24 text-3xl shadow-sm border border-slate-200"
            />
            <input
              ref={fileInputRef}
              type="file"
              accept="image/png,image/jpeg,image/webp,image/gif"
              className="hidden"
              onChange={onPhotoSelected}
            />
            <div className="flex flex-col gap-1 w-full">
              <button
                type="button"
                disabled={photoBusy}
                onClick={() => fileInputRef.current?.click()}
                className={btnGhost + ' text-xs py-1 px-2.5 w-full text-center'}
              >
                {photoBusy ? 'Uploading…' : user.hasProfileImage ? '📷 Change photo' : '📷 Upload photo'}
              </button>
              {user.hasProfileImage && (
                <button
                  type="button"
                  disabled={photoBusy}
                  onClick={removePhoto}
                  className="text-xs text-rose-600 hover:underline py-0.5 text-center"
                >
                  Remove photo
                </button>
              )}
            </div>
          </div>

          {/* Read-only User Information */}
          <div className="flex-1 w-full space-y-3">
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 text-sm">
              <div className="rounded bg-slate-50 p-3 border border-slate-200">
                <span className="block text-xs font-semibold text-slate-500 uppercase tracking-wider">Full Name</span>
                <span className="font-semibold text-slate-900">{user.fullName}</span>
              </div>
              <div className="rounded bg-slate-50 p-3 border border-slate-200">
                <span className="block text-xs font-semibold text-slate-500 uppercase tracking-wider">Role</span>
                <span className="font-semibold text-slate-900">{user.role}</span>
              </div>
              <div className="rounded bg-slate-50 p-3 border border-slate-200">
                <span className="block text-xs font-semibold text-slate-500 uppercase tracking-wider">Email Address</span>
                <span className="font-medium text-slate-800 break-all">{user.email}</span>
              </div>
              <div className="rounded bg-slate-50 p-3 border border-slate-200">
                <span className="block text-xs font-semibold text-slate-500 uppercase tracking-wider">Mobile Number</span>
                <span className="font-mono text-slate-800">{user.phone || 'Not provided'}</span>
              </div>
            </div>

            <div className="flex flex-wrap items-center justify-between gap-2 pt-2 border-t border-slate-100">
              <p className="text-xs text-slate-500">
                Account name and contact details are managed by your administrator.
              </p>
              <button
                type="button"
                onClick={() => {
                  if (showPasswordSection) {
                    resetPasswordForm()
                  } else {
                    setShowPasswordSection(true)
                  }
                }}
                className={btn}
              >
                <Emoji>🔑</Emoji> {showPasswordSection ? 'Close Password Form' : 'Change Password'}
              </button>
            </div>
          </div>
        </div>
      </Card>

      {/* Change Password Card */}
      {showPasswordSection && (
        <Card title="🔑 Change Password">
          {pwMsg && (
            <p role="status" className="mb-3 text-sm text-emerald-700 bg-emerald-50 border border-emerald-200 rounded p-2.5">
              {pwMsg}
            </p>
          )}
          {pwError && <p role="alert" className="mb-3 text-sm text-rose-700">{pwError}</p>}

          {step === 'passwords' ? (
            <form onSubmit={handleRequestOtp} className="space-y-4">
              <div>
                <label className="block text-sm font-medium" htmlFor="current-pw">
                  Current password
                </label>
                <div className="relative mt-1">
                  <input
                    id="current-pw"
                    type={showCurrentPassword ? 'text' : 'password'}
                    required
                    value={currentPassword}
                    onChange={(e) => setCurrentPassword(e.target.value)}
                    className={input + ' w-full pr-16'}
                  />
                  <button
                    type="button"
                    onClick={() => setShowCurrentPassword((s) => !s)}
                    aria-pressed={showCurrentPassword}
                    className="absolute inset-y-0 right-0 px-3 text-xs font-medium text-indigo-700 hover:underline"
                  >
                    {showCurrentPassword ? 'Hide' : 'Show'}
                  </button>
                </div>
              </div>

              <div>
                <label className="block text-sm font-medium" htmlFor="new-pw">
                  New password
                </label>
                <div className="relative mt-1">
                  <input
                    id="new-pw"
                    type={showNewPassword ? 'text' : 'password'}
                    required
                    maxLength={200}
                    value={newPassword}
                    onChange={(e) => setNewPassword(e.target.value)}
                    className={input + ' w-full pr-16'}
                  />
                  <button
                    type="button"
                    onClick={() => setShowNewPassword((s) => !s)}
                    aria-pressed={showNewPassword}
                    className="absolute inset-y-0 right-0 px-3 text-xs font-medium text-indigo-700 hover:underline"
                  >
                    {showNewPassword ? 'Hide' : 'Show'}
                  </button>
                </div>
                <ul className="mt-2 space-y-0.5 text-xs" aria-label="Password requirements">
                  {PASSWORD_RULES.map((r) => {
                    const ok = r.test(newPassword)
                    return (
                      <li key={r.id} className={ok ? 'text-emerald-700' : 'text-slate-500'}>
                        <span aria-hidden="true">{ok ? '✓' : '○'}</span> {r.label}
                      </li>
                    )
                  })}
                </ul>
              </div>

              <div>
                <label className="block text-sm font-medium" htmlFor="confirm-pw">
                  Confirm new password
                </label>
                <div className="relative mt-1">
                  <input
                    id="confirm-pw"
                    type={showConfirmPassword ? 'text' : 'password'}
                    required
                    maxLength={200}
                    value={confirmPassword}
                    onChange={(e) => setConfirmPassword(e.target.value)}
                    className={input + ' w-full pr-16'}
                  />
                  <button
                    type="button"
                    onClick={() => setShowConfirmPassword((s) => !s)}
                    aria-pressed={showConfirmPassword}
                    className="absolute inset-y-0 right-0 px-3 text-xs font-medium text-indigo-700 hover:underline"
                  >
                    {showConfirmPassword ? 'Hide' : 'Show'}
                  </button>
                </div>
                {confirmPassword && !passwordsMatch && (
                  <p className="mt-1 text-xs text-rose-700">Passwords do not match</p>
                )}
                {passwordsMatch && (
                  <p className="mt-1 text-xs text-emerald-700">✓ Passwords match</p>
                )}
              </div>

              <div className="flex items-center gap-2 pt-2">
                <button
                  type="submit"
                  disabled={pwBusy || !canRequestOtp}
                  className={btn}
                >
                  {pwBusy ? 'Sending verification code…' : 'Send verification code'}
                </button>
                <button
                  type="button"
                  onClick={resetPasswordForm}
                  className={btnGhost}
                >
                  Cancel
                </button>
              </div>
            </form>
          ) : (
            <form onSubmit={handleConfirmPassword} className="space-y-4">
              <div className="rounded bg-amber-50 border border-amber-200 p-3 text-sm text-amber-900">
                <p className="font-medium">Verification Code Sent</p>
                <p className="text-xs text-amber-800 mt-0.5">
                  We sent a 6-digit verification code to <strong>{user.email}</strong>. Please enter it below to confirm your new password.
                </p>
              </div>

              <div>
                <label className="block text-sm font-medium" htmlFor="otp-input">
                  6-digit Verification Code (OTP)
                </label>
                <input
                  id="otp-input"
                  type="text"
                  inputMode="numeric"
                  required
                  maxLength={6}
                  placeholder="123456"
                  value={otp}
                  onChange={(e) => setOtp(e.target.value.replace(/\D/g, '').slice(0, 6))}
                  className={input + ' mt-1 w-full text-lg tracking-widest text-center font-mono'}
                />
              </div>

              <div className="flex items-center gap-2 pt-2">
                <button
                  type="submit"
                  disabled={pwBusy || otp.length !== 6}
                  className="rounded bg-emerald-600 text-white px-4 py-2 text-sm font-medium hover:bg-emerald-700 disabled:opacity-60"
                >
                  {pwBusy ? 'Updating password…' : 'Verify & Change Password'}
                </button>
                <button
                  type="button"
                  onClick={() => {
                    setStep('passwords')
                    setPwError('')
                    setPwMsg('')
                  }}
                  className={btnGhost}
                >
                  Back
                </button>
                <button
                  type="button"
                  onClick={resetPasswordForm}
                  className="text-xs text-slate-500 hover:underline px-2"
                >
                  Cancel
                </button>
              </div>
            </form>
          )}
        </Card>
      )}

      {/* Recent Posts Card */}
      <Card title="My recent posts">
        {posts.length === 0 ? (
          <p className="text-sm text-slate-600">You haven’t posted yet.</p>
        ) : (
          <ul className="space-y-2 text-sm">
            {posts.map((p) => (
              <li key={p.id}>
                <span className="text-xs text-slate-500">{fmtDateTime(p.createdAt)}</span>
                <p className="whitespace-pre-wrap break-words">{p.content || '(picture)'}</p>
              </li>
            ))}
          </ul>
        )}
      </Card>
    </div>
  )
}
