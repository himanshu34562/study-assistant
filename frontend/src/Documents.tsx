import { type ChangeEvent, useCallback, useEffect, useState } from 'react'
import { ApiError, deleteDocument, type Doc, listDocuments, retryDocument, uploadDocument } from './api'
import { listen } from './sse'

const MAX_BYTES = 25 * 1024 * 1024  // the server's limit

const STATUS = { UPLOADED: 'Waiting', PROCESSING: 'Reading…', READY: 'Ready', FAILED: 'Failed' }

export function Documents({ onLoggedOut }: { onLoggedOut: () => void }) {
  const [documents, setDocuments] = useState<Doc[]>([])
  const [error, setError] = useState('')
  const [uploading, setUploading] = useState(false)

  const run = useCallback(async (action: () => Promise<unknown>) => {
    setError('')
    try {
      await action()
      setDocuments(await listDocuments())
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) onLoggedOut()
      else setError((e as Error).message)
    }
  }, [onLoggedOut])

  // Runs when the component appears; the returned function runs when it goes away. Each
  // notification simply reloads the list, so there is one source of truth: the server.
  useEffect(() => {
    const controller = new AbortController()
    const refresh = () => { listDocuments().then(setDocuments).catch(() => {}) }
    refresh()
    listen(controller.signal, refresh, onLoggedOut)
    return () => controller.abort()
  }, [onLoggedOut])

  async function upload(event: ChangeEvent<HTMLInputElement>) {
    const input = event.target
    const file = input.files?.[0]
    if (!file) return
    if (file.size > MAX_BYTES) {
      // Checked here because a refused upload can look like a broken connection (P1-12).
      setError(`${file.name} is larger than 25 MB.`)
    } else {
      setUploading(true)
      await run(() => uploadDocument(file))
      setUploading(false)
    }
    input.value = ''  // so the same file can be chosen again
  }

  function remove(doc: Doc) {
    if (confirm(`Delete ${doc.filename}? This cannot be undone.`)) run(() => deleteDocument(doc.id))
  }

  return (
    <section className="documents">
      <h2>Documents</h2>
      <label className="upload">
        {uploading ? 'Uploading…' : 'Upload a PDF or slides'}
        <input type="file" accept=".pdf,.ppt,.pptx" onChange={upload} disabled={uploading} />
      </label>
      <p className="hint">Class notes only, nothing personal: Google may read what the free AI gets.</p>
      {error && <p className="error" role="alert">{error}</p>}
      <ul>
        {documents.map(doc => (
          <li key={doc.id}>
            <span className="name" title={doc.filename}>{doc.filename}</span>
            <span className={`status ${doc.status}`}>{STATUS[doc.status]}</span>
            <button className="link" aria-label={`Delete ${doc.filename}`} disabled={doc.status === 'PROCESSING'}
              onClick={() => remove(doc)}>Delete</button>
            {doc.status === 'FAILED' && (
              <p>{doc.failureReason} <button className="link" onClick={() => run(() => retryDocument(doc.id))}>Try again</button></p>
            )}
          </li>
        ))}
      </ul>
    </section>
  )
}
