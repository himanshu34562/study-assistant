# study-assistant

An AI study assistant (work in progress). You upload class PDFs and slides, then you can chat
with them and get answers that cite their sources. An agent turns them into quizzes, summaries
and a revision list. It is built as a Spring Boot modular monolith and split into services
later, only where measurements justify it.

**Status:** Phases 1 (auth + upload) and 2 (chunking + embeddings) of 8 are built.
Chat, the frontend and the agent are planned (see `docs/DESIGN.md`), not built.

## What works today

- Sign up and log in with an email and password (BCrypt), which gives a 60-minute JWT bearer
  token. `GET /me`.
- Upload PDF, PPT or PPTX files (up to 25 MB, type checked from the file's bytes), then list and
  fetch your own documents. Other users' documents are invisible (404).
- In the background, each upload is read page by page (Apache Tika), cut into overlapping passages,
  embedded and stored in pgvector. Interrupted work resumes after a restart, and a failed document
  can be tried again (`POST /documents/{id}/retry`).
- Live notices over Server-Sent Events (`GET /notifications/stream`), with replay after a reconnect.
- Vector search limited to your own documents (Java API only; the chat in Phase 3 will use it).
- Embeddings come from Gemini's free tier, or from an offline fake (`EMBEDDING_PROVIDER=fake`). The
  Gemini client is tested against a local stand-in and has not yet been run against the real service.
- Errors come back as RFC 9457 `application/problem+json`.
- 150 unit and integration tests (Testcontainers Postgres), a Spring Modulith boundary test, and
  GitHub Actions CI.

## Stack

Java 21, Spring Boot 4.1 (Spring MVC, Spring Security resource server, JdbcTemplate), Flyway,
PostgreSQL 18 + pgvector (Docker Compose), Apache Tika, JUnit 6, Mockito, Testcontainers, Spring Modulith.
Planned: Redis, a queue (RabbitMQ or Redis Streams), React + TypeScript.

## Run it

Requirements: Java 21, Maven, Docker.

```bash
# tests (Docker must be running; Testcontainers starts its own Postgres)
cd backend && mvn verify          # expect: Tests run: 150, Failures: 0 ... BUILD SUCCESS

# local app
cp .env.example .env              # then set JWT_SECRET (openssl rand -base64 48) and GEMINI_API_KEY,
                                  # or EMBEDDING_PROVIDER=fake to run without AI
docker compose up -d --wait       # Postgres + pgvector on 127.0.0.1:5432
cd backend && mvn -q -DskipTests package
set -a; source ../.env; set +a
java -Xmx256m -jar target/study-backend-0.1.0-SNAPSHOT.jar
curl -i http://localhost:8080/health
```

Example calls are in section 8 of the notes in `docs/phases/`. Gemini's free tier may use what you
send to improve Google's products: upload class notes only, nothing personal.

## Layout

```
backend/    Maven build; code under src/main/java/io/github/himanshu34562/study/{auth,documents,ingestion,notification,common,warmup}
compose.yaml  Postgres + pgvector
docs/       DESIGN.md (plan), DECISIONS.md, DIFFICULTIES.md (problems hit and risks ahead),
            GLOSSARY.md, phases/ (one detailed note per phase)
```

## Limitations (current)

No refresh tokens or login rate limiting yet. Scanned PDFs (images) are refused:
there is no OCR. Only one copy of the app may run at a time. No benchmarks yet, so this README makes
no performance or search-quality claims. The full lists are in section 9 of each phase note.
