import { useCallback, useEffect, useState } from 'react'
import { addRevisionItem, ApiError, checkQuiz, deleteQuiz, listQuizzes, loadQuiz, type Quiz, type QuizEntry, type QuizResult } from './api'

interface Props {
  open: string | null  // the quiz to show; null = the list
  onOpen: (id: string | null) => void
  onLoggedOut: () => void
}

export function Quizzes({ open, onOpen, onLoggedOut }: Props) {
  const [entries, setEntries] = useState<QuizEntry[] | null>(null)
  const [quiz, setQuiz] = useState<Quiz | null>(null)
  const [error, setError] = useState('')

  const fail = useCallback((e: unknown) => {
    if (e instanceof ApiError && e.status === 401) onLoggedOut()
    else setError((e as Error).message)
  }, [onLoggedOut])

  useEffect(() => {
    let current = true  // false once another quiz is opened: a late answer must not replace it
    setError('')
    setQuiz(null)
    const loading = open === null
      ? listQuizzes().then(list => { if (current) setEntries(list) })
      : loadQuiz(open).then(loaded => { if (current) setQuiz(loaded) })
    loading.catch(e => { if (current) fail(e) })
    return () => { current = false }
  }, [open, fail])

  async function remove(entry: QuizEntry) {
    if (!confirm(`Delete the quiz "${entry.title}"?`)) return
    try {
      await deleteQuiz(entry.id)
      setEntries(await listQuizzes())
    } catch (e) {
      fail(e)
    }
  }

  return (
    <section className="page">
      {error && <p className="error" role="alert">{error}</p>}
      {open !== null && <button className="link" onClick={() => onOpen(null)}>← All quizzes</button>}
      {quiz && <TakeQuiz key={quiz.id} quiz={quiz} onError={fail} />}
      {open === null && entries?.length === 0 &&
        <p className="hint">No quizzes yet. Switch the chat to Assistant and ask for one.</p>}
      {open === null && entries && (
        <ul className="list">
          {entries.map(entry => (
            <li key={entry.id}>
              <button className="link" onClick={() => onOpen(entry.id)}>{entry.title}</button>
              <span className="hint">{entry.questions === 1 ? '1 question' : `${entry.questions} questions`}</span>
              <button className="link" aria-label={`Delete ${entry.title}`} onClick={() => remove(entry)}>Delete</button>
            </li>
          ))}
        </ul>
      )}
    </section>
  )
}

function TakeQuiz({ quiz, onError }: { quiz: Quiz; onError: (e: unknown) => void }) {
  const [answers, setAnswers] = useState<(number | null)[]>(quiz.questions.map(() => null))
  const [result, setResult] = useState<QuizResult | null>(null)
  const [saved, setSaved] = useState<Record<number, string>>({})  // question number -> message

  async function check() {
    try {
      setResult(await checkQuiz(quiz.id, answers))
    } catch (e) {
      onError(e)
    }
  }

  async function revise(i: number) {
    const source = result!.questions[i]
    try {
      await addRevisionItem(quiz.questions[i].question.slice(0, 200), `${source.filename}, page ${source.page}`.slice(0, 500))
      setSaved(s => ({ ...s, [i]: 'On your revision list' }))
    } catch (e) {
      if (e instanceof ApiError && e.status === 409) setSaved(s => ({ ...s, [i]: 'Already on your revision list' }))
      else onError(e)
    }
  }

  function again() {
    setAnswers(quiz.questions.map(() => null))
    setResult(null)
    setSaved({})
  }

  return (
    <div className="quiz">
      <h2>{quiz.title}</h2>
      {result && <p role="status"><strong>{result.right} of {result.total} right</strong></p>}
      {quiz.questions.map((q, i) => {
        const checked = result?.questions[i]
        return (
          <fieldset key={q.number} disabled={result !== null}>
            <legend>{q.number}. {q.question}</legend>
            {q.options.map((option, o) => (
              <label key={o} className={checked && o === checked.correct ? 'right' : checked && o === answers[i] ? 'wrong' : ''}>
                <input type="radio" name={`q${q.number}`} checked={answers[i] === o}
                  onChange={() => setAnswers(answers.map((a, j) => (j === i ? o : a)))} />
                {option}
                {checked && o === checked.correct && ' ✓'}
                {checked && o === answers[i] && o !== checked.correct && ' ✗ your answer'}
              </label>
            ))}
            {checked && <p>{checked.explanation} <span className="hint" title={checked.snippet}>({checked.filename}, page {checked.page})</span></p>}
          </fieldset>
        )
      })}
      {result && result.questions.some(q => !q.right) && (
        <>
          <h2>To revise</h2>
          <ul className="list">
            {result.questions.map((q, i) => !q.right && (
              <li key={q.number}>
                <span>{quiz.questions[i].question}</span>
                {saved[i] ? <span className="hint">{saved[i]}</span>
                  : <button className="link" onClick={() => revise(i)}>Add to revision list</button>}
              </li>
            ))}
          </ul>
        </>
      )}
      {result ? <button onClick={again}>Try again</button> : <button onClick={check}>Check answers</button>}
    </div>
  )
}
