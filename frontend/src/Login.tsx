import { type FormEvent, useState } from 'react'
import { logIn, signUp } from './api'

export function Login({ onLogin }: { onLogin: (token: string) => void }) {
  const [isNew, setIsNew] = useState(false)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()  // otherwise the browser reloads the page
    const form = new FormData(event.currentTarget)
    const email = String(form.get('email'))
    const password = String(form.get('password'))
    setBusy(true)
    setError('')
    try {
      if (isNew) await signUp(email, password)
      onLogin((await logIn(email, password)).accessToken)
    } catch (e) {
      setError((e as Error).message)
      setBusy(false)
    }
  }

  return (
    <form className="login" onSubmit={submit}>
      <h1>Study Assistant</h1>
      <label>Email<input name="email" type="email" autoComplete="email" required /></label>
      <label>
        Password
        <input name="password" type="password" required minLength={isNew ? 8 : undefined}
          autoComplete={isNew ? 'new-password' : 'current-password'} />
      </label>
      {error && <p className="error" role="alert">{error}</p>}
      <button disabled={busy}>{isNew ? 'Sign up' : 'Log in'}</button>
      <button type="button" className="link" onClick={() => { setIsNew(!isNew); setError('') }}>
        {isNew ? 'I already have an account' : 'Create an account'}
      </button>
    </form>
  )
}
