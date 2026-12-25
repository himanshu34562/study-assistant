# Study Assistant: Design v1

Dec 9, 2026 · @Shy's

## Summary and constraints

We build one Spring Boot app (a modular monolith) with six modules, run it next to Postgres + pgvector in Docker Compose, and split it into services only when a measurement in Phase 5 to 7 justifies it. The app is an AI study assistant: upload PDFs and PPTs, chat with them with citations, and have an agent make quizzes, summaries and a revision list.

| Constraint | What it means for the design |
| --- | --- |
| Laptop has about 8 GB RAM; WSL sees 3.8 GiB | No local chat model. Each JVM capped at 256 to 384 MB heap. At most 3 to 4 app processes running at once. |
| Free AI only | Gemini API free tier for chat and embeddings. Ollama with a tiny embedding model as optional fallback. No paid APIs. |
| Person is new to Java and frontend | Plain-Java warmups before Spring. React + TypeScript only from Phase 3, kept minimal. |
| Resume target: product SDE, backend or full-stack | Every claim (latency, throughput, why we split) comes from a benchmark in `results/` with machine and commit recorded. |
| Quality over speed, 20+ hours a week | Each phase ends with tests, a quiz and a merge after approval. |

Stack: Java 21 (Temurin), Maven (version as mvn -v reports it, 3.10.2 on this machine), Spring Boot 4.1.x ([4.1.2 release](https://spring.io/blog/2026/10/23/spring-boot-4-1-2-available-now/)), PostgreSQL + pgvector, Redis, RabbitMQ or Redis Streams (decided in Phase 5), React + TypeScript (Vite).

## Architecture

One deployable Spring Boot app holds six modules that talk only through each module's public API or through events. That boundary is what later lets us cut a module out into its own service without rewriting it.

&#91;embedded content: monolith architecture · 6 modules, 3 outside systems\]

The browser only talks to the one app; inside it, an upload flows from documents to ingestion to notification as events.

| Module | Owns | Talks to others by |
| --- | --- | --- |
| auth | users table, signup and login, BCrypt password hashing, JWT issue and verify, the Spring Security filter | every request passes its JWT filter; other modules only see a `userId` |
| documents | upload endpoint, file storage on a Docker volume, document metadata and status (UPLOADED, PROCESSING, READY, FAILED) | publishes `DocumentUploaded` event |
| ingestion | text extraction (Apache Tika for PDF and PPT), chunking with overlap, embedding, writing chunks + vectors to pgvector | listens for `DocumentUploaded`, publishes `DocumentProcessed` |
| chat | embed the question, top-k vector search over the user's own chunks, prompt with numbered sources, answer with citations (document, page or slide, chunk) | calls the ingestion module's search API |
| agent | tool-calling loop with tools: search docs, make quiz, summarize, add to revision list, list revision items | calls chat and documents through their APIs |
| notification | stores notifications and pushes them to the browser with Server-Sent Events (SSE) | listens for `DocumentProcessed` |

Shared code lives in `common` (error handling, the AI interfaces in the next section). A Spring Modulith verification test fails the build if one module reaches into another module's internals, so the boundaries are checked, not just promised.

Upload flow in the monolith:

1. The browser sends the file with its JWT; auth checks the token.
2. documents saves the file and a row with status UPLOADED, publishes `DocumentUploaded`, and returns 202 Accepted at once.
3. ingestion picks up the event on a background thread pool: extract, chunk, embed in batches, store vectors.
4. ingestion marks the document READY (or FAILED) and publishes `DocumentProcessed`.
5. notification pushes "your document is ready" over SSE.

In Phase 5 the in-process event in step 3 becomes a message on a queue, so ingestion can run as its own service and retry on failure. That is the first split, and the load test decides if it is worth it.

**Notifications and the JWT.** The browser's built-in `EventSource` cannot send an `Authorization` header, so we do not use it. The frontend opens the SSE stream with `fetch()` and reads the response body as a stream, so it sends the JWT header like any other request and the server's JWT filter needs no special case. In Phase 2, before the frontend exists, we test the stream with `curl -N -H "Authorization: Bearer <token>"`. Fallback if the fetch approach causes trouble: a single-use ticket valid for 60 seconds, fetched with the JWT and passed as a query parameter. A long-lived JWT never goes in a URL, because URLs end up in logs and browser history.

## AI layer

All AI calls go through two interfaces we write ourselves, with Gemini as the main implementation, Ollama as an optional embedding fallback, and fakes for tests and load tests.

| Interface | Main | Fallback | Test double |
| --- | --- | --- | --- |
| embedding: `List<float[]> embed(List<String> texts)`, plus `int dimensions()`, `String modelName()` (stored as `embedding_model`) and a default `embedOne(String)` (added Dec 12, 2026) | Gemini embedding model, output size set to 768 | Ollama `nomic-embed-text` (768) | `FakeEmbedder`: deterministic vectors from a hash, no network |
| chat: `ChatResult chat(List<Message> messages, List<ToolSpec> tools)` | Gemini Flash (free tier) | none, by your rule: no local chat model | `FakeChat`: canned answers and tool calls |

How we build it:

- First implementation by hand with Spring's `RestClient` against the Gemini REST API, so you see the HTTP, JSON, timeouts and retries yourself. Later we can add a Spring AI adapter ([Google GenAI chat](https://docs.spring.io/spring-ai/reference/api/chat/google-genai-chat.html), which supports an API key and tool calling) and compare the two in `DECISIONS.md`.
- Each chunk row stores `embedding_model` next to its vector. Vectors from two models live in different spaces even at the same size, so switching to the fallback means re-embedding, never mixing. A script does the re-embed.
- 768 dimensions keeps vectors small and inside pgvector's index limit for the `vector` type.

Free tier rules the design must respect:

- Rate limits are per Google Cloud project, and daily quotas reset at midnight Pacific time, which is 1:30 PM IST in winter and 12:30 PM IST while the US is on daylight time (March to November) ([rate limits](https://ai.google.dev/gemini-api/docs/rate-limits)). Current numbers per model are on the AI Studio rate limit page; we record them in `docs/` when we start, not from memory.
- We batch embedding calls, retry 429 errors with exponential backoff, cache embeddings by a SHA-256 of the chunk text, and put a Redis token bucket in front of Gemini. That is where caching and rate limiting come in naturally.
- Google may use free tier inputs and outputs to improve its products, and human reviewers may read them. The terms say not to send sensitive, confidential or personal information ([Gemini API terms](https://ai.google.dev/gemini-api/terms-archive/terms_09_25_25)). Class notes are fine; nothing personal.
- Load tests use the fakes, so we measure our own system and not Google's quota. Real Gemini numbers come from small, separately labelled runs.

## Memory budget

The monolith phases fit in WSL's 3.8 GiB; the microservice phases only fit if we run a few services at a time. The figures below are approximate planning numbers, not measurements. We replace them with `docker stats` and `ps` readings in Phase 0 and Phase 5.

| Process | Planned cap | How it is capped |
| --- | --- | --- |
| VS Code server + Java language server | about 1 to 1.5 GB | largest single cost; close other windows |
| Spring Boot app (each JVM) | heap 256 MB, about 400 MB total | `-Xmx256m -XX:MaxMetaspaceSize=128m`, `mem_limit` in Compose |
| PostgreSQL + pgvector | about 200 MB | `shared_buffers=64MB`, `mem_limit: 256m` |
| Testcontainers Postgres (only while `mvn verify` runs) | about 200 MB | one shared container for the whole test run (singleton pattern); stop the Compose Postgres during tests if memory is tight |
| Redis | under 50 MB | `maxmemory 32mb` |
| RabbitMQ (if chosen) | about 150 MB | `mem_limit: 256m`; Redis Streams costs nothing extra |
| Vite dev server (frontend) | about 200 MB | only running while doing frontend work |

Rules: Compose profiles (`core`, `ingest`, `chat`, ...) start only what the current task needs. In Phases 6 and 7, two or three services run as containers and the one being worked on runs from the IDE. Kubernetes (kind or k3d) is tried in Phase 7 only if a measured run shows it fits.

One check before Phase 5: run `systeminfo | findstr /C:"Total Physical Memory"` in PowerShell. If the laptop really has 8 GB, a `.wslconfig` with `memory=5GB` gives WSL more room while leaving about 3 GB for Windows.

## Repo layout and build

One new repo, `~/final_projects/study-assistant`, built by one Maven `pom.xml` for the backend, with Docker Compose for everything around it.

```
study-assistant/
├── backend/
│   ├── pom.xml                      # the one build file: plain Java for the warmups,
│   │                                # then Spring Boot is added to it (parent pom in Phase 5)
│   └── src/
│       ├── main/java/io/github/himanshu34562/study/
│       │   ├── warmup/              # Phase 0 plain-Java pieces, reused later
│       │   ├── auth/  documents/  ingestion/
│       │   ├── chat/  agent/  notification/
│       │   └── common/              # ChatProvider, EmbeddingProvider, errors, config
│       ├── main/resources/          # application.yml, db/migration (Flyway SQL)
│       └── test/java/...            # unit + integration tests (Testcontainers)
├── frontend/                        # React + TypeScript (Vite), from Phase 3
├── compose.yaml                     # postgres+pgvector, redis, later the queue
├── scripts/                         # load tests, re-embed, helpers
├── docs/                            # DECISIONS.md, diagrams, rate limits noted
├── results/                         # benchmark output with machine + commit
├── .env.example                     # GEMINI_API_KEY=... (real .env is gitignored)
├── .gitignore                       # target/, node_modules/, .env, *.log, uploads
├── README.md  WORKING_STYLE.md  CLAUDE.md
```

Where this differs from your standard `src/ include/ tests/` layout, and why:

- Java has no headers, so there is no `include/`. Interfaces play that role and sit next to the code.
- Maven expects tests in `src/test/java`, not a top-level `tests/`. Fighting the convention costs config and confuses every Java reader, so we follow it.
- Schema changes are Flyway SQL files, versioned in git like code, so the database can be rebuilt from scratch at any commit.

Warmup code moves into the modules in Phase 2 (decided Dec 10, 2026). All Phase 0 code stays in `warmup/`. In Phase 2 we `git mv` it, with the existing tests guarding the move:

| Warmup code | Phase 2 home |
| --- | --- |
| `Chunk`, `TextChunker` | `ingestion` (gains page or slide numbers for citations) |
| `EmbeddingProvider`, `FakeEmbedder` | `common` |
| in-memory cosine top-k | kept as a test reference to check pgvector results |
| warmup 3 `main` | stays as a demo in `warmup`, or is deleted |

Git: one branch per phase (`phase-0-setup`, `phase-1-auth-upload`, ...), small commits with clear messages, merge after your approval, push only when you say so. GitHub Actions CI (build + tests) arrives in Phase 1.

## Phase plan

Your nine phases stay as given; this table fills in what each one builds, what it teaches, and the check that ends it. Every phase also ends with tests, a 3-question quiz and a merge after your OK.

| Phase | Builds | You learn | Done when |
| --- | --- | --- | --- |
| 0 Setup + hello world | Warmup 1: `Chunk` record + `TextChunker` with overlap. Warmup 2: `EmbeddingProvider` interface + `FakeEmbedder` + in-memory cosine top-k search. Warmup 3: a `main` that reads a text file and answers a query. Then a Spring Boot app with `/health`, Compose with Postgres + pgvector | classes, records, interfaces, collections, streams, exceptions, JUnit, Maven lifecycle, what Spring Boot auto-configures | `mvn verify` green; app answers `/health` and connects to Postgres |
| 1 Auth + upload | signup and login, BCrypt, JWT filter, upload endpoint, file storage, documents table (Flyway), CI on GitHub Actions | Spring Security filter chain, stateless auth, multipart, SQL migrations, Testcontainers | integration tests: no token gets 401; upload returns 202 and a row |
| 2 Chunking + embeddings | Tika extraction, chunker, Gemini embedder, pgvector table + HNSW index, async processing with status, SSE notification (JWT via fetch stream, see Architecture), retry + backoff. Tested with `curl`, no frontend yet | thread pools, events, vector indexes, SSE, retries | a 20-page PDF reaches READY and `curl -N` receives the notice |
| 3 RAG chat + frontend start | retrieval scoped to the user, prompt with numbered sources, citations, chat history, embedding cache (SHA-256 of chunk text), Redis token bucket in front of Gemini, Redis answer cache, a small eval set (questions + expected source pages). React + TypeScript starts here: login, upload, chat page | RAG end to end, prompt design, measuring retrieval quality, caching, rate limiting, React basics | eval hit rate recorded in `results/`; chat works in the browser |
| 4 Agent tools | tool-calling loop with a step limit; tools for search, quiz, summary, revision list | agents, tool schemas, guardrails, testing with `FakeChat` | quiz and revision list work end to end; agent tests pass without network |
| 5 Load test + ingestion split | k6 load test of upload + ingest (fake embedder), find the bottleneck, extract ingestion into a service, add the queue (RabbitMQ vs Redis Streams decided here), dead-letter + idempotency | measuring before changing, queues, at-least-once delivery | before and after numbers in `results/`, reason in `DECISIONS.md` |
| 6 Auth, Chat, Notification + gateway | split three services and add Spring Cloud Gateway, JWT checked at the gateway. Step 6a: gateway + auth. Step 6b: chat + notification. We split into two steps if it drags | service boundaries, routing, inter-service auth | all flows pass through the gateway within the memory budget |
| 7 Agent + observability | split agent, Micrometer + OpenTelemetry traces across services, Kubernetes only if it fits | distributed tracing, metrics | one request traced across services |
| 8 Polish | README with diagrams, benchmarks reproduced from scripts, limitations, optional public deploy | explaining a system | a stranger can clone, run and reproduce the numbers |

## Open questions for approval

- [x] Repo name: `study-assistant`
- [x] Java package root: `io.github.himanshu34562.study`
- [x] Interface names: `ChatProvider` and `EmbeddingProvider`
- [x] Phase 0 warmups: all three kept
- [x] Gemini chat model: Flash, confirmed against the live AI Studio limits when we start
- [x] Plan approved with six changes, all made above. Phase 0 starts on branch `phase-0-setup`.

## Sources

- [Spring Boot 4.1.2 release](https://spring.io/blog/2026/10/23/spring-boot-4-1-2-available-now/)
- [Spring AI Google GenAI chat docs](https://docs.spring.io/spring-ai/reference/api/chat/google-genai-chat.html)
- [Gemini API rate limits](https://ai.google.dev/gemini-api/docs/rate-limits)
- [Gemini API additional terms](https://ai.google.dev/gemini-api/terms-archive/terms_09_25_25)
