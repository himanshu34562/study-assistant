# Decisions

One line of context, the choice, and why. The newest are at the bottom. The rejected
alternatives for Phase 1 are in `docs/phases/phase-1-auth-upload.md`, section 4.
A service split is only added here with the measurement that justified it.

## Before Phase 1 (design, Dec 2026)

| # | Date | Decision | Why |
|---|---|---|---|
| 0.1 | 2026-12 | Java 21 (Temurin), Maven, Spring Boot 4.1.x | LTS Java; Boot 4.1 current line; stay on 4.1.x (4.2 exists) |
| 0.2 | 2026-12 | Modular monolith first (`auth`, `documents`, `ingestion`, `chat`, `agent`, `notification`, `common`) | Split only for measured reasons, logged here |
| 0.3 | 2026-12 | Postgres + pgvector in Docker Compose; Redis for cache/rate limits; queue in Phase 5 (RabbitMQ or Redis Streams, not Kafka) | One database for rows and vectors; Kafka too heavy for 3.8 GiB RAM |
| 0.4 | 2026-12 | Free AI only: Gemini free tier (chat + embeddings), Ollama tiny embedder as fallback; behind our `ChatProvider` / `EmbeddingProvider` with fakes for tests | No cost; tests and load tests run offline |
| 0.5 | 2026-12-25 | Testcontainers in Phase 0, one shared Postgres per test run | Real SQL in tests from the start; memory |
| 0.6 | 2026-12-25 | Phase 0 warmup code stays in `warmup`; moves with `git mv` in Phase 2 | Keeps history; Phase 2 is where it gets real callers |

## Phase 1 (auth + upload)

| # | Date | Decision | Why |
|---|---|---|---|
| D1 | 2026-12-25 | `JdbcTemplate` + our own repositories (no JPA, no Spring Data) | Visible SQL; pgvector queries later |
| D2 | 2026-12-25 | JWT via Spring Security resource server (Nimbus), HS256, `JWT_SECRET` from env, no default; RS256 in Phase 6 | One issuer and verifier for now; no hand-written crypto |
| D3 | 2026-12-25 | Access token only, 60 min, `sub` = user id; ids are Postgres `uuidv7()` | Smallest working design; time-ordered, unguessable ids |
| D4 | 2026-12-25 | Uploads on local disk (`app.storage.dir`, default `./data/uploads`), 25 MB, PDF/PPT/PPTX; metadata row in Postgres | Free and simple; `DocumentStorage` interface allows S3/MinIO later |
| D5 | 2026-12-25 | GitHub Actions CI from Phase 1 | Repo is on GitHub; every push runs `mvn verify` |
| D6 | 2026-12-25 | Spring Modulith 2.1.x for a module verification test (2.1.3 used) | The build fails if a module reaches into another's internals |
| D7 | 2026-12-26 | Errors are RFC 9457 problem details everywhere (MVC, validation, security filters) | One error format for clients |
| D8 | 2026-12-27 | Signup answers 409 for a taken email; login gives one 401 for every failure and always runs BCrypt | Usability at signup; no enumeration (message or timing) at login |
| D9 | 2026-12-27 | Passwords: 8+ characters, at most 72 UTF-8 bytes (`@MaxUtf8Bytes`); BCrypt strength 10 | BCrypt reads only 72 bytes; reject rather than truncate |
| D10 | 2027-01-01 | Upload type checked by magic bytes and extension; storage key `<ownerId>/<docId>`; staged temp file + atomic move | Never trust client content type or names; no half files |
| D11 | 2027-01-01 | Upload answers 202 Accepted + `Location`; status starts `UPLOADED`; `DocumentUploaded` event | Processing is asynchronous from Phase 2 on |
| D12 | 2027-01-01 | Another user's document answers 404; owner filter in every SQL query | No existence leak; ownership can't be forgotten in a controller |
| D13 | 2027-01-01 | Keyset pagination for document lists (`before` cursor, limit 1-100, default 20) | Constant cost per page; stable under inserts |
| D14 | 2027-01-01 | From 2027-01-01 Claude writes the code and tests; the person reviews per phase and owns infra | Resume deadline; learning moves to the phase notes in `docs/phases/` |

## Phase 2 (chunking + embeddings)

The rejected alternatives are in `docs/phases/phase-2-chunking-embeddings.md`, section 4.

| # | Date | Decision | Why |
|---|---|---|---|
| D15 | 2027-01-01 | `gemini-embedding-2` at 768 dimensions, over plain REST; stored as model `gemini-embedding-2-768` | No shutdown date listed (`gemini-embedding-001` ends 2028-05-14); normalized at 768; fits pgvector's HNSW limit |
| D16 | 2027-01-01 | Chunks of 1200 characters, overlap 200, cut at spaces, never across pages | One page per citation; a starting value to be measured in Phase 3 |
| D17 | 2027-01-01 | Apache Tika 4.3.0, only the PDF and Microsoft modules; 500,000 characters and 2 minutes per file | One API for three formats; uploaded files are untrusted |
| D18 | 2027-01-01 | The `documents` table is the work list; in-memory queue, 1 worker, startup requeue, 30 s sweep | Nothing is lost in a crash, without a broker before Phase 5. Only valid for one copy of the app |
| D19 | 2027-01-01 | Chunks are upserted per batch and finished ones are skipped on a retry | Repeating work is safe and doesn't spend AI quota twice |
| D20 | 2027-01-01 | `POST /documents/{id}/retry`, not in DESIGN.md | Otherwise a document that failed on a used-up quota must be uploaded again |
| D21 | 2027-01-01 | Notification saved in the READY/FAILED transaction, pushed after the commit | Status and notification can't disagree |
| D22 | 2027-01-01 | SSE streams end at token expiry, at most 5 per user, heartbeat every 15 s, replay by `Last-Event-ID` | A connection must not outlive the login; bounded resources; nothing missed in a reconnect |

## Phase 3 (RAG chat + frontend)

The rejected alternatives are in `docs/phases/phase-3-rag-chat.md`, section 4.

| # | Date | Decision | Why |
|---|---|---|---|
| D23 | 2027-01-01 | Chat model `gemini-3.5-flash-lite`, fallback `gemini-3.1-flash-lite` (the person's choice) | Both tested with the real key; 2.5 is closed to new users. 3.1 may be shut down from 2027-05-07: replace it before |
| D24 | 2027-01-01 | `generateContent`, not Google's newer Interactions API | Works and keeps the conversation on our side; only `GeminiChat` would change |
| D25 | 2027-01-01 | `ChatProvider.chat(messages)` without the `tools` parameter of DESIGN.md until Phase 4 | Nothing uses it yet |
| D26 | 2027-01-01 | `[n]` citations in the text, checked against the passages, stored with a copy of filename, page and text | An invented source can't be shown; old answers keep their evidence |
| D27 | 2027-01-01 | Embedding cache = the `chunks` table, found by content hash | No second copy of the vectors |
| D28 | 2027-01-01 | Redis only for rate limits and the answer cache; the app works without it | A helper must not become a single point of failure |
| D29 | 2027-01-01 | Answer cache key = user + library version + prompt version + question, 1 day; first questions only | No deleting on changes; follow-ups depend on their history |
| D30 | 2027-01-01 | Frontend without UI library, router or Markdown; token in `sessionStorage`; Vite proxy instead of CORS | Small enough to learn; text is never inserted as HTML |
| D31 | 2027-01-01 | Evaluation on synthetic notes first, results in `results/` | Nothing private goes to Google. Too easy (100%), so a real lecture followed the same day: hit@1 29/34, hit@3 34/34 |
| D32 | 2027-01-01 | Embedding limits: 100 texts a minute in total, documents 50 + 20 burst, questions 20 + 10 burst | AI Studio: 100 RPM, 30K TPM, 1,000 RPD, and every text counts (P3-03) |
| D33 | 2027-01-01 | Chat limit stays 10 a minute + burst 5, for each model | AI Studio: 15 RPM, 250K TPM, 500 RPD for each of the two models, so 10 + 5 is exactly the most we may send |
| D34 | 2027-01-02 | Own agent loop, no framework; at most 6 rounds, 12 tool calls, 60 s, and no tools in the last round | To learn it, and because only code can guarantee an end |
| D35 | 2027-01-02 | Chat and assistant are separate modes and endpoints, sharing conversations | A plain question costs one model call and can be cached; the agent needs at least two |
| D36 | 2027-01-02 | No tool deletes; tools get the user from the token and see small numbers instead of ids | A misled agent can only do things that can be undone, and only for its own user |
| D37 | 2027-01-02 | Quizzes come from a separate, forced tool call; our code checks and shuffles them; answers stay on the server until checked | Structure from a schema, trust from code |
| D38 | 2027-01-02 | One stored summary per document, attached word for word by our code | Saves quota; the agent can't change it |
| D39 | 2027-01-02 | If the model fails after a tool has run: 200 with the list of what was done | A 503 would invite a repeat and a second quiz |
| D40 | 2027-01-02 | `DELETE /documents/{id}` (not in DESIGN.md): row first, then file; 409 while PROCESSING; quotes in old answers stay | A leftover file is harmless, a row without its file is not |

## Phase 5 (load test and queue)

Measurements and rejected alternatives: `docs/phases/phase-5-queue.md`, sections 4 and 7.

| # | Date | Decision | Why |
|---|---|---|---|
| D41 | 2027-01-02 | RabbitMQ 4.4 (4.3 or newer needed), quorum queues, not Redis Streams | Repeats with a pause, delivery counter and dead letters are built in |
| D42 | 2027-01-02 | The `documents` table is the outbox (`queued_at`), with publisher confirms | Row and "must be sent" are one commit; no extra table |
| D43 | 2027-01-02 | The queue repeats only crashes and database trouble, 3 times; file and AI errors are FAILED at once | The AI client already retries; multiplying retries makes an outage worse |
| D44 | 2027-01-02 | A repeated message may take over a PROCESSING document; `attempt` is the fencing token | Immediate recovery without leases, and the old worker can't finish |
| D45 | 2027-01-02 | **Ingestion is not split off by default**; it can run as a second process (`INGESTION_CONSUME`) | Measured: 136 against 146 documents/min, reads not calmer, about 300 MB more. About 80% of the time is spent in Postgres (HNSW). `results/load-compare-20270102-110807.json` |
| D46 | 2027-01-02 | One worker stays the default | Three gave about 30% more documents than one in the same setup, but reads at p95 went from about 100 to about 390 ms |
| D47 | 2027-01-02 | Notifications go through a fanout exchange to every process | Needed as soon as a second process exists; also allows several web processes |
