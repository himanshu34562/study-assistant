# Phase 2: chunking + embeddings

Branch `phase-2-chunking-embeddings`, on top of `main` (`04344d9`).
150 tests, all green (WSL2 Ubuntu 24.04, Java 21 Temurin, Docker engine inside WSL, commit
`2c5dca9`). They were run in two parallel halves (143 + 7), not as one `mvn verify`.

Read this top to bottom once. Sections 4-6 are the reference you come back to.

---

## 1. What was built, in one screen

Upload a PDF or slide deck. In the background the app reads its text, cuts it into passages, turns
each passage into a vector (768 numbers that stand for its meaning) and stores both. Your open
connection then says "lecture.pdf is ready."

| Method and path | Who | Answer |
|---|---|---|
| `GET /documents`, `GET /documents/{id}` | token | as before, now with a moving `status` and a `failureReason` (null unless FAILED) |
| `POST /documents/{id}/retry` | token | 202, a FAILED document is tried again; 409 if it isn't FAILED; 404 if it isn't yours |
| `GET /notifications` | token | 200, your newest 50: `[{id, type, documentId, message, createdAt}]` |
| `GET /notifications/stream` | token | 200 `text/event-stream`, stays open; 429 when you already have 5 open |

`type` is `DOCUMENT_READY` or `DOCUMENT_FAILED`.

Status moves like this:

```
            worker claims it            all chunks stored
UPLOADED ---------------------> PROCESSING ---------------> READY
   ^  ^                            |   |
   |  +---- app restarted ---------+   +--- error ---> FAILED
   +------------------ POST /documents/{id}/retry -------+
```

Vector search works too (`ChunkSearch`), but only as Java code. It gets an HTTP endpoint with the
chat in Phase 3.

Why this phase exists: a chat model can't read all your notes for every question. RAG (retrieval
augmented generation) first finds the few passages that matter and gives only those to the model.
This phase builds the "find" half.

**Added beyond DESIGN.md:** the retry endpoint. Without it, a document that failed because the
daily AI quota was used up could only be uploaded again.

---

## 2. Pieces and commits

| Piece | Commit | What |
|---|---|---|
| fix | `5497f13` | P1-07: a rejected `JWT_SECRET` is no longer printed at startup |
| 2a | `198fb28` | Chunker and embedder moved out of `warmup`; page numbers; cuts between words |
| 2b | `332b6b3` | V3: `chunks` table, `vector(768)`, HNSW index; filtered search |
| 2c | `f62d65c` | Text per page or slide with Apache Tika, with limits |
| 2d | `919fc20` | Gemini embedder: batches, retry, backoff |
| 2e | `983476d` | Background processing, restart recovery, retry endpoint |
| 2f | `2c5dca9` | Notifications: stored, and pushed over SSE |

---

## 3. What happens to one upload

1. **Upload** (Phase 1 code). `DocumentService.upload` saves the file and the row (status
   `UPLOADED`), publishes `DocumentUploaded`, and the client gets its 202.
2. **Queue.** After the commit, `IngestionQueue.on(event)` hands the id to a worker thread and
   returns. The request thread does none of the slow work.
3. **Claim.** `Ingestor.process(id)` runs
   `UPDATE documents SET status='PROCESSING' WHERE id=? AND status='UPLOADED' RETURNING ...`.
   No row back means someone else has it, so it stops.
4. **Extract.** `TextExtractor` gives a `List<PageText>`: page number and text.
5. **Chunk.** `TextChunker.chunkPages` cuts each page into pieces of up to 1200 characters that
   overlap by up to 200.
6. **Skip what is done.** Chunks stored by an earlier attempt, with the same text and the same
   model, are not embedded again.
7. **Embed and store**, 20 chunks at a time. Each batch is saved in its own short transaction.
8. **Finish.** One transaction sets `READY` (or `FAILED` with a reason), publishes
   `DocumentProcessed`, and `NotificationListener.save` inserts the notification row in that same
   transaction.
9. **Push.** After that commit, `NotificationListener.push` writes to every open stream of that
   user.

If step 4, 5 or 7 throws, the document becomes `FAILED`. The user sees a sentence we wrote; the
stack trace goes to the log only.

---

## 4. Design choices and the alternatives we rejected

| Choice | Why | Rejected |
|---|---|---|
| The `documents` table is the real to-do list; events and the in-memory queue only make it fast | A crash or a full queue loses nothing: the startup requeue and the 30 s sweep find the rows again | Only an in-memory queue (loses work); a message broker now (Phase 5, when we can measure the need) |
| Claim with one `UPDATE ... WHERE status='UPLOADED'` | Check and change are one atomic step, so two workers can't both win | `SELECT` then `UPDATE` (a gap between them); a Java lock (useless once there are two processes) |
| No transaction around the whole job | It could run for minutes and would hold one of our 5 database connections | One big transaction |
| Our own `ThreadPoolExecutor` | Size, queue limit and shutdown behaviour are visible in one place | `@Async` (hides the queue, and its error handling surprises people); virtual threads for the workers (we *want* only 1 at a time, for memory) |
| 1 worker | 256 MB heap, and the AI quota is the limit anyway | More workers: a config change, but not measured |
| Each page is chunked alone | Every chunk has exactly one page to cite | Chunking the whole text: a chunk could span pages |
| Chunk by characters, cut at spaces | Simple and predictable; far under the model's 8,192-token limit | Counting tokens (needs the model's tokenizer); cutting by meaning (more AI calls) |
| `gemini-embedding-2` | No shutdown date listed; returns normalized vectors at reduced sizes | `gemini-embedding-001`: shuts down 2028-05-14, and must be normalized by hand |
| 768 dimensions | One of Google's recommended sizes, and a quarter of the storage of 3072. pgvector's HNSW index accepts at most 2,000 dimensions for `vector` | 3072 (can't be indexed as `vector`) |
| Plain REST with `RestClient` | One endpoint, and every step is visible | Google's SDK, Spring AI (a large dependency for one call) |
| Hand-written `Retrier` | The server can say how long to wait, and that should win | Spring's `RetryTemplate` |
| HNSW index with `iterative_scan` | Keeps searching until k rows pass the owner filter | Plain HNSW: filters after the search, so it can return too few rows; no index: correct but reads every chunk |
| Save the notification in the same transaction as `READY`, push after the commit | Status and notification can't disagree, and nobody hears about something rolled back | Saving after the commit: a crash in between loses the notification. The price of our way: if the insert fails, the status change fails too |
| SSE (Server-Sent Events) | We only send from server to client; it is plain HTTP, so the JWT filter just works | WebSocket (two-way, its own protocol and auth); polling (slow or wasteful) |
| Stream ends when the token expires | An open connection must not outlive the login | Ignoring expiry: a stolen token would listen forever |

---

## 5. File-by-file walkthrough

Paths are under `backend/src/main/java/io/github/himanshu34562/study/`.

### 5.1 `common/ai`: the AI layer

- **`EmbeddingProvider`**: the interface everyone uses. `embed(texts)` for passages,
  `embedQuery(question)` for a search, `dimensions()`, `modelName()`. Passages and questions are
  separate because Gemini wants a different prefix for each.
- **`FakeEmbedder`**: no network, same input gives same output. It compares words, not meaning.
  All tests use it.
- **`GeminiEmbedder`**: one HTTP POST to `models/gemini-embedding-2:batchEmbedContents` per
  `embed()` call. The key goes in the `x-goog-api-key` header, never in the URL. It checks that
  the answer has the right number of vectors, each 768 long. 429 and 5xx are marked retryable; a
  daily-quota 429 and other 4xx are not, because they would fail the same way again.
- **`Retrier`**: runs an action up to 6 times. Waits about 2, 4, 8, 16, 32 s, with a random part,
  or longer if the server asks. Gives up at once if asked to wait over 65 s.
- **`EmbeddingException`**: carries `retryable` and `retryAfter`, so `Retrier` needs to know
  nothing about HTTP.
- **`EmbeddingProperties`**: the `app.embedding` settings. Its `toString` hides the key.
- **`AiConfig`**: picks Gemini or the fake. No key means the app refuses to start and says which
  variable to set.

### 5.2 `documents`: small additions

- **`DocumentProcessing`** (public): the only door for other modules. `claim`, `markReady`,
  `markFailed`, `waiting`, `requeueInterrupted`, `readyDocumentIds`. The status rules stay in the
  module that owns the table.
- **`DocumentRepository`**: the SQL behind those methods. `finish` has `AND status='PROCESSING'`,
  so a late worker can't overwrite a newer state.
- **`DocumentStorage.open`**: reads a stored file back.
- **`DocumentService.retry`** and `POST /documents/{id}/retry`.

### 5.3 `ingestion`: the pipeline

- **`IngestionQueue`**: the worker pool. Work arrives in three ways: the event after an upload,
  the startup requeue (`@PostConstruct`), and the sweep (`@Scheduled`, only when idle). At
  shutdown it interrupts the worker; that document stays `PROCESSING` and the next start requeues it.
- **`Ingestor`**: steps 3 to 8 of section 3. It decides what each kind of failure means.
- **`TextExtractor`**: runs Tika in its own thread with a 2-minute limit. The parser is picked from
  the type detected at upload.
- **`PageCollector`**: receives Tika's output piece by piece and keeps only text inside pages and
  slides. Stops at 500,000 characters. Removes control characters, because Postgres `text` can't
  hold NUL.
- **`TextChunker`**, **`Chunk`**, **`PageText`**: from Phase 0, now with page numbers and cuts
  between words.
- **`ChunkRepository`**: saves batches, and runs the vector search.
- **`ChunkSearch`** (public): "the k passages of this user's READY documents closest to this
  question". Phase 3's entry point.
- **`DocumentProcessed`** (public event), **`IngestionException`** (its message is for the user),
  **`IngestionProperties`**, **`IngestionConfig`**.

### 5.4 `notification`: new module

- **`NotificationListener`**: `save` inside the transaction, `push` after it.
- **`NotificationStreams`**: the open connections, in a map from user to streams.
  - It **registers the stream first and then reads what was missed**. The other order has a gap
    in which a new notification reaches neither. The overlap could send one twice, so each stream
    remembers the ids it replayed.
  - Every 15 s it writes a comment line (`:heartbeat`). That keeps proxies from closing a quiet
    connection, and it is how the server finds out that a client is gone.
  - When the app closes it ends all streams first. Otherwise Spring Boot's graceful shutdown
    would wait for them.
- **`NotificationController`**, **`NotificationRepository`**, **`Notification`**,
  **`NotificationView`** (what the client sees, without the user id).

### 5.5 Migrations

- **V3**: the `vector` extension, `documents.failure_reason`, the `chunks` table (primary key
  `document_id, chunk_index`), the HNSW index, and a partial index on waiting documents.
- **V4**: the `notifications` table. Its `uuidv7` id is time-ordered, so "everything after id X"
  is a simple comparison. The same id is the SSE event id.

### 5.6 Tests

| Test | Proves |
|---|---|
| `TextChunkerTest` | sizes, overlap, word boundaries, page numbers |
| `TextExtractorTest` | real PDF, PPT, PPTX; encrypted, damaged, too long, too slow |
| `RetrierTest`, `GeminiEmbedderTest` | waiting times; the HTTP exchange against a small local server that plays Gemini |
| `ChunkRepositoryTest` | vector search on real pgvector; only your documents, only one model |
| `IngestorTest` | batches, skipping finished chunks, each kind of failure, shutdown |
| `IngestionIntegrationTest` | upload to READY through the whole app, damaged file, retry, crash recovery |
| `NotificationStreamOverHttpTest` | real connection: 20-page PDF, replay, privacy, token expiry, the limit of 5 |
| `ModularityTest` | no module reaches into another's internals, no cycles |

---

## 6. Library calls and annotations, explained simply

| Term | From | What it does |
|---|---|---|
| `ThreadPoolExecutor(core, max, ..., queue, factory)` | Java | a fixed team of threads that take jobs from a queue. A full queue throws `RejectedExecutionException` |
| `shutdownNow()` | Java | interrupts running threads and drops waiting jobs |
| `Thread.interrupt()` / `InterruptedException` | Java | a polite "please stop". Sleeping code throws; whoever catches it must stop or set the flag again |
| `FutureTask.get(timeout)` | Java | wait for a result, but not forever |
| `Thread.startVirtualThread` | Java 21 | a very cheap thread, good for waiting on the network |
| `ReentrantLock`, `tryLock` | Java | a lock; `tryLock` gives up at once if it is taken |
| `ConcurrentHashMap.compute` | Java | read and change one key with nobody in between |
| `@EventListener` | Spring | call this method when the event is published, in the same thread and transaction |
| `@TransactionalEventListener` | Spring | the same, but only after the transaction commits |
| `TransactionTemplate` | Spring | a transaction around a block of code. `@Transactional` would not work here: it only acts on calls from outside the class |
| `@Scheduled(fixedDelayString)` + `@EnableScheduling` | Spring | run again and again, with this pause after each run |
| `@PostConstruct` / `@PreDestroy` | Jakarta | after the bean is built / before it is thrown away |
| `SseEmitter` | Spring MVC | a response that stays open. The request thread is released; any thread can `send` later |
| `RestClient` | Spring | HTTP client. Turns 4xx/5xx into exceptions |
| `DefaultHandler` (`startElement`, `characters`, `endElement`) | Java (SAX) | reads XML as a stream of events instead of loading it whole |
| `vector(768)`, `<=>` | pgvector | a column of 768 numbers; cosine distance (0 = same direction) |
| `USING hnsw (... vector_cosine_ops)` | pgvector | a graph of neighbours: approximate, but visits few rows |
| `SET LOCAL hnsw.iterative_scan` | pgvector | keep searching until enough rows pass the `WHERE`; lasts until the transaction ends |
| `ON CONFLICT ... DO UPDATE` | Postgres | insert, or replace the row if the key exists |
| partial index (`WHERE status='UPLOADED'`) | Postgres | indexes only the waiting rows, so it stays tiny |

---

## 7. How the modules connect

```
auth ------> common
documents -- publishes DocumentUploaded --> ingestion -- publishes DocumentProcessed --> notification
ingestion -> documents (DocumentProcessing), common.ai (EmbeddingProvider)
warmup ----> ingestion, common.ai
```

`documents` doesn't know that `ingestion` exists, and `ingestion` doesn't know `notification`.
That is what events buy us: in Phases 5 and 6 these arrows can become messages between services.

---

## 8. Build, run, test

### Tests (Docker must be running; no Gemini key needed)
```bash
cd ~/final_projects/study-assistant/backend
mvn verify
```
Expected at the end:
```
[INFO] Tests run: 150, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```
If VS Code is open and you see "Unresolved compilation problem", read
[P2-01](../DIFFICULTIES.md#p2-01).

### Run the real app (your infra steps)

1. **Gemini key.** At <https://aistudio.google.com/apikey> create a key. At
   <https://aistudio.google.com/rate-limit> write down RPM, TPM and RPD for `gemini-embedding-2`
   on the free tier. Google's documentation doesn't publish these numbers.
2. **`.env`** in the repo root: `cp .env.example .env`, then fill in `JWT_SECRET`
   (`openssl rand -base64 48`) and `GEMINI_API_KEY`. To try the app without AI, set
   `EMBEDDING_PROVIDER=fake` instead.
3. **Database:** `docker compose up -d --wait`. Expected: `Healthy`.
4. **Build and start:**
   ```bash
   cd backend && mvn -q -DskipTests package &&
   set -a && source ../.env && set +a &&
   java -Xmx256m -jar target/study-backend-0.1.0-SNAPSHOT.jar
   ```
   The first start applies V2, V3 and V4. The log ends with `Started StudyApplication`.
5. **Second terminal: log in and listen.**
   ```bash
   TOKEN=$(curl -s localhost:8080/auth/login -H 'Content-Type: application/json' \
     -d '{"email":"asha@example.com","password":"correct horse battery"}' | sed -E 's/.*"accessToken":"([^"]+)".*/\1/')
   curl -N localhost:8080/notifications/stream -H "Authorization: Bearer $TOKEN"
   ```
   Expected: `:connected`, then `:heartbeat` every 15 s. `-N` stops curl from buffering.
6. **Third terminal: upload** (run the `TOKEN=` line again here first). Use class notes only:
   Google may read free-tier input.
   ```bash
   curl -s localhost:8080/documents -H "Authorization: Bearer $TOKEN" -F file=@lecture.pdf
   ```
   Expected in the second terminal after a while:
   ```
   id:01a2...
   event:notification
   data:{"id":"01a2...","type":"DOCUMENT_READY","documentId":"...","message":"lecture.pdf is ready.","createdAt":"..."}
   ```

This was tried once on 2027-01-01 (commit `2c5dca9`) with the packaged jar, a throwaway Postgres
container and the **fake** embedder, not Gemini and not your database. A generated 20-page PDF
became READY with 60 chunks covering all 20 pages, and `curl -N` printed the notification.
Single readings, not benchmarks: processing took 863 ms, startup 7.2 s, memory (RSS) 274 MB
afterwards, and shutdown with the stream still open 172 ms. Starting without a key stopped with
`No Gemini key: put GEMINI_API_KEY in the environment, or set EMBEDDING_PROVIDER=fake to run without AI`.

**With the real Gemini service** (2027-01-01, commit `14c77db`, the Compose database, generated PDFs):
- A 20-page PDF with one topic per page became READY: 20 vectors in one call, 768 numbers each,
  length 1.0000, model `gemini-embedding-2-768`. A 60-chunk PDF (3 calls) became READY too. No 429.
- Meaning works. "Why are programs stuck waiting on one another?" found the deadlock page first
  (0.787, next 0.636), and "Who wrote a famous tragedy about a Danish prince?" found the Hamlet page.
  4 of 4 questions found the right page. They were asked by a script with the same query prefix and
  SQL operator, not through `ChunkSearch`. Four easy questions are a check, not an accuracy score.
- A damaged PDF became FAILED with its reason; retry gave 202, and 409 for a READY document.
- Neither secret appeared in the app's log.
- Single readings, not benchmarks: 3.0 s for 20 chunks, 5.9 s for 60.

---

## 9. Known limitations (honest list)

- **Little real Gemini traffic so far:** two small generated PDFs, no real class file. Batches of 20
  work; the maximum is unknown. A real 429 has never happened, so the retry is proven only against the
  local stand-in.
- **Free-tier limits are unknown to us** until you read them in AI Studio. Batch size, waiting
  times and the 500,000-character limit may need tuning then.
- **No search quality numbers.** Chunk size 1200/200 is a common starting point, not a measured
  optimum. Phase 3 has an evaluation set.
- **No performance numbers.** Nothing was benchmarked in this phase.
- **Scanned PDFs fail** with a clear message: there is no OCR. Pictures, and the speaker notes of
  slides, are ignored ([P2-03](../DIFFICULTIES.md#p2-03)).
- **One copy of the app only.** The startup requeue would reset work that another copy is doing,
  and a push reaches only connections in the same process. Phases 5 and 6 address this.
- **A stuck `PROCESSING` is possible without a crash**: if the database is down at the moment we
  write READY or FAILED, the row stays until the next restart.
- **A hostile file can still hurt.** Time and text output are limited, but parsing runs inside our
  process. Java can't kill a thread that ignores interrupts, and a memory-hungry file shares our
  256 MB heap. A separate service (Phase 5) isolates it.
- **The same file uploaded twice is embedded twice.** `sha256` is stored but not used yet.
- **The replay sends at most 100 missed notifications**, and the list shows the newest 50. There is
  no "read" mark yet.
- **Replay relies on ids being in commit order.** That holds with one worker. With several, a
  notification could commit late with an older id and be skipped by the replay; it would still be
  in `GET /notifications`.

### Difficulties

Newest first, each with the exact error, root cause, fix and lesson:

Pieces 2d, 2e and 2f had no problem worth an entry.

- [P2-03](../DIFFICULTIES.md#p2-03): PowerPoint template text showed up as if it were lecture content
- [P2-02](../DIFFICULTIES.md#p2-02): sample slides could not be created with the libraries Tika brings in
- [P2-01](../DIFFICULTIES.md#p2-01): tests failed because VS Code and Maven share one build folder

---

## 10. Interview questions (with answers)

**1. The app crashes while a document is half processed. What happens?**
The row still says `PROCESSING`. At the next start, before the web server accepts requests, those
rows go back to `UPLOADED`, and the sweep hands them to the worker. Batches that were stored
before the crash are recognised by index, text and model, so only the missing chunks are embedded.
Storing is an upsert on `(document_id, chunk_index)`, so repeating it can't create duplicates.

**2. Why is saving the notification inside the transaction, but pushing it outside?**
Saving inside means the status and the notification are committed together or not at all. Pushing
can't be rolled back, so it must wait until the commit is certain. If the app dies between the two,
the row is there and the client gets it when it reconnects with `Last-Event-ID`.

**3. What is the trap with a vector index and a `WHERE` filter?**
HNSW is approximate: it collects a limited number of nearest neighbours and the filter is applied
afterwards. If most neighbours belong to other users, few or no rows remain, even though matches
exist. pgvector's `iterative_scan` continues the search until enough rows pass. Alternatives are
partitioning, or an exact scan when one user has few chunks.

**4. Why add randomness (jitter) to exponential backoff, and when should you not retry?**
Callers that failed together would otherwise all return at the same moment and overload the service
again. Don't retry what can't succeed: a bad key, a bad request, or a used-up daily quota. And when
the server says how long to wait, believe it.

**5. Why SSE and not WebSocket, and how do you authenticate it?**
Messages go one way only. SSE is an ordinary HTTP response that stays open, so the normal JWT filter
protects it. The browser's `EventSource` can't send an `Authorization` header, so the frontend will
read the stream with `fetch()`. A token in the URL would end up in logs. The stream closes when the
token expires.

---

## 11. Resume wording this phase supports

Supported by the code and tests now:
- "Built an asynchronous document pipeline (Java 21, Spring Boot) that extracts, chunks and embeds
  PDFs and slides into PostgreSQL/pgvector, with idempotent batches, crash recovery and retry with
  exponential backoff."
- "Implemented per-user vector search (HNSW, cosine) and real-time status updates over Server-Sent
  Events with JWT authentication and replay after a reconnect."

Not supported yet: any number for speed, scale, or search accuracy; "microservices". "Integrated
Gemini embeddings" is now true (real run, section 8).
