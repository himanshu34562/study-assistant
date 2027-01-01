# Phase 1: auth + upload

Branch `phase-1-auth-upload`, 15 commits on top of `main` (`70a3322` .. `2afc7f8`).
`mvn verify`: 104 tests, all green (WSL2 Ubuntu 24.04, Java 21 Temurin, Maven 3.10.2, Docker
engine inside WSL, commit `2afc7f8`).

Read this top to bottom once. Sections 4-6 are the reference you come back to.

---

## 1. What was built, in one screen

A user can sign up, log in, get a token, and upload class files that only they can see.

| Method and path | Who | Answer |
|---|---|---|
| `GET /health` | anyone | 200 `{"status":"UP","database":"UP"}` or 503 |
| `POST /auth/signup` `{email, password}` | anyone | 201 `{id, email}`; 400 field errors; 409 email taken |
| `POST /auth/login` `{email, password}` | anyone | 200 `{accessToken, tokenType:"Bearer", expiresIn:3600}`; 401 one message for every failure |
| `GET /me` | token | 200 `{id, email, createdAt}`; 404 if the account was deleted |
| `POST /documents` (multipart, part `file`) | token | 202 + `Location: /documents/{id}`; 400 empty; 413 over 25 MB; 415 not PDF/PPT/PPTX |
| `GET /documents?limit=20&before={id}` | token | 200 `{items:[...], nextBefore}` newest first |
| `GET /documents/{id}` | token | 200, or 404 if missing **or someone else's** |
| anything else | token | 401 without a token (even unknown paths), else 404 |

Every error is RFC 9457 `application/problem+json`:
`{"type":"about:blank","title":"...","status":409,"detail":"...","instance":"/auth/signup"}`,
plus `errors: [{field, message}]` on validation failures.

Also: Flyway migrations (users, documents), a Spring Modulith test that fails the build if one
module reaches into another's internals, and GitHub Actions CI running `mvn verify`.

Why this phase exists: everything later (chunks, chat, quizzes) belongs to a user. Without
identity and ownership checks in place first, every later feature would have to retrofit them.

---

## 2. Pieces and commits

| Piece | Commit | What |
|---|---|---|
| 1a | `70a3322` | Mockito loaded as a `-javaagent` in tests; `-Xmx256m` for the test JVM |
| 1b | `2550cfe` | Flyway + `V1__create_users.sql` |
| 1c | `c7857e1` | `spring.mvc.problemdetails.enabled` (RFC 9457 errors) |
| 1d-1 | `304e13f` | `User` record + `UserRepository` (JdbcTemplate) |
| 1d-2 | `787179f` | BCrypt `PasswordEncoder` bean + `SignupService` |
| 1d-3a | `1222fdb` | `POST /auth/signup` with Bean Validation |
| 1d-3b | `ffa25ea` | 409 handler + `errors` list on 400 |
| 1d-3c | `90d0b6e` | custom constraint `@MaxUtf8Bytes` |
| 1e | `47dd760` | `SecurityConfig`: stateless filter chain, 401 problem+json |
| 1f-1 | `a1630a4` | `JwtProperties`, `JwtConfig` (HS256 encoder + decoder) |
| 1f-2 | `1052eb4` | `POST /auth/login`, `LoginService`, `TokenService` |
| 1f-3 + 1g | `0d6137c` | resource server accepts Bearer tokens; `GET /me` |
| 1h + 1i | `a19b9b5` | V2 documents table, upload, get, list (keyset pages) |
| 1j | `b6451ea` | Spring Modulith `ModularityTest` |
| 1k | `2afc7f8` | `.github/workflows/ci.yml` |

---

## 3. How a request flows

### 3.1 The filter chain sits in front of everything

```
HTTP request
  -> Tomcat (parses HTTP; multipart limit 25 MB per file)
  -> Spring Security filters (SecurityConfig)
       BearerTokenAuthenticationFilter: "Authorization: Bearer xxx"?
          yes -> JwtDecoder.decode(xxx): signature, alg=HS256, exp/nbf, iss
                   ok   -> SecurityContext holds a JwtAuthenticationToken (principal = Jwt)
                   fail -> entry point: 401, WWW-Authenticate: Bearer error="invalid_token"
          no  -> anonymous
       AuthorizationFilter: /health, /auth/**, /error permitted; everything else needs auth
          anonymous on a locked path -> entry point: 401, WWW-Authenticate: Bearer
  -> DispatcherServlet (Spring MVC) -> @Valid checks -> controller -> service -> repository -> Postgres
  -> exceptions -> @RestControllerAdvice handlers -> problem+json
```

The filters run **before** Spring MVC. That is why `SecurityConfig` writes its 401 by hand: a
`@RestControllerAdvice` only sees exceptions thrown inside MVC.

### 3.2 Signup

`AuthController.signup` -> `@Valid SignupRequest` (400 if a rule fails, service never called) ->
`SignupService.signUp`: strip the email, BCrypt-hash the password, `UserRepository.insert` ->
the unique index on `lower(email)` throws `DuplicateKeyException` on a clash -> mapped to
`EmailTakenException` -> `AuthExceptionHandler` -> 409.

### 3.3 Login

`AuthController.login` -> `LoginService.login`: `findByEmail` (case-insensitive) -> run
`passwordEncoder.matches` **always**, against the real hash or a dummy one -> on any failure throw
`InvalidCredentialsException` (401 "Invalid email or password.") -> on success
`TokenService.issue(userId)` -> `TokenResponse.bearer(...)`.

### 3.4 Upload

```
DocumentController.upload(jwt, file)
  ownerId = UUID(jwt.sub)                           <- never from the request body
  DocumentService.upload   (@Transactional)
    1. empty? 400.  > 25 MB? 413 (second line; Tomcat is the first)
    2. cleanFilename (display only)
    3. storage.stage(stream): copy to <dir>/.tmp/upload-*.part, SHA-256 and size in the same pass,
       keep the first 8 bytes
    4. DocumentType.detect(head, filename): magic bytes AND extension, else 415
    5. id = SELECT uuidv7();  storageKey = ownerId/id
    6. INSERT documents ... RETURNING *
    7. publishEvent(DocumentUploaded(id, ownerId))
    8. storage.commit: ATOMIC_MOVE temp -> <dir>/<ownerId>/<id>
    finally: storage.discard(temp)   (no-op after a successful move)
  -> 202 Accepted, Location: /documents/{id}, body = DocumentResponse
```

The order is chosen so a failure leaves nothing behind. Anything failing in steps 3-7 rolls
back the transaction, and `finally` deletes the temp file. The final file only appears at step
8, after the row exists in the (not yet committed) transaction. There is one gap left, in
section 9.

---

## 4. Design choices and the alternatives we rejected

| Choice | Why | Rejected |
|---|---|---|
| `JdbcTemplate` + hand-written repositories (D1) | You see every SQL statement; no hidden lazy loading; later pgvector SQL (`<=>`) fits naturally | JPA/Hibernate (magic to learn at the same time as everything else), Spring Data JDBC (less SQL control) |
| Flyway SQL migrations, frozen once applied | Schema history in git; every DB (laptop, CI, tests) built the same way | `ddl-auto`/hand-run SQL (drifts); editing applied files (checksum failure on start) |
| uuid ids from Postgres 18 `uuidv7()` | Not guessable like 1, 2, 3; time-ordered so the B-tree stays compact and `ORDER BY id` = upload order | bigserial (enumerable ids), random uuid v4 (scattered index inserts, no time order) |
| Case-insensitive unique index on `lower(email)` | The database enforces uniqueness even under concurrent signups | check-then-insert in Java (race: two requests both see "free") |
| BCrypt strength 10 | Slow on purpose (about 120 ms here, one reading), salted, built into Spring Security | SHA-256 (fast = cheap to brute-force); Argon2 (better, but extra dependency; fine later) |
| Password rule = 8+ chars, at most 72 **bytes** (`@MaxUtf8Bytes`) | BCrypt only reads 72 bytes; Spring's encoder rejects longer input, so we reject it up front with a clear 400 | silently truncating (two different passwords would match); counting characters (an emoji is 4 bytes) |
| 409 on taken email at signup, but one generic 401 at login | Signup must say "taken" to be usable; login has no such need, so it leaks nothing. Dummy-hash check hides the timing difference too | "no such user" / "wrong password" messages (account enumeration) |
| Stateless JWT bearer tokens, CSRF off (D2, D3) | No server session to store or share when we split services; tokens go in a header, so the browser never attaches them by itself, so CSRF has nothing to abuse | server sessions + cookies (needs CSRF protection and sticky or shared sessions) |
| HS256 now, RS256 in Phase 6 | One app signs and verifies, one secret is enough | RS256 now (key pair management before there is a second service) |
| Only an access token, 60 min, `sub` = user id | Smallest thing that works; payload is readable by anyone, so no email in it | refresh tokens (rotation, revocation table: a later extension) |
| `JWT_SECRET` env var, no default, validated at startup (>= 32 chars) | A missing or weak secret stops the app instead of running insecurely | a default in `application.yml` (public repo = anyone could forge tokens) |
| Spring Security resource server (Nimbus) | Battle-tested parsing and checking; we write configuration, not crypto | a hand-written JWT filter (easy to get `alg` handling or expiry wrong) |
| 401 for unknown paths without a token | Rules are "permit these, lock the rest": the chain doesn't know which paths exist | 404 first (would let strangers map the API) |
| Files on local disk, row in Postgres (D4) | Simple, free, easy to inspect; `DocumentStorage` interface lets S3/MinIO replace it | bytes in a `bytea` column (bloats the DB and its backups) |
| Storage key = `<ownerId>/<docId>`, never the filename | No user text ever becomes a path, so no `../` tricks; plus a `resolve` guard | saving under the original filename |
| Type from magic bytes **and** extension | `Content-Type` is a client claim; magic alone can't tell `.pptx` from `.docx` (both ZIP) | trusting `Content-Type`; a full parser (Tika, arrives in Phase 2) |
| Stage to temp, hash while copying, `ATOMIC_MOVE` last | One pass over 25 MB; readers never see half a file; failures leave nothing | write straight to the final path (half files on failure); hash in a second pass |
| 202 Accepted, not 201 | The file is saved but not processed yet (Phase 2 extracts and embeds it); `status` starts at `UPLOADED` | 201 (suggests the resource is complete) |
| Someone else's document answers 404, not 403 | 403 would confirm the id exists. Every query filters `owner_id` in SQL | a Java `if (doc.owner != me)` check in each controller (easy to forget once) |
| Keyset pagination (`id < before`) | Page 50 costs the same as page 1 (index seek on `(owner_id, id DESC)`); new uploads don't shift pages | `OFFSET` (reads and throws away every earlier row; duplicates and gaps when rows are inserted) |
| `DocumentUploaded` application event | `documents` announces the upload; Phase 2's `ingestion` listens without `documents` knowing it exists | `documents` calling ingestion directly (a dependency in the wrong direction) |
| Spring Modulith verify test | The modular monolith is only real if something fails the build when a module reaches into another | "we'll be careful" |
| Per-module `@RestControllerAdvice` + one shared `ApiExceptionHandler` | Each module maps its own exceptions; common handles MVC's built-in ones | one giant handler in `common` that imports every module's exceptions (breaks module boundaries) |

---

## 5. File-by-file walkthrough

Paths are under `backend/src/main/java/io/github/himanshu34562/study/` unless shown.

### 5.1 Build and config

- **`backend/pom.xml`**
  - New starters: `-flyway` + `flyway-database-postgresql`, `-validation`, `-security`,
    `-security-oauth2-resource-server`, `spring-security-crypto`.
  - Test starters: `-security-test` (needed: without it Boot 4's `@WebMvcTest` runs no security
    filters) and `spring-modulith-starter-test`.
  - `spring-modulith-api`: annotations only. It comes from the imported `spring-modulith-bom`
    2.1.3 (`<dependencyManagement>`, `<scope>import</scope>`).
  - Surefire config:
    - `argLine`: `-javaagent:${org.mockito:mockito-core:jar} -Xshare:off -Xmx256m`; the jar path
      comes from `maven-dependency-plugin:properties`.
    - `environmentVariables`: `JWT_SECRET` (a test-only value).
    - `systemPropertyVariables`: `app.storage.dir` = `target/test-uploads`.
- **`backend/src/main/resources/application.yml`**
  - `spring.mvc.problemdetails.enabled: true`.
  - `spring.servlet.multipart.max-file-size: 25MB` and `max-request-size: 26MB`.
  - `app.jwt.secret: ${JWT_SECRET}` (no default), `issuer: study-assistant`, `ttl: 60m`.
  - `app.storage.dir: ${STORAGE_DIR:./data/uploads}`, `max-file-size: 25MB`.
- **`.env.example`** (repo root): lists `JWT_SECRET` (make one with `openssl rand -base64 48`) and
  an optional `POSTGRES_PASSWORD`. The real `.env` is gitignored.
- **`.github/workflows/ci.yml`**: on push to `main`/`phase-*` and on PRs, it runs checkout,
  Temurin 21 with the Maven cache, then `mvn -B verify` in `backend`, and uploads the surefire
  reports on failure. Permissions are read-only, a newer push cancels the older run, and the
  timeout is 20 min.

### 5.2 Migrations (`backend/src/main/resources/db/migration/`)

- **`V1__create_users.sql`**: `users(id uuid PK default uuidv7(), email text, password_hash text,
  created_at timestamptz default now())`, plus a unique index `users_email_lower_key ON
  (lower(email))`. It has run on the Compose DB (checksum 395801617), so it is **frozen**.
- **`V2__create_documents.sql`**: the `documents` table has:
  - `owner_id` FK to users (`ON DELETE CASCADE`);
  - `size_bytes > 0`;
  - `sha256`;
  - `storage_key UNIQUE`;
  - `status` CHECK in `UPLOADED/PROCESSING/READY/FAILED`;
  - `created_at`.

  Index `(owner_id, id DESC)`. Not yet applied to the Compose DB: it runs the first time you
  start the app (section 8).

### 5.3 `common` (shared by every module)

- **`HealthController`** (Phase 0): `SELECT 1`, then UP or 503.
- **`ApiExceptionHandler`** extends `ResponseEntityExceptionHandler`, so Boot's own default
  handler steps aside. It overrides `handleMethodArgumentNotValid` to add `errors:
  [{field, message}]`, sorted by field, with the detail "Some fields are invalid." The nested
  record `FieldProblem` becomes the JSON shape.
- **`validation/MaxUtf8Bytes`** + **`MaxUtf8BytesValidator`**: a custom Bean Validation constraint.
  `value.getBytes(UTF_8).length <= max`; null passes (that is `@NotNull`'s job). It targets
  fields, so on a record component it is checked once.
- **`validation/package-info.java`**: `@NamedInterface("validation")` makes this subpackage part
  of `common`'s public API for Modulith.
- **`SecurityConfig`** (public, so any module's web test can `@Import` it): one
  `SecurityFilterChain` bean.
  - CSRF off; `STATELESS` sessions; permit `/health`, `/auth/**`, `/error`; everything else is
    authenticated.
  - `oauth2ResourceServer(jwt)`.
  - Two entry points, both calling `writeUnauthorized`. It writes a `ProblemDetail` with
    Boot's `JsonMapper`, and its `WWW-Authenticate` header is `Bearer`, or
    `Bearer error="invalid_token"` when a token was sent but rejected
    (`InvalidBearerTokenException`).
- **`JwtProperties`**: record bound to `app.jwt` with `@ConfigurationProperties` + `@Validated`.
  `secret` must have at least 32 characters (HS256 needs at least 256 bits; checked in the
  constructor since Phase 2), plus `issuer` and
  `Duration ttl` ("60m" is parsed by Boot). `toString()` masks the secret, so it never lands in
  logs.
- **`JwtConfig`**: `@EnableConfigurationProperties(JwtProperties.class)`.
  - `jwtEncoder`: `NimbusJwtEncoder.withSecretKey(key).build()`.
  - `jwtDecoder`: `NimbusJwtDecoder.withSecretKey(key).macAlgorithm(HS256).build()`, then
    `setJwtValidator(JwtValidators.createDefaultWithIssuer(issuer))`, which checks
    exp/nbf with 60 s skew, plus `iss`.
  - `signingKey` builds a `SecretKeySpec(bytes, "HmacSHA256")`.

  Having a `JwtDecoder` bean is also what made Boot's "Using generated security password" log
  line disappear.

### 5.4 `auth`

- **`User`**: record `(id, email, passwordHash, createdAt)`, which mirrors a `users` row.
- **`UserRepository`**:
  - `insert(email, hash)` uses `INSERT ... RETURNING` (one round trip gives back the
    generated id and timestamp).
  - `findByEmail` uses `WHERE lower(email) = lower(?)`, which also uses the index.
  - `findById`.
  - `USER_ROW` is a `RowMapper` lambda. Everything is package-private: other modules can't
    touch users directly.
- **`PasswordConfig`**: `@Bean PasswordEncoder` = `new BCryptPasswordEncoder()` (strength 10).
- **`SignupService`**: strips the email and hashes the password, then inserts. It turns
  `DuplicateKeyException` into `EmailTakenException` (cause kept).
- **`SignupRequest`** / **`SignupResponse`**:
  - email: `@NotBlank @Email @Size(max = 254)`.
  - password: `@NotNull @Size(min = 8)` and `@MaxUtf8Bytes(72)`.
- **`LoginRequest`**: `@NotBlank` fields, the same 254 and 72 limits, and no minimum length
  (old accounts may predate a rule change).
- **`LoginService`**:
  - `dummyHash` is made once in the constructor.
  - `login()` always runs `matches`, then throws `InvalidCredentialsException` for an unknown
    email or a wrong password alike.
- **`TokenService`**:
  - `issue(userId)` builds `JwtClaimsSet` (`iss`, `sub`, `iat`, `exp`) with a `JwsHeader` HS256.
  - It returns the nested record `AccessToken(value, expiresInSeconds)`.
- **`TokenResponse`**: `(accessToken, tokenType, expiresIn)`, built with `bearer(AccessToken)`.
  These are OAuth-style field names, so clients know them.
- **`AuthController`**: `POST /auth/signup` answers 201 with `@ResponseStatus(CREATED)`;
  `POST /auth/login` answers 200.
- **`AuthExceptionHandler`**: `EmailTakenException` becomes 409. `InvalidCredentialsException`
  becomes 401 with `WWW-Authenticate: Bearer`, written as `ResponseEntity` so a header can be
  added.
- **`MeController`**: `GET /me` takes `@AuthenticationPrincipal Jwt jwt` and looks up `sub`.
  If the row is gone (token still valid, user deleted), it throws `ResponseStatusException(404)`.

### 5.5 `documents`

- **`StorageProperties`**: record bound to `app.storage`, `(@NotNull Path dir, @NotNull DataSize
  maxFileSize)`. Boot converts "25MB" to `DataSize` and a string to `Path`.
- **`DocumentsConfig`**: `@EnableConfigurationProperties(StorageProperties.class)`.
- **`DocumentType`**: enum `PDF`, `PPTX`, `PPT`, each with a MIME type, an extension and magic
  bytes.
  - The magic bytes: `%PDF-`; ZIP `PK\3\4`; OLE2 `D0 CF 11 E0 A1 B1 1A E1`.
  - `detect(head, filename)` returns `Optional<DocumentType>`; both the magic and the
    extension must match.
- **`DocumentStorage`**: interface with `stage(InputStream) -> StagedFile`, `commit(staged, key)`
  and `discard(staged)`. It lets tests or S3 swap the disk.
- **`LocalDiskStorage`**: the disk version.
  - The root is absolute and normalized; the temp dir is `root/.tmp`, on the same filesystem,
    so the move can be atomic.
  - `stage` copies through a `DigestInputStream`.
  - `commit` does `Files.move(..., ATOMIC_MOVE)`.
  - `resolve(key)` refuses paths that leave root.
- **`Document`**: the row record.
- **`DocumentRepository`**:
  - `nextId()` runs `SELECT uuidv7()`. The id is needed before the insert because it names
    the file.
  - `insert ... RETURNING`.
  - `findByIdAndOwner`.
  - `listByOwner(owner, before, limit)` is two SQL variants (with or without a cursor).
- **`DocumentUploaded`**: public record `(documentId, ownerId)`. Public because Phase 2's
  listener in another module will receive it.
- **`DocumentExceptions`**: nested exceptions `EmptyDocumentException`,
  `DocumentTooLargeException`, `UnsupportedDocumentTypeException` and `DocumentNotFoundException`.
- **`DocumentsExceptionHandler`**: maps them to 400, 413 (`CONTENT_TOO_LARGE`), 415 and 404.
  When Tomcat itself refuses an oversized body, Spring throws
  `MaxUploadSizeExceededException`. It is not handled here: `ApiExceptionHandler`'s parent,
  `ResponseEntityExceptionHandler`, already turns it into a 413 problem (`UploadLimitOverHttpTest`
  checks this).
- **`DocumentService`**: see 3.4. `cleanFilename`:
  - keeps what follows the last `/` or `\` (browsers may send `C:\...`);
  - drops control characters;
  - turns an empty name into "document";
  - shortens names over 255 characters by keeping the **end**, so the extension survives.
- **`DocumentController`**:
  - `upload` returns `ResponseEntity.accepted().location(...)`.
  - `list` has `@Min(1) @Max(100) int limit` (Spring's built-in method validation, so 400
    outside the range) and a `UUID before` cursor. `nextBefore` is the last id when the page is
    full, else null.
  - `get`.
  - The nested records `DocumentResponse` and `DocumentPage` keep `storageKey` and `ownerId`
    out of the API.

### 5.6 Tests (`backend/src/test/java/...`)

| Test | Kind | What it proves |
|---|---|---|
| `ModularityTest` (2) | ArchUnit via Modulith, no Spring context | module boundaries; lists modules in the log |
| `StudyApplicationTest` (4) | full context + Testcontainers | app starts, pgvector present, v7 ids, case-insensitive duplicate email fails |
| `UserRepositoryTest` (4) | full context, `@Transactional` (rolled back) | insert returns the row; find ignores case; duplicates fail |
| `SignupServiceTest` (3) | Mockito unit | hash stored, not password; email stripped; duplicate becomes `EmailTakenException` |
| `LoginServiceTest` (3) | Mockito unit, **spy** on a real BCrypt (strength 4) | unknown email still calls `matches` (timing) |
| `TokenServiceTest` (2) | unit with real encoder/decoder (`JwtTestSupport`) | claims and lifetime; payload has no email |
| `JwtConfigTest` (5) | unit | round trip; other secret, edited payload, expired, wrong issuer all rejected |
| `MaxUtf8BytesTest` (4) | plain Hibernate Validator | bytes not characters; null passes; field name in the violation |
| `AuthControllerTest` (11) | `@WebMvcTest` + `@Import(SecurityConfig, JwtConfig)`, services mocked | status codes and exact JSON; invalid input never reaches the service |
| `HealthControllerTest` (4) | `@WebMvcTest` | UP, 503, 405 problem, 401 on unknown path |
| `AuthFlowIntegrationTest` (8) | full context, MockMvc, real DB | signup -> login -> /me; case; same 401 for both causes; garbage / foreign-secret / expired tokens get `invalid_token`; deleted user 404 |
| `DocumentTypeTest` (6), `LocalDiskStorageTest` (4, `@TempDir`), `DocumentServiceTest` (4) | unit | detection rules; hash and size; atomic commit; traversal guard; filename cleanup |
| `DocumentsIntegrationTest` (10) | full context, MockMvc `.multipart()`, `@RecordApplicationEvents` | 202 + row + file + event; type from bytes; 415 leaves no temp file; 400; 413; 401; others' docs 404 and unlisted; paging cursor; limit bounds |
| `UploadLimitOverHttpTest` (1) | `RANDOM_PORT`, real Tomcat, raw `java.net.Socket` | 25 MB + 1 byte answers 413 problem+json (see the limitation on early closes below) |

All Spring-context tests share **one** Postgres container: same configuration, so Spring's
test context cache reuses the context, and the container with it.

---

## 6. Library calls and annotations, explained simply

**Spring Security**
- `SecurityFilterChain` / `HttpSecurity`: a builder that produces the list of servlet filters.
  Rules are read top to bottom; the first match wins.
- `oauth2ResourceServer(o -> o.jwt(...))`: adds `BearerTokenAuthenticationFilter`, which reads the
  header and calls the `JwtDecoder` bean.
- `@AuthenticationPrincipal Jwt jwt`: hands the controller the decoded token.
  `jwt.getSubject()` is the `sub` claim.
- `InvalidBearerTokenException`: "a token was sent, and it was bad". We use it to choose the
  `invalid_token` header.
- `PasswordEncoder.encode/matches`: BCrypt hashes look like `$2a$10$<22-char salt><31-char hash>`.
  The salt and cost live inside the string, so `matches` needs nothing else.

**JWT (Nimbus through Spring)**
- A JWT is `base64url(header).base64url(payload).base64url(signature)`. Anyone can read the
  first two parts; only a holder of the secret can make a valid third part.
- `NimbusJwtEncoder.withSecretKey` signs. `NimbusJwtDecoder...macAlgorithm(HS256)` verifies and
  refuses any other `alg`; that blocks "alg: none" tricks.
- `JwtValidators.createDefaultWithIssuer`: checks `exp`/`nbf` (with 60 s clock skew) and `iss`.
- Catch found in testing: `jwt.getIssuer()` tries to turn `iss` into a URL, and fails for
  "study-assistant". Use `getClaimAsString("iss")`.

**Spring Boot configuration**
- `@ConfigurationProperties("app.jwt")` on a record binds YAML keys to record components.
  `@Validated` runs Bean Validation on them at startup, so a bad config fails fast with a clear
  message.
- `DataSize`, `Duration`, `Path`: Boot converts "25MB", "60m" and "./data/uploads" for you.

**Spring MVC**
- `MultipartFile`: the uploaded part. `getInputStream()` streams it, so we never hold 25 MB in
  memory; Tomcat spools big parts to a temp file.
- `ResponseEntity.accepted().location(uri).body(x)`: 202 with a `Location` header.
- `@Min/@Max` on a `@RequestParam`: method validation, built into Spring 6.1+; failure is 400.
- `ResponseStatusException(HttpStatus.NOT_FOUND)`: a quick one-off error with no custom
  exception class.
- `ProblemDetail.forStatusAndDetail(status, detail)`: the RFC 9457 body. Spring fills in
  `instance` and sets the content type.

**Spring events and transactions**
- `ApplicationEventPublisher.publishEvent(obj)`: calls every `@EventListener` for that type,
  synchronously, in the same thread and transaction. There are no listeners yet; Phase 2 adds
  one.
- `@Transactional`: one database transaction for the method. An unchecked exception rolls it
  back. `readOnly = true` is a hint for reads.

**Java standard library**
- `DigestInputStream(in, MessageDigest.getInstance("SHA-256"))`: a wrapper that updates the
  hash with every byte read through it.
- `InputStream.transferTo(out)`: copies everything and returns the byte count.
- `Files.createTempFile(dir, prefix, suffix)`: a unique name, created atomically.
- `Files.move(src, dst, ATOMIC_MOVE)`: a `rename(2)` system call on Linux. It is atomic within
  one filesystem (the file appears whole or not at all), and it fails across filesystems
  instead of silently copying; that's why `.tmp` sits inside the storage dir.
- `Path.normalize()` + `startsWith(root)`: resolves `..` and then checks the path is still
  inside root.
- `HexFormat.of().formatHex(bytes)`: bytes to lowercase hex (Java 17+).
- `Arrays.equals(a, aFrom, aTo, b, bFrom, bTo)`: compares ranges without copying.

**Testing**
- `@RecordApplicationEvents` + `ApplicationEvents.stream(DocumentUploaded.class)`: sees which
  events were published during a test.
- `MockMvcTester.post().multipart().file(...)`: fake multipart requests without a server.
- `@SpringBootTest(webEnvironment = RANDOM_PORT)`: starts a real Tomcat. Needed once, to check
  Tomcat's own size limit. The request is written by hand on a `java.net.Socket`: see section 9
  for why an HTTP client library made the test flaky.
- `Mockito.spy(realObject)`: a real object whose calls are recorded, so the test can check
  "`matches` was called" while BCrypt still really runs.
- Spring Modulith `ApplicationModules.of(StudyApplication.class).verify()`:
  - each direct subpackage of the root is a module;
  - only a module's root-package types are visible to others, unless the module publishes a
    `@NamedInterface`;
  - cycles between modules fail.

---

## 7. How the classes connect (module view)

```
auth  ----uses---->  common (JwtProperties; validation.MaxUtf8Bytes via @NamedInterface)
documents --uses-->  (Spring's Jwt only; no auth classes)
warmup: standalone (Phase 0)
common: HealthController, ApiExceptionHandler, SecurityConfig, JwtConfig, JwtProperties

Inside auth:     AuthController -> SignupService -> UserRepository -> JdbcTemplate
                                -> LoginService  -> UserRepository, PasswordEncoder, TokenService -> JwtEncoder
                 MeController   -> UserRepository
Inside documents: DocumentController -> DocumentService -> DocumentRepository, DocumentStorage (LocalDiskStorage),
                                                           ApplicationEventPublisher (DocumentUploaded)
```

`documents` identifies the user only through the `Jwt` principal's `sub`, so it needs no
`auth` class. That's the boundary that lets `auth` become its own service in Phase 6.

---

## 8. Build, run, test

### Tests (no local database needed; Testcontainers starts its own)
```bash
cd ~/final_projects/study-assistant/backend
mvn verify
```
Expected at the end:
```
[INFO] Tests run: 104, Failures: 0, Errors: 0, Skipped: 0
[INFO] BUILD SUCCESS
```
Here it took a few minutes; the biggest cost is starting Spring contexts and the one container.
One class: `mvn verify -Dtest=DocumentsIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false`.

### Run the real app (your infra steps, not yet done for Phase 1's later pieces)
1. `cp .env.example .env`, then put `JWT_SECRET=$(openssl rand -base64 48)` output in it.
2. `docker compose up -d --wait` (repo root), expected `Container ... Healthy`.
3. `cd backend && mvn -q -DskipTests package && set -a && source ../.env && set +a && java -Xmx256m -jar target/study-backend-0.1.0-SNAPSHOT.jar`.
   The log shows `Migrating schema "public" to version "2 - create documents"` the first time.
4. Smoke test:
```bash
TOKEN=$(curl -s localhost:8080/auth/login -H 'Content-Type: application/json' \
  -d '{"email":"asha@example.com","password":"correct horse battery"}' | sed -E 's/.*"accessToken":"([^"]+)".*/\1/')
curl -s localhost:8080/me -H "Authorization: Bearer $TOKEN"          # {"id":"...","email":"asha@example.com",...}
curl -si localhost:8080/documents -H "Authorization: Bearer $TOKEN" -F file=@some.pdf   # HTTP/1.1 202, Location: /documents/...
curl -s localhost:8080/documents -H "Authorization: Bearer $TOKEN"    # {"items":[...],"nextBefore":null}
curl -si localhost:8080/me                                           # 401, WWW-Authenticate: Bearer
```
Files land in `backend/data/uploads/<userId>/<docId>` (gitignored by `uploads/`).

### CI
Runs on GitHub after a push. It has not run yet, because nothing from this phase is pushed.

---

## 9. Known limitations (honest list)

- **Orphan file window.** If the database commit fails *after* the atomic move, the file stays
  on disk without a row. The reverse (row without file) can't happen. A cleanup job, or the
  outbox pattern in Phase 5, would close it.
- **The event is in-process and synchronous.** `DocumentUploaded` has no listener yet. If the
  app dies between commit and processing, nothing retries. Phase 2 uses a transactional listener;
  Phase 5 uses a queue (or Modulith's event publication registry) for at-least-once delivery.
- **No refresh tokens or revocation.** A stolen token works until it expires (60 min); logout is
  client-side only.
- **No rate limiting on login.** BCrypt's cost slows brute force, but nothing caps attempts.
  Redis rate limiting is planned (Phase 3).
- **Signup reveals whether an email is registered** (409). We accept it for usability; login does
  not leak it.
- **Type detection is shallow.** A file with valid magic bytes and the right extension but broken
  or malicious contents passes. Phase 2 parses files with Tika in a bounded way.
- **No virus scanning, no per-user quota, no delete endpoint yet.**
- **Duplicate uploads are stored twice.** `sha256` is saved so Phase 2 can skip re-embedding,
  but storage isn't deduplicated.
- **Fixed at the start of Phase 2:** a rejected `JWT_SECRET` used to be printed in Boot's startup
  error. `JwtProperties` now checks it in its constructor ([P1-07](../DIFFICULTIES.md#p1-07)).
- **Last page quirk:** when the final page is exactly full, `nextBefore` is set and the next
  request returns an empty page. This is normal for keyset paging without a count.
- **413 then close: some clients report a reset, not the 413.** Tomcat closes the connection
  after a 413. If the client is still sending (a file far over 25 MB, or a request whose declared
  `Content-Length` is over 26 MB, which Tomcat refuses after about 8 ms without reading it), the
  client's next write fails with "Broken pipe". The JDK `HttpClient` then throws the 413 away:
  the first version of `UploadLimitOverHttpTest` used it and failed in 1 of 4 runs. A raw
  socket received the 413 in both cases we tried (1 byte over and 3 MB over). Tomcat's
  `swallowAbortedUploads` did not fix the test (0 of 5 runs passed), so it was reverted. Full
  story: [P1-12](../DIFFICULTIES.md#p1-12). The proper fix lives in the client: check the file size in
  the browser before uploading (Phase 3 frontend).
- **BCrypt timing numbers** (about 120 ms at strength 10) are single readings on this laptop, not
  benchmarks.

### Difficulties

Problems we hit in this phase, newest first. Each links to its entry in
[DIFFICULTIES.md](../DIFFICULTIES.md), with the exact error, root cause, fix and lesson.

- [P1-13](../DIFFICULTIES.md#p1-13): our own docs overstated a test result
- [P1-12](../DIFFICULTIES.md#p1-12): the 25 MB upload-limit test failed only sometimes over real HTTP
- [P1-11](../DIFFICULTIES.md#p1-11): `package org.springframework.modulith does not exist`
- [P1-10](../DIFFICULTIES.md#p1-10): missing library when building a multipart request in a test
- [P1-09](../DIFFICULTIES.md#p1-09): reading the token issuer threw an exception
- [P1-08](../DIFFICULTIES.md#p1-08): the laptop ran out of free memory and work stalled
- [P1-07](../DIFFICULTIES.md#p1-07): a rejected `JWT_SECRET` was printed in the startup error (fixed at the start of Phase 2)
- [P1-06](../DIFFICULTIES.md#p1-06): all tests passed while the real app rejected everything
- [P1-05](../DIFFICULTIES.md#p1-05): the app would not start because the database was down
- [P1-04](../DIFFICULTIES.md#p1-04): the password length error named a field that doesn't exist
- [P1-03](../DIFFICULTIES.md#p1-03): a setting was silently ignored because of YAML indentation
- [P1-02](../DIFFICULTIES.md#p1-02): every test run printed Mockito and JVM warnings
- [P1-01](../DIFFICULTIES.md#p1-01): this machine could not reach GitHub over SSH

---

## 10. Interview questions (with answers)

**Q1. Why did you store JWTs in the Authorization header, and why is CSRF protection off?**
CSRF works because the browser attaches cookies to any request to a site, even one triggered by
another site. Our token is in a header that our JavaScript adds explicitly, so a forged
cross-site request carries no credentials. With no session cookie, there's nothing for CSRF to
abuse. If we moved the token to a cookie (e.g. to protect it from XSS), we would need CSRF
protection back (SameSite cookies plus a CSRF token).

**Q2. How does your login avoid account enumeration?**
The response is the same for an unknown email and a wrong password: 401 with the same message.
The timing is the same too: for an unknown email we still run a BCrypt comparison against a
dummy hash made at startup. Without that, unknown emails would answer about 100 ms faster, and
an attacker could tell which emails are registered. `LoginServiceTest` checks that `matches`
runs on the unknown-email path.

**Q3. A user asks for `/documents/{id}` of another user's document. What happens, and why 404
rather than 403?**
The SQL is `WHERE id = ? AND owner_id = ?`, with the owner taken from the token's `sub`, never
from the request. The row isn't found, so the answer is 404. A 403 would confirm that the id
exists. Putting the owner filter in the repository means a forgotten check in a controller
can't leak data.

**Q4. Walk me through what happens when an upload fails halfway.**
The file is first streamed to a temp file, with SHA-256 and size computed in the same pass.
Then come type detection, id generation, row insert and event, all inside one transaction.
Only then is the temp file moved into place with an atomic rename. An exception anywhere before
the move rolls back the transaction, and `finally` deletes the temp file, so nothing is left.
The remaining gap is a commit failure after the move, which leaves an orphan file, never a row
pointing at a missing file. An outbox or a cleanup job would close that gap.

**Q5. Why keyset pagination instead of OFFSET?**
`OFFSET 1000 LIMIT 20` makes the database read and throw away 1000 rows, so deep pages get
slower. If new rows arrive between requests, items shift: you see some twice or skip some.
Keyset paging asks for "the next 20 older than the last id I saw" (`id < ? ORDER BY id DESC`),
which is an index seek on `(owner_id, id DESC)`. It costs the same at any depth and is stable
under inserts. It works because uuidv7 ids are time-ordered. The trade-off: you can't jump to
page 37.

**Q6 (bonus). How do you know your modules really are modules?**
`ModularityTest` uses Spring Modulith, which reads the compiled classes with ArchUnit. It fails
if a module uses another module's internal (subpackage) types, or if modules form a cycle. I
checked that it catches a real violation: removing `@NamedInterface` from `common.validation`
made it fail with "Module 'auth' depends on non-exposed type ... MaxUtf8Bytes".

---

## 11. Resume wording this phase supports

Backed by code and tests:
- "Built JWT (HS256) stateless authentication with Spring Security 7 resource server, BCrypt
  password hashing, and timing-safe login that prevents account enumeration."
- "Implemented owner-scoped document upload with magic-byte type validation, SHA-256 hashing
  while streaming, atomic file commits and keyset pagination over Postgres (Flyway migrations)."
- "104 unit and integration tests (Testcontainers Postgres, MockMvc, real-HTTP limit test),
  module boundaries enforced with Spring Modulith, CI on GitHub Actions."

Not yet backed, so don't claim these: any throughput or latency numbers (no benchmark yet);
"production-ready" (the limitations above apply). Say "CI on GitHub Actions" only once it has
actually run green on GitHub.
