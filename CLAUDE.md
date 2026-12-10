# CLAUDE.md: study-assistant

@WORKING_STYLE.md

The file above is the standing rule set for every session. The short version: **the person types
all the code, you teach.** Do not create or edit files unless they ask. After they say "typed",
you may edit their files to add comments only. Explain first, give one small piece, name the
file, give the build/run command and the expected output, then wait.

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
docs/         DESIGN.md, DECISIONS.md, diagrams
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
Next: warmup 2, `EmbeddingProvider` interface + `FakeEmbedder` + in-memory cosine top-k.
Claude updates this section at the end of each piece (the person asked for this).

## Commands
- Build and test: `cd backend && mvn verify`
- Check tools: `java -version`, `mvn -v`, `docker compose version`
- Start local services (once `compose.yaml` exists): `docker compose up -d`
