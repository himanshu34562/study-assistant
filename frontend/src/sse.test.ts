import { describe, expect, it } from 'vitest'
import { splitCitations } from './answer'
import { readEvents, type SseEvent } from './sse'

function stream(...chunks: Uint8Array[]): ReadableStream<Uint8Array> {
  return new ReadableStream({
    start(controller) {
      chunks.forEach(chunk => controller.enqueue(chunk))
      controller.close()
    },
  })
}

async function collect(body: ReadableStream<Uint8Array>): Promise<SseEvent[]> {
  const events: SseEvent[] = []
  for await (const event of readEvents(body)) events.push(event)
  return events
}

const bytes = (text: string) => new TextEncoder().encode(text)

describe('readEvents', () => {
  it('reads what our server sends and skips comments', async () => {
    const text = ':connected\n\nid:1\nevent:notification\ndata:{"a":1}\n\n:heartbeat\n\nid:2\ndata: x\n\n'
    expect(await collect(stream(bytes(text)))).toEqual([{ id: '1', data: '{"a":1}' }, { id: '2', data: 'x' }])
  })

  it('works when the network cuts anywhere, even inside a character', async () => {
    const all = bytes('id:7\ndata:नोट्स ready\n\n')
    const single = Array.from(all, byte => new Uint8Array([byte]))
    expect(await collect(stream(...single))).toEqual([{ id: '7', data: 'नोट्स ready' }])
  })

  it('drops an event that was cut off by the end of the stream', async () => {
    expect(await collect(stream(bytes('data:whole\n\ndata:half')))).toEqual([{ id: undefined, data: 'whole' }])
  })
})

describe('splitCitations', () => {
  it('separates source numbers from text', () => {
    expect(splitCitations('Yes [2][10]. a[i] stays')).toEqual(['Yes ', 2, 10, '. a[i] stays'])
  })
})
