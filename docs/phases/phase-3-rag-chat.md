# Phase 3: RAG chat + frontend start

Branch `phase-3-rag-chat`, on top of `main` (`f4d1cc8`).
179 backend tests and 4 frontend tests, all green (WSL2 Ubuntu 24.04, Java 21 Temurin, Node 20.20.2,
commit `9f84a45`). The backend tests ran in two parallel halves (172 + 7), not as one `mvn verify`.

Read this top to bottom once. Sections 4-6 are the reference you come back to.

---

## 1. What was built, in one screen

You open a web page, upload your notes and ask a question. The answer comes only from your notes,
and every claim has a small number. Click the number and you see the passage and its page.

| Method and path | Who | Answer |
|---|---|---|
| `POST /chat` `{question, conversationId?}` | token | 200 `{conversationId, answer, citations:[{number, documentId, filename, page, snippet}]}`; 404 not your conversation; 429 + `Retry-After` too many questions; 503 the AI is not available |
| `GET /conversations` | token | 200, your newest 50: `[{id, title, createdAt}]` |
| `GET /conversations/{id}` | token | 200, its messages with citations, oldest first; 404 if not yours |
| `GET /search?q=...&k=5` | token | 200, the closest passages with page and score, no chat model involved |

RAG (retrieval augmented generation) in one line: **search first, then let the model answer from what
was found.** The model never sees all your notes, only the 6 passages closest to the question.

---

## 2. Pieces and commits

| Piece | Commit | What |
|---|---|---|
| 3a | `47cb740` | `ChatProvider`, the Gemini chat client, a fallback model, one shared `GeminiClient` |
| 3b | `986fa5c` | V5: vectors of known texts are reused; `GET /search` |
| 3c | `2590fe0` | V6: conversations, messages, citations; prompt; `POST /chat` |
| 3d | `f227804` | Redis: rate limits (token bucket) and the answer cache |
| 3e, 3f | `fa7dc1a` | Evaluation set and script; React frontend; CI job for it |
| fix | `d1c38e5` | Prompt: cite a source in yes/no answers too |
| fix | `06d8409` | Rate limit counts every text; evaluation with your own PDF |

---

## 3. What happens to one question

1. **Browser.** `Chat.tsx` sends `POST /api/chat`. Vite passes it on to Spring Boot as `POST /chat`.
2. **Checks.** The JWT filter, then validation (1 to 2000 characters). For a follow-up,
   `ChatService` checks that the conversation is yours.
3. **User limit.** `UserLimit` takes one token from your bucket in Redis. Empty bucket: 429.
4. **Cache.** Only for the first question of a conversation: if you asked the same thing before and
   your documents haven't changed, the stored answer is returned and no AI is called.
5. **Search.** The question becomes a vector, and pgvector returns the 6 closest passages from your
   READY documents. A follow-up is searched together with the question before it, because "Why?"
   alone finds nothing.
6. **Prompt.** `RagPrompt.build` puts together: our rules, the last 6 messages, the numbered
   passages, the question.
7. **Model.** `gemini-3.5-flash-lite` answers. If it is busy or out of quota, `gemini-3.1-flash-lite` does.
8. **Citations.** `RagPrompt.read` finds `[1]`, `[2]` in the text, deletes numbers that don't exist,
   and turns the rest into citations.
9. **Store.** Question, answer and citations are saved in one transaction. If the AI failed,
   nothing is saved and you get a 503.

---

## 4. Design choices and the alternatives we rejected

| Choice | Why | Rejected |
|---|---|---|
| `gemini-3.5-flash-lite`, then `gemini-3.1-flash-lite` (your choice) | Both worked with your key and cited correctly; limits are per model, so a second one helps | `gemini-3.8-flash`: "high demand" (503) both times we tried; `gemini-2.5-flash-lite`: closed to new users. **3.1 may be shut down from May 7, 2027**: change the setting before then |
| `generateContent` API | Works, and we keep the conversation ourselves | Google's newer Interactions API, which Google now recommends. Switching would touch only `GeminiChat` |
| Citations as `[1]` in the text, checked by our code | Simple, and an invented number can't reach the user | JSON output from the model; trusting the text as it is |
| Citations store a copy of filename, page and text | An old answer keeps its evidence when the document changes | Only a link to the chunk |
| Follow-up search = previous question + new question | No extra AI call | Asking the model to rewrite the question: better, but doubles the calls |
| No minimum score | Unrelated texts still scored above 0.6 in our tests, so a limit would be a guess. The model says "not found" itself | A fixed threshold |
| The `chunks` table is its own embedding cache (hash of the text) | No second copy of the vectors, nothing to expire | A cache table; Redis (vectors are large, and it forgets) |
| Answer cache key contains the library version | A new document gives a new key, so nothing has to be deleted | Deleting entries on every change: easy to forget one |
| Token bucket in Redis, as a Lua script | Reading and writing in one step; works for several app copies | Counters in Java memory (one per copy); a fixed window per minute (lets a double burst through at the border) |
| Without Redis the app continues, unlimited and uncached | It is a helper, not the source of truth | Refusing every request |
| Two kinds of patience: ingestion retries for minutes, a question for seconds | Someone is waiting for the answer | One retry setting for all |
| No AI framework, no UI library, no router | Every step is visible; the page has one screen | Spring AI, LangChain4j; component libraries |
| Token in `sessionStorage` | Survives a reload, gone with the tab | `localStorage` (stays); a cookie (would need CSRF protection) |

**Different from DESIGN.md:** the design says `chat(messages, tools)`. We have `chat(messages)`; tools
come in Phase 4, when something uses them.

---

## 5. File-by-file walkthrough

Backend paths are under `backend/src/main/java/io/github/himanshu34562/study/`.

### 5.1 `common/ai`
- **`ChatProvider`**: the interface. You pass the whole conversation every time, because a model
  remembers nothing between calls.
- **`GeminiChat`**: translates between our messages and Gemini's JSON. Leaves out the model's
  "thoughts", and marks answers that hit the length limit.
- **`FallbackChat`**: tries one model, then the other. It is a `ChatProvider` itself, so nobody else
  knows there are two (the decorator pattern).
- **`GeminiClient`**: HTTP and error translation, shared by chat and embeddings.
- **`FakeChat`**: canned answers for tests.
- **`Retrier`**: now also asks our own rate limit before each call.

### 5.2 `common/limit`
- **`TokenBucket`** and `redis/token-bucket.lua`: a bucket holds a few tokens and refills steadily. A
  call takes one; empty means wait.
- **`UserLimit`**: one bucket per user, so one person can't use up the quota everybody shares.
- **`TooManyRequestsException`** becomes 429 with `Retry-After` in `ApiExceptionHandler`.

### 5.3 `ingestion`
- **`Ingestor.vectorsFor`**: looks texts up by hash and embeds only unknown ones.
- **`ChunkSearch`**, **`Passage`**: the search API for other modules. `libraryVersion` changes when a
  search could give different results.
- **`SearchController`**: `GET /search`.

### 5.4 `chat` (new module)
- **`ChatService`**: the steps of section 3. Not `@Transactional`, because AI calls take seconds and
  would hold a database connection.
- **`RagPrompt`**: builds the prompt and reads the reply. No network, so it is easy to test.
- **`AnswerCache`**, **`ConversationRepository`**, **`ChatController`**.

### 5.5 `frontend/`
- **`api.ts`**: all calls to the backend. Adds the token, turns errors into messages.
- **`sse.ts`**: reads the notification stream with `fetch`, reconnects, and names the last event seen.
- **`App.tsx`**: login page or main page. **`Login.tsx`**, **`Documents.tsx`**, **`Chat.tsx`**: one
  component each. **`answer.ts`**: splits an answer at `[1]`.
- **`vite.config.ts`**: the dev server passes `/api/...` to Spring Boot, so no CORS rules are needed.

### 5.6 `scripts/eval/`
- **`corpus.json`**: 24 pages of made-up class notes. **`questions.json`**: 32 questions with the
  expected page, and 6 that the notes can't answer. **`run.py`**: asks them all and writes `results/`.

---

## 6. New ideas, explained simply

### React in five sentences
A **component** is a function that returns what the page should look like. **State** (`useState`) is a
value React watches: when you set it, React calls the function again and updates the page. You
never change the page yourself; you change state. An **effect** (`useEffect`) is code that runs when a
component appears, such as opening a connection, and can return a clean-up. JSX is the HTML-like
syntax inside TypeScript; `{...}` inserts a value as text, never as HTML, which protects against
injected scripts.

### TypeScript
JavaScript with types, checked by `tsc` before the code runs and then thrown away. `string | null`
means "a string or nothing", and the compiler makes you check.

### Terms
| Term | From | What it does |
|---|---|---|
| `StringRedisTemplate` | Spring Data Redis | send commands to Redis |
| `RedisScript`, Lua | Spring Data Redis, Redis | run a small program inside Redis; nothing else runs in between |
| `opsForValue().set(key, value, ttl)` | Spring Data Redis | store something that disappears by itself |
| `@JsonInclude(NON_NULL)` | Jackson | leave empty fields out of the JSON |
| `Matcher.replaceAll(function)` | Java | replace each match with a computed text |
| `DISTINCT ON (x)` | Postgres | one row per value of x |
| `ON DELETE SET NULL` | SQL | the document goes, the citation stays without its link |
| `async function*`, `for await` | JavaScript | a function that gives values one by one, over time |
| `AbortController` | browser | cancel a `fetch` |
| `aria-live`, `role="alert"` | HTML | screen readers announce changes |
| hit@k | evaluation | share of questions whose right page is in the first k results |
| MRR | evaluation | average of 1 / position of the first right result; 1.0 = always first |

---

## 7. Evaluation results

Real Gemini, this laptop, throwaway Postgres and Redis containers, 2027-01-01. Raw data, with every
question and answer, is in `results/`.

| | Run 1 (`fa7dc1a`) | Run 2 (`d1c38e5`, after the prompt fix) |
|---|---|---|
| Right page first (hit@1) | 32/32 | 32/32 |
| Answer cites the right page | 30/32 | 32/32 |
| Answer cites only the right page | 30/32 | 32/32 |
| Says "not in your documents" | 6/6 | 6/6 |

**Read these numbers carefully:**
- The set is **too easy**: short synthetic pages, one topic each, 24 pages in total. 100% means "the
  pipeline works", not "search is perfect". It can't show whether other settings would be better.
- Notes, questions and code have the same author (Claude).
- The fix in run 2 was made after seeing run 1, and tested on the same questions.
- One run each, and model answers vary. Of the 76 answers, 21 came from the fallback model, because of
  our own rate limit.

### Real lecture slides

A 21-slide lecture on ZK rollups, 42 questions, commit `9f84a45`, 2027-01-01, one run.

| | Result |
|---|---|
| Right page first (hit@1) | **29/34** |
| Right page in the first 3 (hit@3) | 34/34 |
| MRR | 0.926 |
| Answer cites the right page, and no other | 34/34 |
| Says "not in your documents", on-topic questions the slides don't cover | 6/6 |
| Answer is only inside a picture | **0/2** |

- **Why 5 misses at first place:** neighbouring slides repeat each other. The right one was second in
  all 5 cases. Sending 6 passages to the model makes up for it.
- **Pictures are not read.** Slide 2 is a diagram, and the app sees only its title. The answer was an
  honest "I could not find this", not an invention.
- Claude wrote the questions from the slides, so check them: `scripts/eval/questions-zk-rollups.json`.
  Questions from someone who hasn't read the code would be stronger. 34 questions on one lecture is
  still a small sample: with 21 chunks, 6 passages are more than a quarter of the document.
- The PDF and the answers stay out of the public repo (`results/private/` is ignored by git).

---

## 8. Build, run, test

### Tests (Docker must be running)
```bash
cd ~/final_projects/study-assistant/backend && mvn verify     # Tests run: 179, Failures: 0
cd ../frontend && npm ci && npm test && npm run build         # 4 passed, then "built in ..."
```

### Redis in `compose.yaml` (done)
Under `services:`, next to `postgres:` (same indentation):
```yaml
  redis:
    # Rate limits and the answer cache. Nothing here must survive a restart, so no volume.
    image: redis:7-alpine
    # At 32 MB it drops the keys that expire soonest instead of refusing writes.
    command: ["redis-server", "--maxmemory", "32mb", "--maxmemory-policy", "volatile-ttl", "--save", ""]
    ports:
      - "127.0.0.1:6379:6379"
    mem_limit: 64m
    healthcheck:
      test: ["CMD", "redis-cli", "ping"]
      interval: 5s
      timeout: 3s
      retries: 10
```

### Run it
```bash
cd ~/final_projects/study-assistant
docker compose up -d --wait                  # postgres and redis: Healthy
cd backend && mvn -q -DskipTests package &&
set -a && source ../.env && set +a &&
java -Xmx256m -jar target/study-backend-0.1.0-SNAPSHOT.jar     # applies V5 and V6 the first time
```
Second terminal:
```bash
cd ~/final_projects/study-assistant/frontend && npm ci && npm run dev
```
Open <http://localhost:5173>.

### Evaluation (uses about 100 of the 1,000 free embeddings a day, takes some minutes)
Start the app with a higher user limit, or the script mostly waits:
`APP_LIMITS_USER_PERMINUTE=60 java ...`. Then, in the repo root: `scripts/eval/run.py`,
or with your own notes: `scripts/eval/run.py --pdf lecture.pdf --questions my-questions.json`.

### What was checked by hand
On 2027-01-01 the packaged jar and the dev server were driven by a real Chromium: wrong password,
sign-up, upload to READY through the live notice, a damaged file, a question with its source, a
follow-up, reload, phone width, log-out. Neither secret appeared in the app's log.
Single reading, not a benchmark: 334 MB memory (RSS) after the runs.

---

## 9. Known limitations (honest list)

- **The evaluation is small**: one real lecture and one easy synthetic set (section 7).
- **Pictures and diagrams are not read**, only text. Formulas lose their layout.
- **1,000 embedded texts a day** is the free limit, and every chunk and every question counts as one. A
  document of 500 chunks uses half of it. Each chat model allows 15 requests a minute and
  500 a day (AI Studio, 2027-01-01). Our limiter stays within the 15, but nothing counts the daily limits.
- **The answer appears all at once.** Streaming it word by word is not built.
- **A citation shows where a claim should come from, not that it is right.** Nothing checks that the
  passage supports the sentence. An answer without any source is possible and not marked.
- **Instructions hidden in a document** could still influence the answer. The prompt tells the model to
  ignore them, which helps but guarantees nothing. The model can only produce text, so the damage is
  limited; Phase 4 gives it tools, and then this matters more.
- **Follow-ups after a change of topic** search with the old question mixed in.
- **Worst case waiting time** is long: each model gets two tries of up to 20 s.
- **The search uses every READY document.** You can't limit a question to one file.
- **The frontend has no production hosting yet**: it runs with Vite's dev server.
- **No delete** for conversations. (Documents can be deleted since Phase 4.)

### Difficulties

- [P3-05](../DIFFICULTIES.md#p3-05): the new web page ran against the old backend
- [P3-04](../DIFFICULTIES.md#p3-04): diagrams and formulas in real slides are not read properly
- [P3-03](../DIFFICULTIES.md#p3-03): our rate limit allowed twice as much as Google does
- [P3-02](../DIFFICULTIES.md#p3-02): correct yes/no answers came back without a source
- [P3-01](../DIFFICULTIES.md#p3-01): a model in Google's list could not be used

---

## 10. Interview questions (with answers)

**1. How do you stop the model from inventing answers or sources?**
It gets only the retrieved passages and the order to say "I could not find this in your documents"
otherwise. Citations are numbers, and our code drops every number that has no passage, so an invented
source can't be shown. What remains: a real source can be cited for a wrong claim. That needs an
evaluation, which is why there is one.

**2. How do you know that your retrieval works?**
I measure it apart from the chat: questions with known pages, hit@k and MRR on `/search`. Then the
whole answer: does it cite the right page, and does it refuse unanswerable questions? My synthetic
set scored 100%, so it was too easy to learn from. On a real lecture the right slide came first for 29 of
34 questions and was in the top 3 for all. The misses were slides that repeat each other.

**3. Explain the token bucket, and why Lua.**
A bucket holds up to N tokens and refills at a steady rate; each call takes one. That allows short
bursts and limits the average. Checking and taking must be one step, or two requests could both take
the last token. Redis runs a script without anything in between. A test sends 50 calls at once and
exactly 10 get through.

**4. How do you invalidate the answer cache when a user uploads a document?**
I don't. The key contains a hash of the user's ready documents and the embedding model. A new document
changes the hash, so old entries are never read again and expire after a day.

**5. What happens when Gemini is down, or Redis is?**
Gemini: one quick retry, then a second model, then a 503 with a clear message, and nothing half-saved.
Redis: a warning in the log, no limits and no cache, but the app works. Postgres is the only part that
must be there.

---

## 11. Resume wording this phase supports

- "Built a RAG study assistant (Java 21, Spring Boot, pgvector, Gemini, React/TypeScript) that answers
  from the user's own documents with page-level citations."
- "Added Redis token-bucket rate limiting (Lua), answer caching with version-based keys, and model
  fallback, so the app keeps working when a dependency fails."
- "Wrote an evaluation harness for retrieval (hit@k, MRR) and citation correctness."

- With a number: "on a 34-question test from a real 21-slide lecture, the right slide ranked first for
  85% and in the top 3 for all". Always name the size of the test.

**Don't write** "100% retrieval accuracy" without that context. Also not
supported: latency, number of users, and "microservices".
