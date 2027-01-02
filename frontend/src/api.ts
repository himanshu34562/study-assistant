// Every call to the backend goes through here: it adds the token and turns error answers
// (RFC 9457 problem+json) into an ApiError with a readable message.

export interface Doc {
  id: string
  filename: string
  sizeBytes: number
  status: 'UPLOADED' | 'PROCESSING' | 'READY' | 'FAILED'
  failureReason: string | null
}

export interface Citation {
  number: number
  documentId: string | null
  filename: string
  page: number
  snippet: string
}

export interface ChatReply {
  conversationId: string
  answer: string
  citations: Citation[]
}

/** Something the agent did. quizId: it made this quiz. */
export interface Step {
  text: string
  quizId: string | null
}

export interface AgentReply extends ChatReply {
  steps: Step[]
}

export interface QuizEntry {
  id: string
  title: string
  questions: number
}

export interface Quiz {
  id: string
  title: string
  questions: { number: number; question: string; options: string[] }[]
}

export interface QuizResult {
  right: number
  total: number
  questions: { number: number; right: boolean; correct: number; explanation: string; filename: string; page: number; snippet: string }[]
}

export interface RevisionItem {
  id: string
  topic: string
  note: string
  done: boolean
}

export interface Conversation {
  id: string
  title: string
}

export interface StoredMessage {
  id: string
  role: 'USER' | 'ASSISTANT'
  content: string
  citations: Citation[]
}

export class ApiError extends Error {
  constructor(readonly status: number, message: string) {
    super(message)
  }
}

// sessionStorage: survives a reload, gone when the tab closes. A script injected into the page
// could read it, so we never insert HTML from documents or answers, only text.
const TOKEN_KEY = 'token'
export const getToken = () => sessionStorage.getItem(TOKEN_KEY)
export const setToken = (token: string) => sessionStorage.setItem(TOKEN_KEY, token)
export const clearToken = () => sessionStorage.removeItem(TOKEN_KEY)

export async function request(path: string, init: RequestInit = {}): Promise<Response> {
  const headers = new Headers(init.headers)
  const token = getToken()
  if (token) headers.set('Authorization', `Bearer ${token}`)
  let response: Response
  try {
    response = await fetch(`/api${path}`, { ...init, headers })
  } catch (e) {
    if (init.signal?.aborted) throw e
    throw new ApiError(0, 'The server cannot be reached.')
  }
  if (!response.ok) throw new ApiError(response.status, await errorMessage(response))
  return response
}

async function errorMessage(response: Response): Promise<string> {
  try {
    const problem = await response.json()
    const fields = (problem.errors ?? []).map((e: { field: string; message: string }) => `${e.field}: ${e.message}`)
    return fields.length > 0 ? fields.join('; ') : (problem.detail ?? problem.title)
  } catch {
    return `Something went wrong (HTTP ${response.status}).`
  }
}

async function json<T>(path: string, body?: unknown, method = 'POST'): Promise<T> {
  const response = await request(path, body === undefined ? {} : {
    method,
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
  return response.json()
}

export const signUp = (email: string, password: string) => json('/auth/signup', { email, password })
export const logIn = (email: string, password: string) =>
  json<{ accessToken: string }>('/auth/login', { email, password })

export const listDocuments = () => json<{ items: Doc[] }>('/documents?limit=100').then(page => page.items)
export const deleteDocument = (id: string) => request(`/documents/${id}`, { method: 'DELETE' })
export const retryDocument = (id: string) => json<Doc>(`/documents/${id}/retry`, {})

export function uploadDocument(file: File): Promise<Response> {
  const form = new FormData()
  form.append('file', file)
  return request('/documents', { method: 'POST', body: form })  // the browser sets the Content-Type
}

export const ask = (question: string, conversationId: string | null) =>
  json<ChatReply>('/chat', { question, conversationId })
export const listConversations = () => json<Conversation[]>('/conversations')
export const loadConversation = (id: string) => json<StoredMessage[]>(`/conversations/${id}`)

export const askAgent = (text: string, conversationId: string | null) =>
  json<AgentReply>('/agent', { request: text, conversationId })

export const listQuizzes = () => json<QuizEntry[]>('/quizzes')
export const loadQuiz = (id: string) => json<Quiz>(`/quizzes/${id}`)
export const checkQuiz = (id: string, answers: (number | null)[]) => json<QuizResult>(`/quizzes/${id}/check`, { answers })
export const deleteQuiz = (id: string) => request(`/quizzes/${id}`, { method: 'DELETE' })

export const listRevisionItems = () => json<RevisionItem[]>('/revision-items')
export const addRevisionItem = (topic: string, note: string) => json<RevisionItem>('/revision-items', { topic, note })
export const setRevisionItemDone = (id: string, done: boolean) => json<RevisionItem>(`/revision-items/${id}`, { done }, 'PATCH')
export const deleteRevisionItem = (id: string) => request(`/revision-items/${id}`, { method: 'DELETE' })
