import { useState } from 'react'

export const todayStr = () => new Date().toLocaleDateString('en-CA') // YYYY-MM-DD in local time

export const fmtTime = (iso) =>
  iso ? new Date(iso).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }) : ''

export const fmtDateTime = (iso) =>
  iso ? new Date(iso).toLocaleString([], { dateStyle: 'medium', timeStyle: 'short' }) : ''

export const REACTIONS = { LIKE: 'Like', CELEBRATE: 'Celebrate', LOVE: 'Love', LAUGH: 'Laugh' }
export const REACTION_ICONS = { LIKE: '👍', CELEBRATE: '🎉', LOVE: '❤️', LAUGH: '😂' }

// Emoji for each in-app notification type (decorative; the message text carries the meaning).
export const NOTIFICATION_ICONS = {
  NEW_COMMENT: '💬',
  NEW_REACTION: '👍',
  ACCOUNT_REQUEST: '🙋',
  CONTENT_REPORTED: '🚩',
  STREAK_CHAMPION: '🏆',
}

// Decorative emoji: hidden from screen readers because the text next to it carries the meaning.
export function Emoji({ children }) {
  return <span aria-hidden="true">{children}</span>
}

export function Avatar({ name, userId, hasProfileImage, className = 'h-9 w-9 text-sm' }) {
  const [imgErr, setImgErr] = useState(false)
  const initials = (name || '').split(/\s+/).map((p) => p[0]).slice(0, 2).join('').toUpperCase()
  if (userId && hasProfileImage && !imgErr) {
    return (
      <img
        src={`/api/users/${userId}/photo`}
        alt={name || ''}
        onError={() => setImgErr(true)}
        className={`inline-flex rounded-full object-cover bg-slate-100 ${className}`}
      />
    )
  }
  return (
    <span className={`inline-flex items-center justify-center rounded-full bg-indigo-100 font-semibold text-indigo-700 shrink-0 ${className}`}>
      {initials || '👤'}
    </span>
  )
}

export function Card({ title, children, actions }) {
  return (
    <section className="bg-white rounded-lg shadow-sm border border-slate-200 p-4">
      {(title || actions) && (
        <div className="flex items-center justify-between mb-3">
          <h2 className="font-semibold text-slate-800">{title}</h2>
          {actions}
        </div>
      )}
      {children}
    </section>
  )
}

export function ErrorText({ children }) {
  return children ? <p role="alert" className="text-sm text-rose-700">{children}</p> : null
}

export const btn =
  'rounded bg-indigo-600 text-white px-3 py-1.5 text-sm font-medium hover:bg-indigo-700 disabled:opacity-60'
export const btnGhost =
  'rounded border border-slate-300 px-3 py-1.5 text-sm hover:bg-slate-100 disabled:opacity-60'
export const input = 'rounded border border-slate-300 px-3 py-1.5 text-sm'
