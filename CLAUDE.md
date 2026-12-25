# CLAUDE.md: study-assistant

@WORKING_STYLE.md

The file above is the standing rule set for every session. The short version: **the person types
all the code, you teach.** Do not create or edit files unless they ask. After they say "typed",
you may edit their files to add comments and to fix real bugs (report each fix; no other logic
changes). Explain first, give one small piece, name the file, give the build/run command and the
expected output, then wait. Each piece also lists its new terms by source (language, standard
library, third-party library, ours; see WORKING_STYLE.md rule 9), and they go into
`docs/GLOSSARY.md`.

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
docs/         DESIGN.md, DECISIONS.md, GLOSSARY.md, diagrams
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
Phase 0 in progress on branch `phase-0-setup`. Done: SDKMAN, Java 21, Maven, VS Code with the
WSL and Java extensions, Docker check, repo skeleton, `.gitignore`, docs committed (`b6e9133`).
Piece 1 done: `backend/pom.xml` (plain Java 21, no Spring) with versions
matching Spring Boot 4.1.2: JUnit 6.0.3 via `junit-bom` (JUnit 6 = same Jupiter API as 5),
maven-compiler-plugin 3.15.0, maven-surefire-plugin 3.5.6; `SmokeTest` passes with `mvn verify`.
Warmup 1 done and committed (character-based chunking): `Chunk` record (offsets are half-open
[start, end), compact constructor enforces text.length() == end - start); `TextChunker`
(size, overlap; step = size - overlap; stops once a chunk reaches the end so there is no
pure-overlap tail chunk; returns `List.copyOf`); `TextChunkerTest` (7 tests). `mvn verify`:
8 tests, all green.
Warmup 2 in progress (pieces: 2a `EmbeddingProvider` interface, 2b `FakeEmbedder`, 2c in-memory
cosine top-k, 2d tests). 2a done: `EmbeddingProvider` with `embed(List<String>)` returning
`List<float[]>`, `dimensions()`, `modelName()` and a default `embedOne` (DESIGN.md updated).
2b done: `FakeEmbedder` (hashing trick: each lowercase word bumps slot floorMod(hashCode, dims),
then L2-normalized, so cosine = dot product; text with no words gives the zero vector;
modelName "fake-hash-768"). 2c done: `InMemoryVectorStore` (embedder injected via constructor;
`addAll` embeds in one batch; `search(query, k)` = full cosine on every entry, sort, limit k;
zero vector scores 0; nested `Hit`/`Entry` records). Known fake weakness seen in jshell: common
words like "the" count as much as rare ones, and character chunks split words.
2d done (test files written by Claude at the person's request): `FakeEmbedderTest` (7),
`InMemoryVectorStoreTest` (9, with hand-written test doubles). `mvn verify`: 24 tests, all green.
Warmup 2 committed.
Warmup 3 done and committed: `AskNotes` (thin `main` for args, file, printing and exit codes
0/1/2; logic in package-private `findPassages(notes, question, k)`: chunk 300/60, FakeEmbedder,
top 3, drop score 0) and `AskNotesTest` (5, written by Claude at the person's request). Sample
input lives outside the repo at `~/notes.txt`. `mvn verify`: 29 tests, all green.
Spring Boot part in progress. 4a done, not yet committed: `pom.xml` now inherits
`spring-boot-starter-parent` 4.1.4 (newest 4.1.x; 4.2.1 exists but CLAUDE.md fixes 4.1.x),
`java.version` 21, starters `spring-boot-starter-webmvc` (Boot 4 name; `-web` is deprecated) and
`spring-boot-starter-webmvc-test`; own plugin pins and JUnit BOM removed (parent manages the same
versions: compiler 3.15.0, surefire 3.5.6, JUnit 6.0.3). 29 tests green. Boot 4 uses Jackson 3
(`tools.jackson` package). 4b done, not yet committed: `spring-boot-maven-plugin` (fat jar,
about 20 MB) and `StudyApplication` in the root package (component scan covers all modules).
Single measured run on this laptop (not a benchmark): started in about 3.4 s, about 158 MB RSS idle
with -Xmx256m. 4c done, not yet committed: `common/HealthController` (GET /health -> 200
{"status":"UP"}, record DTO) + tests by Claude: `HealthControllerTest` (@WebMvcTest slice with
MockMvcTester, 2) and `StudyApplicationTest` (@SpringBootTest full context, 1). 32 tests green.
Known: Mockito's dynamic-agent warning in tests (harmless; fix in Phase 1 via a surefire argLine).
4d done: `compose.yaml` at repo root (pgvector/pgvector:0.8.7-pg18 = Postgres 18.7 + pgvector
0.8.7; db/user `study`, password from env/.env with dev-only default; port bound to 127.0.0.1;
named volume `pgdata` mounted at /var/lib/postgresql (Postgres 18 layout); shared_buffers 64MB;
mem_limit 256m; pg_isready healthcheck). Idle reading on this laptop: about 42 MiB.
4a-4d committed together (`96dea3c`).
4e done and committed: the app connects to Postgres. Decided (Dec 25, 2026): Testcontainers now,
not in Phase 1 (Testcontainers 2.0.5 managed by Boot 4.1.4; modules renamed
`testcontainers-postgresql`; class `org.testcontainers.postgresql.PostgreSQLContainer`; image
pgvector/pgvector:0.8.7-pg18 via `@ServiceConnection`; one container per cached Spring test
context). Pom: JDBC starter, `postgresql` (runtime), `spring-boot-testcontainers`,
`testcontainers-postgresql`. `application.yml`: datasource to the Compose DB, password placeholder,
Hikari pool 5, connection-timeout 3 s. `HealthController` takes `JdbcTemplate` by constructor
injection; GET /health = 200 UP/UP on `SELECT 1`, else 503 DOWN/DOWN (catches only
DataAccessException). Tests: `TestcontainersConfiguration`; `StudyApplicationTest` (3: context,
pgvector `<=>` through the app's pool, health UP on the real DB); `HealthControllerTest` (3, @WebMvcTest
with @MockitoBean JdbcTemplate: UP, 503, 404). `mvn verify`: 35 tests green. Checked by hand:
200 with Compose up, 503 after `docker compose stop postgres`, 200 again after `start`.
Since Dec 25, 2026 the person also types/pastes the test files (Claude gives the code).
Phase 0 code is complete. Next: Phase 0 wrap-up: final `mvn verify`, 3-question quiz (wait for
answers), then merge `phase-0-setup` into `main` after the person approves (never push unasked).
Decided: all Phase 0 code stays in `warmup`; in Phase 2 it moves with `git mv` (`Chunk` and
`TextChunker` to `ingestion`, `EmbeddingProvider` and `FakeEmbedder` to `common`). Plan in DESIGN.md.
Glossary habit added Dec 25, 2026 (WORKING_STYLE.md rule 9); docs/GLOSSARY.md covers all terms
up to 4e-2 (all of Phase 0). "Comments only" rule synced with the Dec 10 permission to fix real bugs.
Claude updates this section and docs/GLOSSARY.md at the end of each piece (the person asked).

## Commands
- Build and test: `cd backend && mvn verify`
- Check tools: `java -version`, `mvn -v`, `docker compose version`
- Start local services (repo root): `docker compose up -d --wait`; status: `docker compose ps`;
  stop: `docker compose down` (never `down -v` unless you mean to delete the database volume)
- Run the app: `cd backend && java -Xmx256m -jar target/study-backend-0.1.0-SNAPSHOT.jar`;
  check: `curl -i http://localhost:8080/health`
