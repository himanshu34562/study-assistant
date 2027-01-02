import { useCallback, useState } from 'react'
import { clearToken, getToken, setToken } from './api'
import { Chat } from './Chat'
import { Documents } from './Documents'
import { Login } from './Login'
import { Quizzes } from './Quizzes'
import { Revision } from './Revision'

type Tab = 'Chat' | 'Quizzes' | 'Revision list'
const TABS: Tab[] = ['Chat', 'Quizzes', 'Revision list']

export function App() {
  const [loggedIn, setLoggedIn] = useState(getToken() !== null)
  const [tab, setTab] = useState<Tab>('Chat')
  const [quiz, setQuiz] = useState<string | null>(null)

  // useCallback keeps the same function between renders, so effects that depend on it don't restart.
  const logOut = useCallback(() => {
    clearToken()
    setTab('Chat')
    setQuiz(null)  // the next person must not land in this one's quiz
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
        <div className="work">
          <nav>
            {TABS.map(name => (
              <button key={name} className="link" aria-current={tab === name ? 'page' : undefined}
                onClick={() => { setTab(name); setQuiz(null) }}>{name}</button>
            ))}
          </nav>
          {/* The chat is only hidden, so a question keeps running; the other two load fresh each time. */}
          <div className="fill" hidden={tab !== 'Chat'}>
            <Chat onLoggedOut={logOut} onOpenQuiz={id => { setQuiz(id); setTab('Quizzes') }} />
          </div>
          {tab === 'Quizzes' && <Quizzes open={quiz} onOpen={setQuiz} onLoggedOut={logOut} />}
          {tab === 'Revision list' && <Revision onLoggedOut={logOut} />}
        </div>
      </main>
    </div>
  )
}
