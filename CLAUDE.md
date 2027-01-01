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

Phase 1 progress: 1a done (surefire argLine `-javaagent:${org.mockito:mockito-core:jar}
-Xshare:off -Xmx256m`, path from maven-dependency-plugin `properties`; no Mockito/agent/CDS warnings).
1b done: `spring-boot-starter-flyway` + `flyway-database-postgresql` (Flyway 12.4.0);
`V1__create_users.sql` = users(id uuid default uuidv7(), email, password_hash, created_at
timestamptz) + unique index on lower(email). Applied to the Compose DB (checksum 395801617), so
V1 is frozen: never edit it, not even comments. New test (rolled back by @Transactional): v7 id,
case-insensitive duplicate email gives DuplicateKeyException.
1c done: `spring.mvc.problemdetails.enabled: true` (RFC 9457 errors); HealthControllerTest checks
404 and 405 bodies.
1d is split: 1d-1 done (`auth/User` record, `auth/UserRepository`: JdbcTemplate + RowMapper,
`insert` with RETURNING, case-insensitive `findByEmail`; package-private; `UserRepositoryTest`,
4 tests, class-level @Transactional, reuses the cached context).
1d-2 done: `spring-security-crypto` only (no security starter until 1e); `PasswordConfig` bean
`BCryptPasswordEncoder()` strength 10 (single readings here: about 120 ms/hash; strength 4 about
2 ms, used in tests); `EmailTakenException` (cause kept); `SignupService.signUp` strips the email,
hashes, maps DuplicateKeyException. `SignupServiceTest`: Mockito unit test (3), created by Claude
at the person's request. BCrypt rejects passwords over 72 bytes (UTF-8), so 1d-3 validates bytes.
1d-3 (signup endpoint), in three commits:
- 1d-3a: `spring-boot-starter-validation`; `SignupRequest` record (email @NotBlank @Email
  @Size(max=254); password @NotNull @Size(min=8)), `SignupResponse(id, email)`, `AuthController`
  POST /auth/signup -> 201. No Location header (no GET for a user yet; revisit with /me in 1g).
  `AuthControllerTest` (@WebMvcTest, SignupService mocked).
- 1d-3b: `auth/AuthExceptionHandler` (@RestControllerAdvice: EmailTakenException -> 409 problem,
  detail without the email); `common/ApiExceptionHandler` extends ResponseEntityExceptionHandler
  (Boot's default handler backs off; 400 adds sorted `errors: [{field, message}]`); readable
  password message. Account enumeration via 409 is accepted for signup; login must not leak it.
- 1d-3c: `common/validation/MaxUtf8Bytes` + `MaxUtf8BytesValidator` (custom constraint, FIELD
  target so a record component is checked once) replace the @AssertTrue method; the 72-byte rule
  now reports field `password`. `MaxUtf8BytesTest` uses plain Hibernate Validator (no Spring).
Most 1d-2/1d-3 files were created by Claude at the person's request ("make these files").
`mvn verify`: 56 tests green. Real app: 201, 409 problem+json, 400 with field errors.
Compose DB holds user asha@example.com / "correct horse battery" (dev only, for login in 1f).
If the Compose DB is down, the app fails at startup (Flyway runs first): `docker compose up -d --wait`.
All of 1a-1d committed.
1e done (files created by Claude at the person's request): `spring-boot-starter-security` +
`spring-boot-starter-security-test` (test; without it Boot 4 @WebMvcTest runs no security and
tests passed while the real app 401'd everything). `common/SecurityConfig` (public, so web tests in
any module can @Import it): CSRF off (header tokens, no cookies), STATELESS, permitAll /health,
/auth/**, /error; anyRequest authenticated; entry point writes 401 problem+json with
`WWW-Authenticate: Bearer` via Boot's JsonMapper. Unknown paths are 401 without a token (not 404).
Web tests `@Import(SecurityConfig.class)`. `mvn verify`: 56 tests green. Log still shows
"Using generated security password" (Boot's fallback in-memory user, unusable: no Basic/form
login); check whether it disappears in 1f.
Next: 1f login + JWT: POST /auth/login (same answer for unknown email and wrong password),
HS256 JWT (Nimbus via spring-boot-starter-security-oauth2-resource-server), `JWT_SECRET` env,
60 min, sub = user id; resource server validates Bearer tokens.

Decided: all Phase 0 code stays in `warmup`; in Phase 2 it moves with `git mv` (`Chunk` and
`TextChunker` to `ingestion`, `EmbeddingProvider` and `FakeEmbedder` to `common`). Plan in DESIGN.md.
Decided Dec 25, 2026: Testcontainers came in Phase 0 instead of Phase 1.
Working habits: see "Current workflow" at the top (Claude builds since Jan 1, 2027). Until then the
person typed pieces 0 to 1d-1 themselves; docs/GLOSSARY.md covers Phase 0 to 1e.

Phase 1 decisions (Dec 25, 2026, all the recommended options):
- D1 data access: `JdbcTemplate` + our own repository classes (no Spring Data, no JPA).
- D2 JWT: Spring Security's built-in Nimbus support (resource server), HS256 with `JWT_SECRET`
  from the environment now (`.env.example` lists it, `.env` stays gitignored); RS256 in Phase 6.
- D3 access token only, 60 min, `sub` = user id; ids are uuid from Postgres `uuidv7()`.
- D4 uploads saved on disk in `./data/uploads` (gitignored), setting `app.storage.dir`, 25 MB max,
  PDF/PPT/PPTX only; metadata row in Postgres.
- D5 GitHub Actions CI now (piece 1k), since the repo is on GitHub.
- Spring Modulith 2.1.x BOM for the module verification test (piece 1j).

Next: Phase 1 on branch `phase-1-auth-upload`, pieces 1a-1l from the plan (1a housekeeping:
Mockito javaagent, then 1b Flyway users table, 1c ProblemDetail errors, 1d signup, 1e security
chain, 1f login + JWT, 1g /me, 1h documents table + upload, 1i list documents, 1j Modulith test,
1k CI, 1l quiz + merge).
Claude updates this section and docs/GLOSSARY.md at the end of each piece (the person asked).

## Commands
- Build and test: `cd backend && mvn verify`
- Check tools: `java -version`, `mvn -v`, `docker compose version`
- Start local services (repo root): `docker compose up -d --wait`; status: `docker compose ps`;
  stop: `docker compose down` (never `down -v` unless you mean to delete the database volume)
- Run the app: `cd backend && java -Xmx256m -jar target/study-backend-0.1.0-SNAPSHOT.jar`;
  check: `curl -i http://localhost:8080/health`
