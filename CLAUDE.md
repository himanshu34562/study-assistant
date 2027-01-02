# CLAUDE.md: study-assistant

@WORKING_STYLE.md

## Current workflow (since Jan 1, 2027; overrides WORKING_STYLE.md rules 1, 2 and its "Loop for every piece")
The person has a resume deadline and no longer types the code.
1. Claude builds each phase: writes code, edits files, runs builds, writes and runs unit and
   integration tests, fixes failures. One branch per phase, clear commits, stop after each phase
   for the person's OK. Never push without asking.
2. Keep the piece-by-piece structure (one file or function at a time, phase plan from
   docs/DESIGN.md) so the notes match how the code is split.
3. After every phase write a detailed note `docs/phases/phase-N-<name>.md`: what was built and why,
   design choices and rejected alternatives, file-by-file walkthrough, how classes connect,
   library calls and annotations explained simply, build/run/test with expected output, known
   limitations, 3-5 interview questions with answers. The person must be able to learn the phase
   from the note alone.
4. Keep docs/DECISIONS.md, README.md and this file updated. Benchmarks real, with machine,
   environment and commit. Never invent results.
5. Infra is the person's: creating or configuring the database, `.env` files and secrets, Docker
   Compose setup, splitting into services, cloud deploy. Guide step by step with exact commands
   and expected output, then wait for "done" or pasted errors. Never do these silently.
   (Testcontainers in tests is testing, not infra.)
6. If a resume claim can't be backed by code or a real benchmark, say so and suggest honest wording.
7. Ask, don't guess, when something is ambiguous.
8. Keep docs/DIFFICULTIES.md updated: every problem we hit gets an entry in the same commit as its
   fix (template at the end of that file; exact error text, only real events, say when a cause is
   unproven). Every phase note has a "Difficulties" section linking to its entries. When a
   predicted risk happens, turn it into an entry marked "happened" and remove it from the table.
The term-source habit (rule 9) continues inside the phase notes; docs/GLOSSARY.md is updated per phase.

## What this project is
An AI study assistant. The user uploads class PDFs and PPTs, chats with them (RAG with source
citations), and an agent makes quizzes and summaries and manages a revision list. Goals: a strong
resume project for general product SDE roles (backend/full-stack), and deep learning of auth,
caching, queues, RAG, agents, microservices and system design.

The full design is in `docs/DESIGN.md`. Read it before design questions; do not restate it. If the
code and the design disagree, say so and ask which one wins.

## Decisions already made (do not re-litigate)
- Java 21 (Temurin via SDKMAN), Maven (whatever `mvn -v` says, 3.10.2 now), Spring Boot 4.1.x.
- Modular monolith first, packages under `io.github.himanshu34562.study`:
  `warmup`, `auth`, `documents`, `ingestion`, `chat`, `agent`, `notification`, `common`.
  Split into services only for measured reasons, each logged in `docs/DECISIONS.md`.
- Postgres + pgvector in Docker Compose. Redis for cache and rate limiting. Queue in Phase 5:
  RabbitMQ or Redis Streams, not Kafka.
- AI is FREE only. Never suggest paid APIs. Gemini free tier (chat + embeddings) is the main
  provider; Ollama with a tiny embedding model is an optional fallback; no local chat model.
- All AI calls go through our own interfaces `ChatProvider` and `EmbeddingProvider`, with fake
  implementations for tests and load tests. Store `embedding_model` next to every vector.
- SSE notifications authenticate with a fetch-based stream (the browser `EventSource` cannot send
  an Authorization header). Fallback: a 60-second single-use ticket.
- Testcontainers uses one shared Postgres per test run, to save memory.
- Frontend: React + TypeScript (Vite), starts in Phase 3, kept minimal, taught from scratch.
- The person knows no Java and almost no frontend: explain Java idioms, not just syntax. Compare
  with C++ where it helps (they know C++).

## Term sources in this stack (for WORKING_STYLE.md rule 9)
- Language: Java 21 keywords and syntax (class, record, static, ->, ::, @, """).
- Standard library: java.* and javax.*. java.lang is imported automatically, so String, Math,
  System, Override and the common exceptions have no import line; that is the clue.
- Third-party: the import prefix names the library: org.springframework (Spring, Spring Boot),
  org.junit (JUnit), org.assertj (AssertJ), org.mockito (Mockito), org.testcontainers,
  tools.jackson (Jackson 3). Some run with no import in our code (HikariCP, Tomcat, the
  PostgreSQL driver): name them when they matter.
- Ours: everything under io.github.himanshu34562.study, plus our method, field and constant names.
  Catches: test classes must end in Test (surefire); record component names become JSON keys;
  StudyApplication's package can't move (component scanning); main's name and signature are Java's.
- Non-Java files: pom.xml (XML; element names from the Maven POM format, property names from
  Maven, plugins or the Boot parent, values ours); compose.yaml (YAML; keys from the Compose spec,
  POSTGRES_* from the postgres image, names ours); application.yml (YAML; keys from Spring Boot,
  hikari.* passed to HikariCP, values ours); SQL (Postgres; vector and <=> from pgvector).

## Hardware and environment
- Windows + WSL2 Ubuntu 24.04. WSL sees about 3.8 GiB RAM (laptop is probably 8 GB).
- Cap JVM heaps (`-Xmx256m`), set `mem_limit` in Compose, run few services at once.
- Docker is Ubuntu's own engine inside WSL (not Docker Desktop). The person is in the `docker` group.
- Keep the repo on the Linux filesystem (`~/final_projects/study-assistant`), never under `/mnt/c`.
- Gemini quota resets at midnight Pacific: 1:30 PM IST in winter, 12:30 PM IST in summer.
  Check live AI Studio limits before relying on any number.
- Free-tier Gemini inputs may be read by Google: only class notes, nothing personal.

## Repo layout
```
backend/      one Maven build (pom.xml); src/main/java/io/github/himanshu34562/study/...
frontend/     React + TypeScript, from Phase 3
compose.yaml  postgres+pgvector, redis, later the queue
scripts/      load tests, re-embed, helpers
docs/         DESIGN.md, DECISIONS.md, DIFFICULTIES.md, GLOSSARY.md, phases/, diagrams
results/      benchmark output (machine, environment and commit recorded with every result)
```
Maven keeps tests in `src/test/java` (not a top-level `tests/`). Schema changes are Flyway SQL
files in `src/main/resources/db/migration`.

## Phases (one branch each, merge only after the person approves, never push without asking)
0 setup + plain-Java warmups + hello-world Spring Boot (`phase-0-setup`)
1 auth + upload | 2 chunking + embeddings | 3 RAG chat + frontend start | 4 agent tools
5 load test + split ingestion + queue | 6 split auth/chat/notification + gateway
7 split agent + observability (Kubernetes only if it fits) | 8 README, diagrams, benchmarks

Phase 0 warmups: (1) `Chunk` record + `TextChunker` with overlap; (2) `EmbeddingProvider` interface +
`FakeEmbedder` + in-memory cosine top-k; (3) a `main` that reads a text file and answers a query.
Each phase ends with tests, a 3-question quiz (wait for answers) and a merge after approval.

## Current status
**Phase 0 done** and merged into `main` (merge commit `3efd573`, Dec 25, 2026; `main` was created
at the first commit `b6e9133` because the repo had started on `phase-0-setup`). Remote `origin` = https://github.com/himanshu34562/study-assistant (public, HTTPS; `main` pushed Dec 25, 2026).
`mvn verify` on `main`: 35 tests, all green. Quiz taken; weak spot to revisit in Phase 1: mock
(Mockito, scripted answers, no SQL) vs Testcontainers (real throwaway database).

What exists (details in git history and docs/GLOSSARY.md):
- Build: `backend/pom.xml` inherits `spring-boot-starter-parent` 4.1.4 (newest 4.1.x; 4.2.1 exists
  but we stay on 4.1.x), Java 21. Managed versions: JUnit 6.0.3, compiler 3.15.0, surefire 3.5.6,
  Spring Framework 7.0.12, Tomcat 11.0.30, Jackson 3 (`tools.jackson`), PostgreSQL driver 42.7.15,
  Testcontainers 2.0.5 (modules `testcontainers-*`, class `org.testcontainers.postgresql.PostgreSQLContainer`).
  Starters: `-webmvc` (Boot 4 name; `-web` is deprecated), `-webmvc-test`, `-jdbc`,
  `spring-boot-testcontainers`. `spring-boot-maven-plugin` builds a fat jar (about 23 MB).
- `warmup` (plain Java): `Chunk` record (half-open [start, end), validated), `TextChunker`
  (character chunks with overlap), `EmbeddingProvider` (`embed`, `dimensions`, `modelName`, default
  `embedOne`), `FakeEmbedder` (hashing trick, L2-normalized, "fake-hash-768"), `InMemoryVectorStore`
  (injected embedder, one batch per `addAll`, full-cosine top-k), `AskNotes` (thin `main`, logic in
  `findPassages`). Known fake weaknesses: common words count as much as rare ones; character
  chunks split words; rare hash collisions. Sample input `~/notes.txt` is outside the repo.
- App: `StudyApplication` in the root package (scanning covers all modules);
  `common/HealthController`: GET /health = 200 {"status":"UP","database":"UP"} on `SELECT 1`,
  else 503 DOWN/DOWN (JdbcTemplate by constructor injection; catches only DataAccessException).
  `application.yml`: datasource to the Compose DB, password `${POSTGRES_PASSWORD:study-dev-only}`,
  Hikari pool 5, connection-timeout 3 s.
- `compose.yaml`: pgvector/pgvector:0.8.7-pg18 (Postgres 18.7 + pgvector 0.8.7), db/user `study`,
  127.0.0.1:5432, named volume `pgdata` at /var/lib/postgresql (Postgres 18 layout),
  shared_buffers 64MB, mem_limit 256m, pg_isready healthcheck.
- Tests (35): warmup unit tests; `HealthControllerTest` (@WebMvcTest + @MockitoBean JdbcTemplate);
  `StudyApplicationTest` (@SpringBootTest + `TestcontainersConfiguration`, @ServiceConnection,
  one container per cached context).
- Single readings on this laptop, not benchmarks: app starts in about 3.5 s; about 158 MB RSS idle
  without JDBC, about 195 MB with it (-Xmx256m); Compose Postgres about 42-49 MiB idle.

**Phase 1 done** and merged into `main` (Jan 1, 2027; merge commits `4fcf649`, then `99aba7d` for
the 413-test fix `1f4aea7`). The person approved the merge and skipped the quiz. Pushed with Phase 2.
`mvn verify` on `main`: 104 tests green. Full walkthrough: `docs/phases/phase-1-auth-upload.md`; decisions D1-D14
in `docs/DECISIONS.md`; README.md created.
- Endpoints: POST /auth/signup (201/400/409), POST /auth/login (200 token / one 401 for every
  failure, BCrypt always runs via a dummy hash), GET /me, POST /documents (multipart `file`, 202 +
  Location; 400/413/415), GET /documents?limit&before (keyset, newest first), GET /documents/{id}
  (404 if not yours). All errors RFC 9457; 401 from the filter chain carries `WWW-Authenticate:
  Bearer` or `Bearer error="invalid_token"`.
- Added libs: Flyway 12.4.0 (+ `flyway-database-postgresql`), `-validation`, `-security`,
  `-security-test` (without it Boot 4 @WebMvcTest runs no security), `-security-oauth2-resource-server`,
  Spring Modulith 2.1.3 BOM (`spring-modulith-api`, `-starter-test`). Surefire: Mockito javaagent,
  `-Xshare:off -Xmx256m`, env `JWT_SECRET` (test value), `app.storage.dir=target/test-uploads`.
- Migrations: V1 users (applied to the Compose DB, checksum 395801617: **frozen**, never edit);
  V2 documents (applied Jan 1, 2027, frozen too).
- Config: `app.jwt.secret: ${JWT_SECRET:}` (empty = startup fails; >= 32 chars, checked in
  JwtProperties' constructor so the value is never printed: no annotations on secrets), issuer `study-assistant`, ttl 60m; `app.storage.dir:
  ${STORAGE_DIR:./data/uploads}`; multipart 25MB/26MB. `.env.example` committed, `.env` gitignored.
- Modules: `auth` uses `common` (JwtProperties, `common.validation` via `@NamedInterface`);
  `documents` uses only Spring's `Jwt` (no auth classes). `ModularityTest` enforces it (checked to
  fail without the named interface). `DocumentUploaded` event has no listener yet (Phase 2).
- Test catches: `jwt.getIssuer()` fails for a non-URL issuer (use `getClaimAsString("iss")`);
  `UploadLimitOverHttpTest` uses a raw socket: with the JDK HttpClient it was flaky, because
  Tomcat closes after a 413 and the client drops the response on "Broken pipe"
  (`swallowAbortedUploads` did not fix it; the server is fine). See DIFFICULTIES.md P1-12.
- CI: `.github/workflows/ci.yml` (checkout@v7, setup-java@v6 temurin 21 + maven cache,
  `mvn -B verify`, upload-artifact@v7 on failure). First run: the Phase 2 push (Jan 1, 2027).
- Compose DB holds dev user asha@example.com / "correct horse battery".
- If the Compose DB is down, the app fails at startup (Flyway runs first).
- Single readings, not benchmarks: BCrypt strength 10 about 120 ms/hash, strength 4 about 2 ms.
- Quiz skipped (Jan 1, 2027), questions kept for later: why CSRF can be off; what besides the
  message login keeps identical; why the upload moves the file last and what can still be left.

Moved out of `warmup` in Phase 2: `Chunk`, `TextChunker` to `ingestion`; `EmbeddingProvider`, `FakeEmbedder` to
`common.ai`. `AskNotes` and `InMemoryVectorStore` stay.
Decided Dec 25, 2026: Testcontainers came in Phase 0 instead of Phase 1.
Working habits: see "Current workflow" at the top (Claude builds since Jan 1, 2027). Until then the
person typed pieces 0 to 1d-1 themselves; docs/GLOSSARY.md covers Phase 0 and Phase 1.
Phase notes exist for Phases 1 to 5; no Phase 0 note yet (offer one).

**Phase 2 done** and merged into `main` (Jan 1, 2027; merge commit `ed1cd7c`). The person approved the
merge and the push. 150 tests green at `2c5dca9`. Full walkthrough:
`docs/phases/phase-2-chunking-embeddings.md`; decisions D15-D22.
- Pipeline: `IngestionQueue` (1 worker; event, startup requeue, 30 s sweep) -> `Ingestor` (claim,
  Tika, `chunkPages`, embed by 20, upsert, READY/FAILED + `DocumentProcessed`). Only
  `DocumentProcessing` changes a document's status. `ChunkSearch` is Phase 3's entry point.
- New endpoints: POST /documents/{id}/retry (202/404/409; not in DESIGN.md, tell the person),
  GET /notifications, GET /notifications/stream (SSE, Bearer header, `Last-Event-ID`, 429 over 5).
- Migrations V3 (chunks, HNSW, failure_reason) and V4 (notifications).
- `GEMINI_API_KEY` is required unless `EMBEDDING_PROVIDER=fake` and `CHAT_PROVIDER=fake` (tests use fake via surefire).
- Real Gemini run done Jan 1, 2027 (note, section 8): batches of 20, 768 dims, normalized. Still unknown:
  the maximum batch size and a real 429 (limits and a real lecture: see Phase 3).
- Smoke-tested once: packaged jar, throwaway Postgres, fake embedder, 20-page PDF, `curl -N`.
- VS Code shares `target/` with Maven and can break a build (P2-01): build in a copy if it happens.
- `.env` exists with both secrets; V2-V4 are applied to the Compose DB, so **V1-V4 are frozen**. It holds 3 test
  documents of asha@example.com.

Pushed Jan 1, 2027; the first CI run passed on `f4d1cc8`.

**Phase 3 done** and merged into `main` (Jan 1, 2027; merge commit `c5c2c23`), approved and pushed by the
person; CI passed on `bd828ae`. 179 backend + 4 frontend tests green at `b307bbe`. Full walkthrough:
`docs/phases/phase-3-rag-chat.md`; decisions D23-D31; difficulties P3-01 to P3-05.
- `POST /chat`, `GET /conversations[/{id}]`, `GET /search`. `ChatService`: user limit, answer cache (first
  questions), 6 passages, `RagPrompt`, model, citations checked, stored. Raise `RagPrompt.VERSION` with the prompt.
- Chat models: `gemini-3.5-flash-lite`, fallback `gemini-3.1-flash-lite` (the person's choice; **may be shut
  down from May 7, 2027**). 
- Redis: `common.limit` (token bucket, Lua) and `chat.AnswerCache`. The app works without Redis.
  Embedding free tier (AI Studio, Jan 1, 2027): 100 RPM, 30K TPM, 1,000 RPD; **every text in a batch is one
  request**. Each chat model: 15 RPM, 250K TPM, 500 RPD.
- Migrations V5 (content_hash) and V6 (conversations): applied to the Compose DB, so **V1-V6 are frozen**.
- Frontend: Vite + React in `frontend/`, dev server proxies `/api` to 8080 (`BACKEND_URL` overrides).
- Evaluation: `scripts/eval/run.py`. Real lecture (34 questions): hit@1 29, hit@3 34, pictures not
  read. The PDF stays out of git. Always name the sample size.
- `redis` runs in Compose. The person tried the page on Jan 2, 2027: works.

**Phase 4 done** and merged into `main` (Jan 2, 2027; merge commit `a39c864`), approved and pushed by the
person; CI passed on `7b31292`.
216 backend + 4 frontend tests green, code of `ae89b66`. Full walkthrough: `docs/phases/phase-4-agent.md`;
decisions D34-D40; difficulties P4-01 to P4-04.
- `POST /agent`, `/quizzes`, `/revision-items`, `DELETE /documents/{id}` (the last one is not in DESIGN.md; proposed to
  the person before the phase). Own loop in `agent/AgentService`; limits in `app.agent.*`. A new tool = one new `AgentTool` bean.
- Six tools; none deletes, and that is on purpose. Tool names and descriptions are prompt text.
- Gemini: the thought signature of a tool call must go back unchanged (else 400); the two models accept each other's.
- `FakeChat`: `/tool_name {json}` as the request makes it call that tool.
- Migrations V7 (revision_items), V8 (quizzes), V9 (summaries): applied to the Compose DB, so **V1-V9 are frozen**.
- Evaluation: `scripts/eval/agent.py` (`--only`, `--repeat`): 15/15 in the last run. Prompt injection is reduced, not solved:
  tool never called in 26 attempts, text influenced in 1 of the last 12. Repeat those cases after any prompt or model change.
- Raise `Summarizer.VERSION` with its prompt. Never run `find /` in WSL (P4-04).

**Phase 5 done** and merged into `main` (Jan 2, 2027; merge commit `cdea6fe`), approved by the person, **not pushed yet**. 222 backend tests green.
Full walkthrough: `docs/phases/phase-5-queue.md`; decisions D41-D47; difficulties P5-01 to P5-05.
- `rabbitmq` is in `compose.yaml` (added by Claude, the person asked). The person tried it: an upload was READY at the first try.
- `IngestionRelay` (outbox: `documents.queued_at`) -> queue `documents.ingest` -> `IngestionListener` -> `Ingestor`;
  hopeless messages -> `documents.ingest.dead` -> FAILED. `IngestionQueue` is gone. Needs RabbitMQ 4.3+.
- Measured: no gain from a second process, so **not split by default** (`INGESTION_CONSUME=false` switches the worker
  off). Bottleneck: HNSW index updates in Postgres. Don't claim a speed-up.
- Migration V10 is applied to the Compose DB, so **V1-V10 are frozen**.
- Load test: `scripts/load/run.py` (commit first, variants take turns), `scripts/load/failures.py`. Keep the laptop quiet.
- Maven 3.10 sets `project.build.outputTimestamp` to 1980 (P5-05).

Next: Phase 6 (split auth/chat/notification + gateway). Phase 5 measured no gain from a split: ask the person first.
Claude updates this section and docs/GLOSSARY.md at the end of each piece (the person asked).

## Commands
- Build and test: `cd backend && mvn verify`; frontend: `cd frontend && npm test && npm run build`
- Web page: `cd frontend && npm run dev`, then http://localhost:5173 (backend must run)
- Check tools: `java -version`, `mvn -v`, `docker compose version`
- Start local services (repo root): `docker compose up -d --wait`; status: `docker compose ps`;
  stop: `docker compose down` (never `down -v` unless you mean to delete the database volume)
- Run the app (needs `JWT_SECRET` and `GEMINI_API_KEY` from `.env`): `cd backend && mvn -q -DskipTests package &&
  set -a && source ../.env && set +a &&
  java -Xmx256m -jar target/study-backend-0.1.0-SNAPSHOT.jar`;
  check: `curl -i http://localhost:8080/health`
