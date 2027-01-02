import { type FormEvent, useCallback, useEffect, useState } from 'react'
import { addRevisionItem, ApiError, deleteRevisionItem, listRevisionItems, type RevisionItem, setRevisionItemDone } from './api'

export function Revision({ onLoggedOut }: { onLoggedOut: () => void }) {
  const [items, setItems] = useState<RevisionItem[] | null>(null)
  const [topic, setTopic] = useState('')
  const [error, setError] = useState('')

  /** Does something, then shows the list as the server has it. True if it worked. */
  const run = useCallback(async (action: () => Promise<unknown>) => {
    setError('')
    try {
      await action()
      setItems(await listRevisionItems())
      return true
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) onLoggedOut()
      else setError((e as Error).message)
      return false
    }
  }, [onLoggedOut])

  useEffect(() => { run(async () => {}) }, [run])

  async function add(event: FormEvent) {
    event.preventDefault()
    if (await run(() => addRevisionItem(topic.trim(), ''))) setTopic('')
  }

  return (
    <section className="page">
      <form className="row" onSubmit={add}>
        <input aria-label="Topic" value={topic} maxLength={200} placeholder="A topic to revise" onChange={e => setTopic(e.target.value)} />
        <button disabled={!topic.trim()}>Add</button>
      </form>
      {error && <p className="error" role="alert">{error}</p>}
      {items?.length === 0 && <p className="hint">Nothing to revise. Add a topic here, or tell the assistant.</p>}
      <ul className="list">
        {items?.map(item => (
          <li key={item.id} className={item.done ? 'done' : ''}>
            <label>
              <input type="checkbox" checked={item.done} onChange={() => run(() => setRevisionItemDone(item.id, !item.done))} />
              <span>{item.topic}</span>
            </label>
            <span className="hint">{item.note}</span>
            <button className="link" aria-label={`Delete ${item.topic}`} onClick={() => run(() => deleteRevisionItem(item.id))}>Delete</button>
          </li>
        ))}
      </ul>
    </section>
  )
}
