# study-assistant

An AI study assistant (work in progress). You upload class PDFs and slides, then you can chat
with them and get answers that cite their sources. An agent turns them into quizzes, summaries
and a revision list. It is built as a Spring Boot modular monolith and split into services
later, only where measurements justify it.

**Status:** Phases 1 to 3 of 8 are built (auth and upload, embeddings, chat with a web page).
The agent and the split into services are planned (see `docs/DESIGN.md`), not built.

## What works today

- Sign up and log in with an email and password (BCrypt), which gives a 60-minute JWT bearer
  token. `GET /me`.
- Upload PDF, PPT or PPTX files (up to 25 MB, type checked from the file's bytes), then list and
  fetch your own documents. Other users' documents are invisible (404).
- In the background, each upload is read page by page (Apache Tika), cut into overlapping passages,
  embedded and stored in pgvector. Interrupted work resumes after a restart, and a failed document
  can be tried again (`POST /documents/{id}/retry`).
- Live notices over Server-Sent Events (`GET /notifications/stream`), with replay after a reconnect.
- Chat that answers only from your own documents, with a numbered source (file and page) for each
  claim, follow-up questions, and "I could not find this in your documents" when that is the case.
- A small web page for all of this (React + TypeScript).
- Redis rate limits and an answer cache; a second Gemini model when the first is busy. Without Redis
  the app still works.
- An evaluation script for search and citations. On a real 21-slide lecture (34 questions, one run) the
  right slide came first for 29 and was in the top 3 for all. Small sample; details and limits are in
  the Phase 3 note, section 7.
- Embeddings and chat use Gemini's free tier, or offline fakes (`EMBEDDING_PROVIDER=fake`,
  `CHAT_PROVIDER=fake`). The
  automated tests use a local stand-in; the real service was checked by hand.
- Errors come back as RFC 9457 `application/problem+json`.
- 179 unit and integration tests (Testcontainers Postgres), a Spring Modulith boundary test, and
  GitHub Actions CI.

## Stack

Java 21, Spring Boot 4.1 (Spring MVC, Spring Security resource server, JdbcTemplate), Flyway,
PostgreSQL 18 + pgvector (Docker Compose), Redis, Apache Tika,
React 19 + TypeScript (Vite), JUnit 6, Mockito, Testcontainers, Spring Modulith.
Planned: a queue (RabbitMQ or Redis Streams).

## Run it

Requirements: Java 21, Maven, Docker, Node 20.19 or newer.

```bash
# tests (Docker must be running; Testcontainers starts its own Postgres)
cd backend && mvn verify          # expect: Tests run: 179, Failures: 0 ... BUILD SUCCESS

# local app
cp .env.example .env              # then set JWT_SECRET (openssl rand -base64 48) and GEMINI_API_KEY,
                                  # or both providers = fake to run without AI
docker compose up -d --wait       # Postgres + pgvector on 127.0.0.1:5432
cd backend && mvn -q -DskipTests package &&
set -a && source ../.env && set +a &&
java -Xmx256m -jar target/study-backend-0.1.0-SNAPSHOT.jar
curl -i http://localhost:8080/health

# web page, in a second terminal
cd frontend && npm ci && npm run dev      # then open http://localhost:5173
```

Example calls are in section 8 of the notes in `docs/phases/`. Gemini's free tier may use what you
send to improve Google's products: upload class notes only, nothing personal.

## Layout

```
backend/    Maven build; code under src/main/java/io/github/himanshu34562/study/{auth,documents,ingestion,chat,notification,common,warmup}
frontend/   React + TypeScript (Vite)
scripts/    eval/ measures search and citations
results/    output of measurements
compose.yaml  Postgres + pgvector
docs/       DESIGN.md (plan), DECISIONS.md, DIFFICULTIES.md (problems hit and risks ahead),
            GLOSSARY.md, phases/ (one detailed note per phase)
```

## Limitations (current)

No refresh tokens or login rate limiting yet. Scanned PDFs (images) are refused:
there is no OCR, and diagrams are not read. Only one copy of the app may run at a time. No benchmarks yet, so this README makes
no performance or search-quality claims. The full lists are in section 9 of each phase note.
