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
