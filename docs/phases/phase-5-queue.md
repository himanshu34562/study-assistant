# Phase 5: load test, queue, and a split that wasn't worth it

Branch `phase-5-queue`, on top of `main` (`7b31292`).
222 backend tests, all green (WSL2 Ubuntu 24.04, Java 21 Temurin). They ran in two parallel halves
(215 + 7), not as one `mvn verify`. The frontend did not change.

Read this top to bottom once. Sections 4-6 are the reference you come back to.

---

## 1. What was built, in one screen

1. **A load test** (k6) that answers: how fast are documents processed, and do reads get slower
   meanwhile?
2. **A real queue** (RabbitMQ) between "uploaded" and "processed". Work survives crashes, failed tries
   are repeated with a pause, and hopeless ones end in FAILED instead of going round forever.
3. **The option to process documents in a separate process**, measured against the single process.
4. **`/health` shows the commit** and build time, so an old jar is recognised at once (P3-05).

The result in three sentences:

- **The bottleneck is Postgres**, which updates the vector index (HNSW) for every chunk: about 80% of a
  document's time. Reading the PDF takes about 10%.
- **Splitting did not make anything faster**, so the default stays one process. The switch stays, because
  a separate process does protect the web side from a crash.
- **More workers process more documents but slow the reads down a lot**, because both compete for the
  same database. So the default stays one worker.

---

## 2. Pieces and commits

| Piece | Commit | What |
|---|---|---|
| 5a | `94b63b3` | commit and build time in `/health` |
| 5b | `58c1dc2`, `e49f295` | k6 load test, time per stage in the log, fake AI with an optional delay |
| 5c | `7f51f33` | RabbitMQ: relay, listener, dead letters, attempt numbers (V10) |
| 5d | `3013140` | notifications reach every process; the load test compares variants |
| 5e | `7e71f23` | results, and a script that kills the worker and RabbitMQ |

---

## 3. How a document travels now

```
POST /documents --> row: UPLOADED, queued_at = NULL          (one database transaction, then 202)
                       |
      IngestionRelay (woken by the upload, or every 30 s)
                       |  sends {"documentId": ...}, waits for RabbitMQ's confirmation
                       v
      queue documents.ingest                    row: queued_at = now
                       |
      IngestionListener --> Ingestor: claim (PROCESSING, attempt + 1), read, chunk, embed, save
          |                     |
          | database error      | done                         | bad file, AI not available
          | or crash            v                              v
          |                   READY                          FAILED (the user can retry)
          v
      delivered again after a pause, at most 3 times
          |
          v
      queue documents.ingest.dead --> FAILED, "Processing did not finish after several tries."

READY/FAILED --> row in notifications (same transaction) --> exchange "notifications"
             --> every process --> the one with the user's open stream pushes it
```

**The `documents` table is the truth; the queue only says "look at this one".** The message contains just
the id. So it does no harm if it arrives late, twice, or not at all.

---

## 4. Design choices and the alternatives we rejected

| Choice | Why | Rejected |
|---|---|---|
| Measure first, then change | The guess (reading PDFs is slow) was wrong | Splitting because "microservices scale" |
| RabbitMQ | Acknowledgements, repeats with a pause, delivery counter and dead letters are built in | Redis Streams: we would write the repeats, counter and dead letters ourselves. Kafka: too heavy, and made for streams of events |
| (honest note) | For our load, Postgres alone with `FOR UPDATE SKIP LOCKED` would also do, with one system less. RabbitMQ was chosen partly to learn it | |
| `queued_at` in `documents` as the outbox | The row and "not sent yet" are saved together | A separate outbox table: one more table to clean up, and we have only one kind of message. Sending inside the transaction: a rollback would leave a message about nothing |
| Wait for publisher confirms | Only then is the message safe with RabbitMQ | Fire and forget: a message lost on the way would be marked as sent |
| A repeat may take over a document that is PROCESSING | RabbitMQ repeats only when the worker failed or vanished, so there is no need to wait | A lease ("mine until 12:05") that must be renewed during the work |
| Attempt number (fencing token) | The old worker may still be alive. It can no longer finish the document | Trusting that "vanished" means "dead" |
| Only database trouble and crashes are repeated by the queue | A damaged file stays damaged, and AI calls have up to 6 tries of their own. 6 tries times 4 deliveries would be up to 24 calls | Repeating everything |
| The dead-letter queue is read by our code, which marks the document FAILED | The user must learn about it, and can retry | Leaving messages there until someone looks |
| Same jar, different switch (`INGESTION_CONSUME`) | One code base, one build; the Modulith borders are checked anyway | A second Maven project now: a lot of work for a split that didn't pay off |
| Notifications go to every process (fanout) | The worker doesn't know which process has the user's browser | Keeping a directory of connections |

---

## 5. File-by-file walkthrough

### 5.1 `ingestion`
- **`IngestDocument`**: the message, a record with one id.
- **`IngestionMessaging`**: creates the two queues. Quorum queues are stored on disk and count deliveries.
  `x-delayed-retry-*` makes RabbitMQ (4.3 or newer) wait before it repeats: 10 s, longer each time, at most
  60 s. RabbitMQ refuses to change these values on an existing queue; delete the queue first.
- **`IngestionRelay`**: sends messages for rows with `queued_at IS NULL`. It has one thread and one waiting
  place: if 50 uploads arrive during a run, one further run sees them all. So an upload never waits for
  RabbitMQ. It sends up to 100, then collects the confirmations. It also puts documents back in line that
  are unfinished after 2 hours (`lost-after`), for example if RabbitMQ lost its disk.
- **`IngestionListener`**: two `@RabbitListener` methods, one for work, one for dead letters. Returning
  means "done, delete the message"; throwing means "give it back".
- **`Ingestor`**: as in Phase 2, plus the decision what to repeat. `DataAccessException`,
  `TransactionException` and an interrupt are thrown on; everything else ends in FAILED. It logs
  `60 chunks in 414 ms (text 41, vectors 7, saving 357)`, which the load test reads.
- `IngestionQueue` (the in-memory queue from Phase 2) is gone.

### 5.2 `documents`
- **`DocumentProcessing`**: `claim(id, takeOver)`, `markReady(claimed)`, `markFailed(claimed, reason)`,
  `giveUp`, `unsent`, `markSent`, `requeueLost`. `markReady` returns false if a newer attempt exists.
- **`V10__ingestion_queue.sql`**: `queued_at`, `attempt`, `claimed_at`. Frozen once it has run.

### 5.3 `notification`
- **`NotificationBroadcast`**: sends each saved notification to the fanout exchange and receives those of
  all processes. Each process has its own unnamed queue, which disappears with it. If RabbitMQ is down,
  only this process's streams get the push; the row is in the database anyway.

### 5.4 `common`
- **`MessagingConfig`**: messages are JSON. **`HealthController`**: `commit` (with `-dirty` if there were
  uncommitted changes) and `builtAt`. **`FakeEmbedder`**: can wait per call (`app.embedding.fake-delay`).

### 5.5 `scripts/load`
- **`make_pdfs.py`** writes PDFs with different text, so that no chunk comes from the embedding cache.
- **`load.js`** is the k6 script: warm-up, quiet reads, then the same reads during uploads.
- **`run.py`** builds each commit in a fresh clone, starts throwaway containers, pins app, database and k6
  to different CPUs, lets the variants take turns, and writes `results/load-*.json`.
- **`failures.py`** kills the worker and RabbitMQ.

---

## 6. New ideas, explained simply

**At least once.** RabbitMQ deletes a message only after we acknowledge it. If we crash after doing the
work but before the acknowledgement, it comes again. "Exactly once" delivery can't be promised, so the
receiver must cope with repeats. That is called **idempotent**: doing it twice has the same result as
once. Ours is: `claim` refuses finished documents, and chunks are upserted by (document, number).

**Transactional outbox.** You can't commit to Postgres and send to RabbitMQ in one atomic step. Whichever
comes first, a crash in between leaves them in disagreement. Solution: commit the *intention to send*
together with the data, and let something else send it, repeatedly if needed.

**Fencing token.** A number that grows with every new owner. Worker 1 freezes, worker 2 takes over with
attempt 2 and finishes. Worker 1 wakes up and says "FAILED, attempt 1": the SQL has `AND attempt = ?`, so
nothing happens.

**Dead-letter queue.** Where a message goes after too many deliveries. Without it, one file that kills the
worker would be repeated forever and block everything behind it.

**Open loop load test.** k6 starts 100 reads per second on a fixed schedule, whether or not earlier ones are
back. With "50 users in a loop", a server that freezes gets no new requests just then, and the bad moments
are missing from the result (coordinated omission).

**p95 = 48 ms** means 95 of 100 requests were at least that fast. The median hides the bad ones.

**Names that come from libraries:** `@RabbitListener`, `RabbitTemplate`, `CorrelationData` (the handle for a
confirmation), `QueueBuilder`, `FanoutExchange`, `AnonymousQueue`, `AmqpHeaders.REDELIVERED` are Spring AMQP.
`GitProperties` and `BuildProperties` are Spring Boot.

---

## 7. Measurements

**Machine:** Intel Core i5-1035G1 laptop, WSL2 with 3.8 GiB RAM. App (all its processes together) on 2
logical CPUs, Postgres, Redis and RabbitMQ on 2, k6 on 4. Heap 256 MB per Java process. Fake AI. 60 PDFs
with 20 pages (60 chunks each) uploaded within 7 s, during 100 reads per second (`/me`, `/documents`,
`/notifications`, `/search`). Empty database at the start of each run. 3 rounds, variants in turns.
Raw data: `results/load-compare-20270102-110807.json`.

Median of 3 runs (lowest to highest):

| Variant | Commit | Documents/min | Reads p95, quiet | Reads p95, busy | Reads p99, busy |
|---|---|---|---|---|---|
| before: queue in memory | `e49f295` | 124 (91-147) | 39 ms (26-56) | 94 ms (53-377) | 218 ms (96-1211) |
| RabbitMQ, one process | `9033e65` | 146 (88-146) | 18 ms (15-38) | 48 ms (30-60) | 91 ms (65-241) |
| RabbitMQ, two processes | `9033e65` | 136 (125-147) | 24 ms (24-26) | 100 ms (70-134) | 175 ms (158-269) |
| two processes, 3 workers | `9033e65` | 176 (137-201) | 28 ms (24-30) | 392 ms (100-1257) | 713 ms (242-2477) |

**How to read it.** The ranges are wide and mostly overlap: it is a laptop, and round 1 was slow for
everyone. So:
- *RabbitMQ did not slow anything down.* It is **not** shown to be faster either: nothing in it should make
  reads faster, and the ranges overlap.
- *The split brought no gain* in documents or reads, and needs about 300 MB more memory.
- *Three workers* had the highest throughput in all three rounds. Their reads were by far the slowest in two
  rounds, and about as slow as the other split in the third.

In round 1 of "before", 4 of the 60 uploads and 84 reads were never sent, because k6 had too few free
virtual users while answers were slow. That run is kept in the table.

An earlier run with the old code alone (`results/load-before-20270102-102646.json`) gave 51 to 95
documents a minute, in the same setup but without taking turns. That is how much the laptop itself varies.

**Where the time goes** (median per document, one worker): about 360-550 ms in total, of which *saving*
305-470 ms, reading the text 32-54 ms, fake vectors 6-9 ms.

**Why saving is slow:** one test in an empty throwaway Postgres, 4,800 rows already there, 600 random vectors
added: **0.11 s without** the HNSW index, **6.2 s with** it. For each new vector, HNSW searches its
neighbours and links them. (Single reading; random vectors are harder than real ones.)

**What this means for real use:** with Gemini's free tier, our own limit is 50 chunks a minute after the first
20. A document with 60 chunks then takes about a minute, and the database half a second of it. So with the
free tier, **the AI quota is the real limit**. The load test shows what would come next.

### Breaking things on purpose (`failures.py`, commit `7e71f23`, one run)

| What happened | Result |
|---|---|
| Worker killed (SIGKILL) in the middle, 20 of 60 chunks stored | the web process kept answering; after a new worker was up: READY 4.8 s later, attempt 2, 60 chunks, **one** notification |
| RabbitMQ killed, then an upload | 202 in 33 ms, document stays UPLOADED |
| New, empty RabbitMQ | READY 14 s later, without anyone doing anything |
| Notifications | all three reached the stream in the web process, though the worker created them |

---

## 8. Build, run, test

### Once: RabbitMQ in `compose.yaml` (your step)

Add this service, and `rabbitmq:` under `volumes:` at the end of the file:

```yaml
  rabbitmq:
    # The queue between upload and processing. Needs 4.3 or newer (delayed repeats).
    image: rabbitmq:4.4.2-alpine
    # Its data folder is named after the host, so the name must stay the same.
    hostname: rabbitmq
    # Not root: an early healthcheck as root would create a file that the server can't read.
    user: rabbitmq
    environment:
      RABBITMQ_DEFAULT_USER: study
      RABBITMQ_DEFAULT_PASS: ${RABBITMQ_PASSWORD:-study-dev-only}
    ports:
      - "127.0.0.1:5672:5672"
    volumes:
      # Waiting messages survive 'docker compose down'.
      - rabbitmq:/var/lib/rabbitmq
    mem_limit: 256m
    healthcheck:
      test: ["CMD", "rabbitmq-diagnostics", "-q", "check_port_connectivity"]
      interval: 10s
      timeout: 10s
      retries: 10
```

`docker compose up -d --wait` then shows three healthy containers. RabbitMQ takes about 10 s and about
120 MB.

### Tests
`cd backend && mvn verify`: expect `Tests run: 222, Failures: 0` and `BUILD SUCCESS`.

### Run it
As before (README). The log says `Migrating schema "public" to version "10 - ingestion queue"` the first time.
`curl -s localhost:8080/health` shows `"commit"`: compare it with `git rev-parse --short HEAD`.

Look at the queues: `docker compose exec rabbitmq rabbitmqctl -q list_queues name messages`.

### Two processes (optional)
Terminal 1, web only: the usual command with `INGESTION_CONSUME=false` before `java`.
Terminal 2, documents: the same command from the same folder (both need the same `data/uploads`), with
`--server.port=8081` at the end.

### Measure again
`python3 scripts/load/run.py --label mine --rounds 1 now:HEAD:1:1` takes about 2 minutes. Everything must be
committed. `python3 scripts/load/failures.py` takes about 1.5 minutes.

---

## 9. Known limitations (honest list)

- **Measured on one laptop**, with random text, a fake AI and an empty database. HNSW gets slower with more rows;
  that is not measured.
- **The bottleneck is found, not fixed.** Ideas: cheaper index settings (`ef_construction`), half-precision
  vectors, a stronger database. Each could cost search quality, and the AI quota is the limit long before.
- **Two processes need a shared folder** for the uploaded files. On two machines we'd need object storage.
- The document process also answers HTTP requests. It should only be reachable from inside.
- **One RabbitMQ.** If its disk is lost, documents that were already sent wait until `lost-after` (2 h).
- Dead letters are turned into FAILED at once. What exactly went wrong is only in the log.
- A document that takes longer than 30 minutes may hit RabbitMQ's consumer timeout (its usual default; not
  tested). Ours are limited to 500,000 characters, roughly 10 minutes at 50 chunks a minute.
- While RabbitMQ is down, the app works, but the log gets about 3 lines a second (`Consumer raised exception`,
  `Attempting to connect`). Checked by starting the app without RabbitMQ: an upload was accepted, and the document
  was READY 1.6 s after RabbitMQ came up.

### Difficulties

[P5-01](../DIFFICULTIES.md#p5-01) the first load test measured Java's compiler ·
[P5-02](../DIFFICULTIES.md#p5-02) RabbitMQ died from a health check ·
[P5-03](../DIFFICULTIES.md#p5-03) a starter that doesn't exist in our version ·
[P5-04](../DIFFICULTIES.md#p5-04) a version check that never ended ·
[P5-05](../DIFFICULTIES.md#p5-05) a jar built in 1980

---

## 10. Interview questions (with answers)

**1. Why didn't you split the service, although you built a queue?**
I measured it. Processing waits for Postgres, not for the app, so a second process on the same hardware only
adds memory: 136 against 146 documents a minute, ranges overlapping. The queue pays off on its own, through
repeats and crash safety. The split is a switch, and the reason to use it would be isolation, not speed.

**2. A worker dies in the middle of a document. What happens?**
RabbitMQ sees the closed connection and delivers the message again. The next worker may take over a document
that is PROCESSING, with a higher attempt number. Chunks already stored are overwritten or reused. If the first
worker was only frozen, its attempt number no longer matches and it can't finish the document. I tested it with
SIGKILL: one result, one notification.

**3. What if the app crashes between the database commit and sending the message?**
The row still has `queued_at = NULL`. The relay finds it within 30 seconds after the restart and sends it. If the
crash comes after sending but before `queued_at` is saved, the message is sent twice, which is harmless.

**4. Your bottleneck is the vector index. Why not just add workers?**
I tried three. Throughput rose by about a third, but reads during the load went from about 100 to about 390 ms at
p95, because both use the same database CPUs. For a study app, quick answers matter more than upload speed.

**5. How do you know that your load test is right?**
At first it wasn't: Java's compiler used most of the CPU, so I made the warm-up longer. Requests start on a
fixed schedule, so slow moments can't hide. And variants take turns, because the laptop alone made the same
code almost twice as slow in one run.

---

## 11. Resume wording this phase supports

- "Load-tested the ingestion pipeline with k6, traced about 80% of processing time to pgvector HNSW index
  maintenance, and used the data to decide against a service split."
- "Built an at-least-once document pipeline on RabbitMQ (transactional outbox, idempotent consumers, fencing tokens,
  dead-letter queue); verified recovery from killed workers and a broker outage with no lost documents."

**Don't claim:** "microservices" (it is one application that can run as two processes), "improved throughput by X%"
(not shown), or "handles N users" (100 reads per second on a laptop is not a user count).
