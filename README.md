# study-assistant

An AI study assistant (work in progress). You upload class PDFs and slides, then you can chat
with them and get answers that cite their sources. An agent turns them into quizzes, summaries
and a revision list. It is built as a Spring Boot modular monolith and split into services
later, only where measurements justify it.

**Status:** Phase 1 of 8 done (auth + upload), merged into `main`.
Chat, embeddings and the agent are planned (see `docs/DESIGN.md`), not built.

## What works today

- Sign up and log in with an email and password (BCrypt), which gives a 60-minute JWT bearer
  token. `GET /me`.
- Upload PDF, PPT or PPTX files (up to 25 MB, type checked from the file's bytes), then list and
  fetch your own documents. Other users' documents are invisible (404).
- Errors come back as RFC 9457 `application/problem+json`.
- 104 unit and integration tests (Testcontainers Postgres), a Spring Modulith boundary test, and
  GitHub Actions CI.

## Stack

Java 21, Spring Boot 4.1 (Spring MVC, Spring Security resource server, JdbcTemplate), Flyway,
PostgreSQL 18 + pgvector (Docker Compose), JUnit 6, Mockito, Testcontainers, Spring Modulith.
Planned: Redis, a queue (RabbitMQ or Redis Streams), React + TypeScript, Gemini free tier.

## Run it

Requirements: Java 21, Maven, Docker.

```bash
# tests (Docker must be running; Testcontainers starts its own Postgres)
cd backend && mvn verify          # expect: Tests run: 104, Failures: 0 ... BUILD SUCCESS

# local app
cp .env.example .env              # then set JWT_SECRET (openssl rand -base64 48)
docker compose up -d --wait       # Postgres + pgvector on 127.0.0.1:5432
cd backend && mvn -q -DskipTests package
set -a; source ../.env; set +a
java -Xmx256m -jar target/study-backend-0.1.0-SNAPSHOT.jar
curl -i http://localhost:8080/health
```

Example calls are in `docs/phases/phase-1-auth-upload.md`, section 8.

## Layout

```
backend/    Maven build; code under src/main/java/io/github/himanshu34562/study/{auth,documents,common,warmup}
compose.yaml  Postgres + pgvector
docs/       DESIGN.md (plan), DECISIONS.md, DIFFICULTIES.md (problems hit and risks ahead),
            GLOSSARY.md, phases/ (one detailed note per phase)
```

## Limitations (current)

No refresh tokens or login rate limiting yet. Uploaded files are stored but not processed
(processing is Phase 2). No benchmarks yet, so this README makes no performance claims. The
full list is in the Phase 1 note, section 9.
