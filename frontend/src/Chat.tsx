import { type FormEvent, type KeyboardEvent, useEffect, useRef, useState } from 'react'
import { splitCitations } from './answer'
import { ApiError, ask, askAgent, type Citation, type Conversation, listConversations, loadConversation, type Step } from './api'

interface Message {
  role: 'USER' | 'ASSISTANT'
  content: string
  citations: Citation[]
  steps?: Step[]  // only right after an agent reply; not stored
}

export function Chat({ onLoggedOut, onOpenQuiz }: { onLoggedOut: () => void; onOpenQuiz: (id: string) => void }) {
  const [conversations, setConversations] = useState<Conversation[]>([])
  const [current, setCurrent] = useState<string | null>(null)
  const [messages, setMessages] = useState<Message[]>([])
  const [question, setQuestion] = useState('')
  const [assistant, setAssistant] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const end = useRef<HTMLDivElement>(null)

  function fail(e: unknown) {
    if (e instanceof ApiError && e.status === 401) onLoggedOut()
    else setError((e as Error).message)
  }

  useEffect(() => { listConversations().then(setConversations).catch(() => {}) }, [])
  useEffect(() => { end.current?.scrollIntoView({ behavior: 'smooth' }) }, [messages, busy])

  async function open(id: string | null) {
    setError('')
    try {
      setMessages(id === null ? [] : await loadConversation(id))
      setCurrent(id)
    } catch (e) {
      fail(e)
    }
  }

  async function send(event?: FormEvent) {
    event?.preventDefault()
    const text = question.trim()
    if (!text || busy) return
    const before = messages
    setMessages([...before, { role: 'USER', content: text, citations: [] }])
    setQuestion('')
    setError('')
    setBusy(true)
    try {
      const reply = assistant ? await askAgent(text, current) : { ...await ask(text, current), steps: [] }
      setMessages([...before, { role: 'USER', content: text, citations: [] },
        { role: 'ASSISTANT', content: reply.answer, citations: reply.citations, steps: reply.steps }])
      setCurrent(reply.conversationId)
      if (current === null) setConversations(await listConversations())
    } catch (e) {
      setMessages(before)  // the server stored no answer either
      setQuestion(text)    // so nobody has to type it again
      fail(e)
    } finally {
      setBusy(false)
    }
  }

  function onKeyDown(event: KeyboardEvent) {
    // isComposing: Enter that only confirms a word in e.g. a Japanese or Hindi keyboard
    if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault()
      send()
    }
  }

  return (
    <section className="chat">
      <div className="chat-bar">
        <select aria-label="Conversation" value={current ?? ''} disabled={busy}
          onChange={e => open(e.target.value || null)}>
          <option value="">New conversation</option>
          {conversations.map(c => <option key={c.id} value={c.id}>{c.title}</option>)}
        </select>
      </div>
      <div className="messages" aria-live="polite">
        {messages.length === 0 && !busy && <p className="hint">Ask something about your documents.</p>}
        {messages.map((m, i) => m.role === 'USER'
          ? <p key={i} className="user">{m.content}</p>
          : <AnswerView key={i} message={m} onOpenQuiz={onOpenQuiz} />)}
        {busy && <p className="hint">{assistant ? 'Working on it, this can take half a minute…' : 'Looking through your documents…'}</p>}
        <div ref={end} />
      </div>
      {error && <p className="error" role="alert">{error}</p>}
      <label className="mode">
        <input type="checkbox" checked={assistant} disabled={busy} onChange={e => setAssistant(e.target.checked)} />
        Assistant: can also make quizzes and summaries and change the revision list (slower, uses more AI quota)
      </label>
      <form onSubmit={send}>
        <textarea aria-label="Question" value={question} maxLength={2000} rows={2}
          placeholder={assistant ? 'For example: make a quiz about… (Enter to send)' : 'Ask a question (Enter to send)'}
          onChange={e => setQuestion(e.target.value)} onKeyDown={onKeyDown} />
        <button disabled={busy || !question.trim()}>{assistant ? 'Send' : 'Ask'}</button>
      </form>
    </section>
  )
}

/** An answer whose [1], [2] are buttons that show the source text. React escapes all text. */
function AnswerView({ message, onOpenQuiz }: { message: Message; onOpenQuiz: (id: string) => void }) {
  const [shown, setShown] = useState<number | null>(null)
  const source = message.citations.find(c => c.number === shown)
  return (
    <div className="assistant">
      {message.steps && message.steps.length > 0 && (
        <ul className="steps">
          {message.steps.map((step, i) => (
            <li key={i}>✓ {step.text} {step.quizId &&
              <button className="link" onClick={() => onOpenQuiz(step.quizId!)}>Take the quiz</button>}</li>
          ))}
        </ul>
      )}
      <p>
        {splitCitations(message.content).map((part, i) => {
          const citation = message.citations.find(c => c.number === part)
          return citation
            ? <button key={i} className="cite" title={`${citation.filename}, page ${citation.page}`}
                aria-pressed={shown === part} onClick={() => setShown(shown === part ? null : citation.number)}>{part}</button>
            : <span key={i}>{typeof part === 'number' ? `[${part}]` : part}</span>
        })}
      </p>
      {message.citations.length > 0 && (
        <ul className="sources">
          {message.citations.map(c => <li key={c.number}>[{c.number}] {c.filename}, page {c.page}</li>)}
        </ul>
      )}
      {source && <blockquote>{source.snippet}</blockquote>}
    </div>
  )
}
