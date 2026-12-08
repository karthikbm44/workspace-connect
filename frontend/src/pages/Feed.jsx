import { useCallback, useEffect, useRef, useState } from 'react'
import { api } from '../api'
import { useAuth } from '../auth'
import { btn, btnGhost, Card, ErrorText, fmtDateTime, input, REACTION_ICONS, REACTIONS } from '../ui'

function PostImage({ id }) {
  return (
    <img
      src={`/api/posts/${id}/image`}
      alt="Shared with the post"
      loading="lazy"
      className="mt-3 max-h-96 rounded border border-slate-200"
    />
  )
}

function Post({ post, onChange, onError }) {
  const [comment, setComment] = useState('')

  async function act(fn) {
    try {
      await fn()
      onChange()
    } catch (e) {
      onError(e.message)
    }
  }

  return (
    <Card>
      <div className="flex justify-between items-start gap-2">
        <div>
          <p className="font-semibold">{post.authorName}</p>
          <p className="text-xs text-slate-500">{fmtDateTime(post.createdAt)}</p>
        </div>
        <div className="flex gap-2">
          <button
            className="text-xs text-slate-500 hover:underline"
            onClick={() => act(() => api.post(`/api/posts/${post.id}/report`))}
          >
            Report
          </button>
          {post.canDelete && (
            <button
              className="text-xs text-rose-700 hover:underline"
              onClick={() => act(() => api.del(`/api/posts/${post.id}`))}
            >
              Delete
            </button>
          )}
        </div>
      </div>
      {/* React escapes text content; no HTML is ever rendered from user input. */}
      {post.content && <p className="mt-2 whitespace-pre-wrap break-words">{post.content}</p>}
      {post.hasImage && <PostImage id={post.id} />}

      <div className="mt-3 flex flex-wrap gap-2">
        {Object.entries(REACTIONS).map(([type, label]) => {
          const count = post.reactionCounts[type] || 0
          const mine = post.myReaction === type
          return (
            <button
              key={type}
              aria-pressed={mine}
              className={
                'rounded-full border px-3 py-0.5 text-xs ' +
                (mine ? 'bg-indigo-600 text-white border-indigo-600' : 'border-slate-300 hover:bg-slate-100')
              }
              onClick={() =>
                act(() =>
                  mine ? api.del(`/api/posts/${post.id}/reactions`) : api.post(`/api/posts/${post.id}/reactions`, { type }),
                )
              }
            >
              <span aria-hidden="true">{REACTION_ICONS[type]}</span> {label} {count > 0 && count}
            </button>
          )
        })}
      </div>

      <ul className="mt-3 space-y-2">
        {post.comments.map((c) => (
          <li key={c.id} className="text-sm bg-slate-50 rounded p-2 flex justify-between gap-2">
            <span className="break-words">
              <strong>{c.authorName}</strong> {c.content}
            </span>
            {c.canDelete && (
              <button
                className="text-xs text-rose-700 hover:underline shrink-0"
                onClick={() => act(() => api.del(`/api/posts/${post.id}/comments/${c.id}`))}
              >
                Delete
              </button>
            )}
          </li>
        ))}
      </ul>
      <form
        className="mt-3 flex gap-2"
        onSubmit={(e) => {
          e.preventDefault()
          if (!comment.trim()) return
          act(async () => {
            await api.post(`/api/posts/${post.id}/comments`, { content: comment })
            setComment('')
          })
        }}
      >
        <input
          aria-label="Add a comment"
          placeholder="Add a comment"
          maxLength={1000}
          value={comment}
          onChange={(e) => setComment(e.target.value)}
          className={input + ' flex-1'}
        />
        <button className={btnGhost}>Send 💬</button>
      </form>
    </Card>
  )
}

export default function Feed() {
  const { user } = useAuth()
  const [items, setItems] = useState([])
  const [page, setPage] = useState(0)
  const [hasNext, setHasNext] = useState(false)
  const [content, setContent] = useState('')
  const [file, setFile] = useState(null)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const fileRef = useRef(null)
  const [preview, setPreview] = useState(null)

  function pickFile(f) {
    if (preview) URL.revokeObjectURL(preview)
    setFile(f)
    setPreview(f ? URL.createObjectURL(f) : null)
    if (!f && fileRef.current) fileRef.current.value = ''
  }

  const load = useCallback(async (upTo = 0) => {
    try {
      let all = []
      let more = false
      for (let p = 0; p <= upTo; p++) {
        const res = await api.get(`/api/posts?page=${p}&size=10`)
        all = all.concat(res.items)
        more = res.hasNext
      }
      setItems(all)
      setHasNext(more)
      setPage(upTo)
    } catch (e) {
      setError(e.message)
    }
  }, [])

  useEffect(() => {
    load(0)
  }, [load])

  async function submit(e) {
    e.preventDefault()
    setError('')
    setBusy(true)
    try {
      const form = new FormData()
      form.append('content', content)
      if (file) form.append('image', file)
      await api.upload('/api/posts', form)
      setContent('')
      pickFile(null)
      await load(0)
    } catch (err) {
      setError(err.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="space-y-4 max-w-2xl mx-auto">
      <h1 className="text-2xl font-bold">💬 Team feed</h1>
      <Card title="Create a post">
        <form onSubmit={submit} className="space-y-3">
          <textarea
            aria-label={`What's happening, ${user.fullName}?`}
            placeholder="Share an update with the team…"
            maxLength={2000}
            value={content}
            onChange={(e) => setContent(e.target.value)}
            className={input + ' w-full h-24'}
          />
          {preview && (
            <div className="relative inline-block">
              <img src={preview} alt="Selected picture preview" className="max-h-48 rounded border border-slate-200" />
              <button
                type="button"
                onClick={() => pickFile(null)}
                aria-label="Remove picture"
                className="absolute -top-2 -right-2 h-6 w-6 rounded-full bg-slate-800 text-white text-xs"
              >
                ✕
              </button>
            </div>
          )}
          <div className="flex flex-wrap items-center gap-3 border-t border-slate-100 pt-3">
            <input
              ref={fileRef}
              id="feed-photo"
              type="file"
              accept="image/png,image/jpeg,image/gif,image/webp"
              className="sr-only"
              onChange={(e) => pickFile(e.target.files[0] || null)}
            />
            <label htmlFor="feed-photo" className={btnGhost + ' cursor-pointer'}>
              📷 Add photo
            </label>
            <span className="text-xs text-slate-500">
              {file ? file.name : 'Optional · PNG, JPEG, GIF or WebP, up to 5 MB'}
            </span>
            <button className={btn + ' ml-auto px-6 py-2'} disabled={busy || (!content.trim() && !file)}>
              {busy ? 'Posting…' : 'Post 🚀'}
            </button>
          </div>
          <ErrorText>{error}</ErrorText>
        </form>
      </Card>

      {items.map((p) => (
        <Post key={p.id} post={p} onChange={() => load(page)} onError={setError} />
      ))}
      {items.length === 0 && <p className="text-slate-600">No posts yet. Be the first to share. ✨</p>}
      {hasNext && (
        <button className={btnGhost} onClick={() => load(page + 1)}>
          Load more
        </button>
      )}
    </div>
  )
}
