// Reads Server-Sent Events with fetch. The browser's own EventSource can't send an Authorization
// header, and a token in the URL would end up in logs.
import { ApiError, request } from './api'

export interface SseEvent {
  id?: string
  data: string
}

/** Turns a byte stream into events. An event ends with a blank line; lines starting with ":" are comments. */
export async function* readEvents(body: ReadableStream<Uint8Array>): AsyncGenerator<SseEvent> {
  const reader = body.getReader()
  const decoder = new TextDecoder()  // remembers half a character until the rest arrives
  let buffer = ''
  let id: string | undefined
  let data: string[] = []
  try {
    while (true) {
      const { done, value } = await reader.read()
      if (done) return
      buffer += decoder.decode(value, { stream: true })
      const lines = buffer.split(/\r?\n/)
      buffer = lines.pop()!  // the last piece may be half a line
      for (const line of lines) {
        if (line === '') {
          if (data.length > 0) yield { id, data: data.join('\n') }
          data = []
        } else if (line.startsWith('id:')) {
          id = line.slice(3).trimStart()
        } else if (line.startsWith('data:')) {
          data.push(line.slice(5).replace(/^ /, ''))
        }
      }
    }
  } finally {
    await reader.cancel().catch(() => {})  // also runs when the caller stops early
  }
}

/**
 * Keeps the notification stream open until the signal aborts. After a break it reconnects and
 * names the last event it saw, so the server sends what was missed.
 */
export async function listen(signal: AbortSignal, onEvent: () => void, onLoggedOut: () => void) {
  let lastId: string | undefined
  let wait = 1000
  while (!signal.aborted) {
    try {
      const response = await request('/notifications/stream', {
        signal,
        headers: lastId ? { 'Last-Event-ID': lastId } : {},
      })
      onEvent()  // something may have changed while we were not connected
      wait = 1000
      for await (const event of readEvents(response.body!)) {
        lastId = event.id
        onEvent()
      }
    } catch (e) {
      if (signal.aborted) return
      if (e instanceof ApiError && e.status === 401) return onLoggedOut()
    }
    await new Promise(resolve => setTimeout(resolve, wait))
    wait = Math.min(wait * 2, 30_000)
  }
}
