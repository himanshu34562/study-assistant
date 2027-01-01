import { useCallback, useState } from 'react'
import { clearToken, getToken, setToken } from './api'
import { Chat } from './Chat'
import { Documents } from './Documents'
import { Login } from './Login'

export function App() {
  const [loggedIn, setLoggedIn] = useState(getToken() !== null)

  // useCallback keeps the same function between renders, so effects that depend on it don't restart.
  const logOut = useCallback(() => {
    clearToken()
    setLoggedIn(false)
  }, [])

  if (!loggedIn) {
    return <Login onLogin={token => { setToken(token); setLoggedIn(true) }} />
  }
  return (
    <div className="app">
      <header>
        <h1>Study Assistant</h1>
        <button onClick={logOut}>Log out</button>
      </header>
      <main>
        <Documents onLoggedOut={logOut} />
        <Chat onLoggedOut={logOut} />
      </main>
    </div>
  )
}
