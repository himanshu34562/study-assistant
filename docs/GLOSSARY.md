# Glossary: where each term comes from

Every word in a file comes from one of four sources (WORKING_STYLE.md rule 9). Updated at the
end of each piece. "First seen" names the file where we met it.

## 1. The Java language (keywords and syntax)
| Term | Job | First seen |
|---|---|---|
| `package` | names the namespace a file belongs to; must match its folder | SmokeTest |
| `import`, `import static` | bring a class / a static method into scope by short name | SmokeTest |
| `class` | defines a type with fields and methods | SmokeTest |
| `record` | immutable data type; compiler writes fields, constructor, getters, equals/hashCode/toString | Chunk |
| compact constructor `public Chunk {` | record constructor with no parameter list, for validation | Chunk |
| `interface` | a contract: methods with no state | EmbeddingProvider |
| `implements` | a class signs an interface's contract | FakeEmbedder |
| `default` method | interface method with a body, inherited by every implementation | EmbeddingProvider |
| `public` / `private` / no modifier | visible to everyone / this class / this package only | Chunk, InMemoryVectorStore |
| `static` | belongs to the class, not to an object | FakeEmbedder |
| `final` | field set once; class cannot be subclassed | TextChunker |
| `void`, `int`, `float`, `double` | no return value; primitive number types | SmokeTest, Chunk |
| `new` | creates an object or array | TextChunker |
| `this`, `this(...)` | the current object; call another constructor | TextChunker, FakeEmbedder |
| `return`, `if`, `for`, `for (x : xs)`, `break`, `continue` | control flow | TextChunker, FakeEmbedder |
| `throw`, `try`, `catch` | raise / handle an exception | Chunk, AskNotes |
| checked vs unchecked exception | the compiler forces handling of checked ones (IOException) | AskNotes |
| arrays `float[]`, `{1, 0}`, `new float[n]` | fixed-size, zero-filled sequences | EmbeddingProvider |
| generics `List<Chunk>`, diamond `<>` | type parameters; the compiler infers them | TextChunker |
| `@` annotation syntax | attaches metadata that a tool or framework reads | SmokeTest |
| package-private (no access keyword) | visible only inside the same package; Spring can still create such beans | UserRepository (1d-1) |
| `"""` text block | multi-line string literal (Java 15+); JSON in tests without `\"` | AuthControllerTest (1d-3a) |
| `extends` a class, `@Override protected` | inherit and replace a method (like a C++ virtual override); protected = visible to subclasses; @Override makes the compiler check the signature | ApiExceptionHandler (1d-3b) |
| `@interface`, `default` in an annotation, the `value()` short form, `Class<?>[]` / `Class<? extends X>[]` | declare an annotation type (its methods are parameters); defaults; `@X(72)`; generic wildcards | MaxUtf8Bytes (1d-3c) |
| `implements` (again) | class fulfils an interface | MaxUtf8BytesValidator (1d-3c) |
| lambda `x -> ...`, method reference `Chunk::text` | small inline functions | TextChunkerTest, InMemoryVectorStore |
| nested type, anonymous class `new I() {...}` | type inside a type; one-off implementation | InMemoryVectorStore, its test |
| text block `"""` | multi-line string literal | AskNotesTest |
| class literal `X.class` | an object describing a class | StudyApplication |
| `main(String[] args)` | entry point; name and signature fixed by Java | AskNotes |
| `var` | let the compiler infer a local variable's type | jshell |
| `boolean`, `null`, `&&`, `!=` | true/false type; "no object"; AND that stops early; not-equal | HealthController |
| unboxing (`Integer` compared with `1`) | turns an `Integer` into an `int`; throws on `null` | HealthController |

## 2. The Java standard library
| Term | Package | Job | First seen |
|---|---|---|---|
| `String` (`length`, `substring`, `repeat`, `strip`, `split`, `toLowerCase`, `hashCode`) | java.lang | text | Chunk, FakeEmbedder |
| `Math.min`, `Math.floorMod`, `Math.sqrt` | java.lang | arithmetic helpers | TextChunker, FakeEmbedder |
| `System.out`, `System.err`, `printf`, `System.exit` | java.lang | console output; exit code | AskNotes |
| `Runtime.version().feature()` | java.lang | running JVM's major version | SmokeTest |
| `@Override` | java.lang | compiler checks the method really overrides | FakeEmbedder |
| `IllegalArgumentException`, `IllegalStateException`, `NullPointerException`, `UnsupportedOperationException`, `ArrayIndexOutOfBoundsException` | java.lang | standard unchecked errors | Chunk, InMemoryVectorStore |
| `List`, `ArrayList`, `List.of`, `List.copyOf` | java.util | ordered collections; read-only copies | TextChunker |
| `Objects.requireNonNull` | java.util | fail fast on null | Chunk |
| `Locale.ROOT` | java.util | language-neutral lowercasing | FakeEmbedder |
| `Comparator.comparingDouble(...).reversed()` | java.util | build a sort order | InMemoryVectorStore |
| `Arrays.equals` | java.util | compare array contents | jshell (2b) |
| `stream()`, `map`, `filter`, `sorted`, `limit`, `toList` | java.util.stream | collection pipelines | InMemoryVectorStore, AskNotes |
| regex `\p{L}`, `\p{N}` | java.util.regex (via split) | letter / digit classes | FakeEmbedder |
| `Path.of`, `Files.readString`, `NoSuchFileException`, `MalformedInputException` | java.nio.file, java.nio.charset | file paths and reading | AskNotes |
| `IOException` | java.io | checked I/O error | AskNotes |
| `Integer`, `Double` | java.lang | object versions of `int` / `double`; can be `null` | HealthController, StudyApplicationTest |
| `UUID`, `.version()` | java.util | 128-bit id type; `.version()` is 7 for uuidv7 | StudyApplicationTest (1b) |
| `Optional` (`.isEmpty()`), `.stream().findFirst()` | java.util, java.util.stream | maybe-a-value (like std::optional); first element if any | UserRepository (1d-1) |
| `String.strip()`, `UUID.randomUUID()` | java.lang, java.util | trim whitespace (Unicode-aware); random v4 UUID | SignupService, SignupServiceTest (1d-2) |
| `getBytes(StandardCharsets.UTF_8)`, `UUID.fromString` | java.lang, java.nio.charset, java.util | count UTF-8 bytes (BCrypt limit); fixed UUID for tests | SignupRequest, AuthControllerTest (1d-3a) |
| `RuntimeException`, `super(message, cause)` | java.lang | base for our unchecked exceptions; keep the original error as the cause | EmailTakenException (1d-2) |
| `Comparator.comparing(...).thenComparing(...)` | java.util | sort by one key, then another | ApiExceptionHandler (1d-3b) |
| `@Retention(RUNTIME)`, `@Target(FIELD)`, `@Documented`; `Set` | java.lang.annotation, java.util | keep at runtime / where allowed (on a record component FIELD = checked once) / in Javadoc; unordered unique collection | MaxUtf8Bytes, MaxUtf8BytesTest (1d-3c) |
| `URI.create`; `throws IOException` / `throws Exception` | java.net, java.io | build a URI; declare checked exceptions a method may throw | SecurityConfig (1e) |
| `Instant`, `OffsetDateTime`, `.toInstant()` | java.time | exact UTC moment; date-time with offset (how timestamptz arrives) | UserRepository (1d-1) |
| `ResultSet` (`getObject(col, Type.class)`, `getString(col)`) | java.sql (JDBC) | cursor over result rows; read a column of the current row | UserRepository (1d-1) |
| `Duration` (`toSeconds`), `Instant.plus`, `SecretKey`, `SecretKeySpec(bytes, "HmacSHA256")` | java.time, javax.crypto | a length of time ("60m" in YAML); add to an instant; raw secret bytes as an HMAC key | JwtProperties, JwtConfig (1f-1) |
| `MessageDigest.getInstance("SHA-256")`, `DigestInputStream`, `HexFormat.of().formatHex`, `NoSuchAlgorithmException` | java.security, java.util | hash while reading (one pass); bytes to hex | LocalDiskStorage (1h) |
| `InputStream` (`transferTo`, `readNBytes`), `OutputStream`, `UncheckedIOException` | java.io | copy a stream and get the byte count; first N bytes; an IOException wrapped as unchecked | LocalDiskStorage (1h) |
| `Files` (`createDirectories`, `createTempFile`, `newInputStream`, `newOutputStream`, `move(..., StandardCopyOption.ATOMIC_MOVE)`, `deleteIfExists`, `exists`, `size`), `Path` (`resolve`, `normalize`, `toAbsolutePath`, `startsWith`, `getParent`) | java.nio.file | temp files; atomic rename (rename(2), same filesystem only); path-traversal guard | LocalDiskStorage (1h) |
| `enum` with fields + constructor, `values()`, `Arrays.equals(a, from, to, b, from, to)`, `Arrays.copyOf` | language + java.util | fixed set of constants carrying data; compare array ranges; padded copy (test) | DocumentType (1h) |
| `List.getLast()` | java.util (Java 21, SequencedCollection) | last element | DocumentController (1i) |
| `finally` | language | runs whether the try block returns or throws (temp-file cleanup) | DocumentService (1h) |

## 3. Third-party libraries (the import prefix tells you which)
| Term | Library (prefix) | Job | First seen |
|---|---|---|---|
| `@Test`, `assertEquals`, `assertTrue`, `assertFalse`, `assertThrows`, `assertArrayEquals` | JUnit 6 (org.junit.jupiter) | mark tests; check results | SmokeTest |
| `assertThat(...)` | AssertJ (org.assertj) | readable chained assertions | HealthControllerTest |
| `assertThatThrownBy(() -> ...)` | AssertJ (org.assertj) | run the lambda, check it threw | StudyApplicationTest (1b) |
| `SpringApplication.run`, `@SpringBootApplication` | Spring Boot (org.springframework.boot) | start the app; config + scan + auto-config | StudyApplication |
| `@SpringBootTest`, `@WebMvcTest`, `@TestConfiguration`, `@ServiceConnection` | Spring Boot test | full-context test; web slice; test-only beans; point app at a container | tests |
| `@RestController`, `@GetMapping` | Spring Framework (org.springframework.web) | controller bean; route GET path | HealthController |
| `@Autowired`, `ApplicationContext`, `@Bean`, `@Import` | Spring Framework (beans, context) | inject; bean container; define bean; add config | tests |
| `JdbcTemplate` (`execute`, `queryForObject`) | Spring Framework (org.springframework.jdbc) | run SQL | StudyApplicationTest |
| `MockMvcTester`, `HttpStatus`, `MediaType` | Spring Framework (test, http) | fake HTTP requests; status and content types | HealthControllerTest |
| `ResponseEntity` (`ok`, `status(...).body(...)`, `getBody`), `HttpStatus.SERVICE_UNAVAILABLE` | Spring Framework (org.springframework.http) | response body + chosen status code (503) | HealthController |
| `MediaType.APPLICATION_PROBLEM_JSON`, `HttpStatus.METHOD_NOT_ALLOWED`, `mvc.post()` | Spring Framework (http, test) | RFC 9457 error content type; 405; fake POST | HealthControllerTest (1c) |
| `DataAccessException`, `DataAccessResourceFailureException` | Spring Framework (org.springframework.dao) | unchecked, database-neutral DB errors; "can't reach the DB" | HealthController, its test |
| `DuplicateKeyException` | Spring Framework (org.springframework.dao) | unique-key violation (Postgres SQLSTATE 23505), a DataAccessException | StudyApplicationTest (1b) |
| `@Transactional` | Spring Framework (org.springframework.transaction) | in a test: run in a transaction, roll back at the end | StudyApplicationTest (1b) |
| `JdbcTemplate.update(sql, args...)`, `queryForObject(sql, Type.class, args...)`, `?` placeholders | Spring Framework + JDBC | INSERT/UPDATE with safely bound values (no SQL injection) | StudyApplicationTest (1b) |
| `@Repository`, `RowMapper<T>`, `jdbc.query(sql, mapper, args...)`, `queryForObject(sql, mapper, args...)` | Spring Framework (stereotype, jdbc.core) | DB bean; row -> object function; SELECT to List; exactly one row | UserRepository (1d-1) |
| `PasswordEncoder` (`encode`, `matches`), `BCryptPasswordEncoder(strength)` | Spring Security crypto (org.springframework.security.crypto) | hash a password (salted, slow on purpose; max 72 bytes); check a guess | PasswordConfig, SignupService (1d-2) |
| `@Configuration(proxyBeanMethods = false)`, `@Service` | Spring Framework (context.annotation, stereotype) | class of @Bean methods; business-rules bean | PasswordConfig, SignupService (1d-2) |
| `@ExtendWith(MockitoExtension.class)`, `@Mock`, `@BeforeEach` | JUnit + Mockito (org.mockito.junit.jupiter) | Mockito fills @Mock fields (strict stubs: unused stubbing fails); run before each test | SignupServiceTest (1d-2) |
| `willAnswer(call -> ...)`, `call.getArgument(i)`, `anyString()`, `eq(x)`, `then(mock).should().m(...)` | Mockito (BDDMockito, ArgumentMatchers) | answer from the real arguments; match arguments (all-or-nothing); verify a call | SignupServiceTest (1d-2) |
| `hasMessageContaining`, `hasCauseInstanceOf` | AssertJ | check an exception's message and cause | SignupServiceTest (1d-2) |
| `@NotBlank`, `@NotNull`, `@Email`, `@Size`, `@AssertTrue` on an `isX()` method, `@Valid` | Jakarta Bean Validation (jakarta.validation; engine Hibernate Validator via spring-boot-starter-validation) | field rules checked before the controller runs; failure = MethodArgumentNotValidException = 400; `@Email` checks format only | SignupRequest, AuthController (1d-3a) |
| `@RequestMapping`, `@PostMapping`, `@RequestBody`, `@ResponseStatus(HttpStatus.CREATED)` | Spring Framework (web.bind.annotation) | class path prefix; POST route; JSON body to parameter; fixed 201 status | AuthController (1d-3a) |
| `mvc.post().uri().contentType().content()`, `bodyJson().isStrictlyEqualTo`, `then(mock).shouldHaveNoInteractions()` | Spring test, Mockito | fake POST with body; exact JSON (no extra fields); mock never called | AuthControllerTest (1d-3a) |
| `@RestControllerAdvice`, `@ExceptionHandler(X.class)` | Spring Framework (web.bind.annotation) | app-wide exception-to-response handlers; controllers need no try/catch | AuthExceptionHandler (1d-3b) |
| `ProblemDetail` (`forStatusAndDetail`, `setTitle`, `setDetail`, `setProperty`), `HttpStatus.CONFLICT` | Spring Framework (http) | RFC 9457 body; extra members like `errors`; 409 | AuthExceptionHandler, ApiExceptionHandler (1d-3b) |
| `ResponseEntityExceptionHandler` (`handleMethodArgumentNotValid`, `handleExceptionInternal`), `MethodArgumentNotValidException` (`getBindingResult().getFieldErrors()`, `getBody()`), `FieldError` (`getField`, `getDefaultMessage`), `HttpHeaders`, `HttpStatusCode`, `WebRequest` | Spring Framework (web.servlet.mvc.method.annotation, web.bind, validation, http, web.context.request) | base handler for MVC errors (Boot's default backs off when one exists); the hook we override; the failed fields | ApiExceptionHandler (1d-3b) |
| `@Constraint(validatedBy)`, `Payload`, `groups`, `message` (spec-required names), `ConstraintValidator<A,T>` (`initialize`, `isValid`), `ConstraintValidatorContext`, `Validation.buildDefaultValidatorFactory()`, `ValidatorFactory`, `Validator.validate`, `ConstraintViolation` (`getPropertyPath`, `getMessage`), `{value}` in messages | Jakarta Bean Validation (jakarta.validation) | custom constraint = annotation + validator class; run validation without Spring | MaxUtf8Bytes, its test (1d-3c) |
| `@BeforeAll`, `@AfterAll`; `singleElement().satisfies(...)`, `hasSize`, `hasToString` | JUnit, AssertJ | once per class (static); one element then check it | MaxUtf8BytesTest (1d-3c) |
| `SecurityFilterChain`, `HttpSecurity` (`csrf`, `sessionManagement`, `authorizeHttpRequests`, `exceptionHandling`, `build`), `AbstractHttpConfigurer::disable`, `SessionCreationPolicy.STATELESS`, `requestMatchers(...).permitAll()`, `anyRequest().authenticated()`, `authenticationEntryPoint` | Spring Security (org.springframework.security; starter spring-boot-starter-security) | servlet filters before Spring MVC; our chain replaces Boot's lock-everything default; first matching rule wins; 401 = who are you (authentication), 403 = not allowed (authorization) | SecurityConfig (1e) |
| `spring-boot-starter-security-test` | Spring Boot (test) | without it, Boot 4 `@WebMvcTest` runs NO security filters (tests pass while the real app is locked) | pom.xml (1e) |
| `HttpServletRequest`/`HttpServletResponse` (`getRequestURI`, `setStatus`, `setHeader`, `setContentType`, `getOutputStream`) | Jakarta Servlet (jakarta.servlet.http; Tomcat implements it) | raw request/response under Spring MVC | SecurityConfig (1e) |
| `JsonMapper.writeValue(stream, object)` | Jackson 3 (tools.jackson.databind.json) | Boot's configured JSON mapper, used by hand in a filter | SecurityConfig (1e) |
| `HttpStatus.UNAUTHORIZED.value()`, `HttpHeaders.WWW_AUTHENTICATE` (`Bearer`, RFC 6750), `MediaType.APPLICATION_PROBLEM_JSON_VALUE`, `.hasHeader(name, value)` | Spring Framework (http, test) | 401 as int; header name; content type String; check a header | SecurityConfig, HealthControllerTest (1e) |
| `assertThat(optional).contains(x)` / `.isEmpty()` | AssertJ | check an Optional's content | UserRepositoryTest (1d-1) |
| Flyway (no import: runs at startup via spring-boot-starter-flyway) | Flyway (org.flywaydb) | apply db/migration/V*.sql in order, once each; history in flyway_schema_history | 1b |
| `@MockitoBean` | Spring Framework test (org.springframework.test.context.bean.override.mockito) | replace a bean with a Mockito mock in a test context | HealthControllerTest |
| `given(...).willReturn(...)` / `.willThrow(...)` | Mockito (org.mockito.BDDMockito) | script what a mock answers | HealthControllerTest |
| constructor injection (no annotation, one constructor) | Spring Framework (behaviour, no import) | Spring passes beans into the constructor by type | HealthController |
| `PostgreSQLContainer`, `DockerImageName` | Testcontainers (org.testcontainers) | throwaway DB in Docker; image names | TestcontainersConfiguration |
| no import in our code: Jackson 3, HikariCP, PostgreSQL driver, Tomcat, Logback, Ryuk, Mockito | (via starters) | JSON; pool; DB protocol; HTTP server; logs; container cleanup; mocks | 4a-4e |
| `@ConfigurationProperties("app.jwt")` on a record, `@EnableConfigurationProperties(X.class)`, `@Validated` | Spring Boot (context.properties), Spring Framework (validation.annotation) | bind YAML keys to a record bean; validate it at startup (bad config = app won't start) | JwtProperties, JwtConfig (1f-1) |
| `DataSize` (`toBytes`) | Spring Framework (util.unit) | "25MB" from YAML as a size | StorageProperties (1h) |
| `JwtEncoder`, `NimbusJwtEncoder.withSecretKey`, `JwtEncoderParameters.from`, `JwtClaimsSet.builder()` (`issuer`, `subject`, `issuedAt`, `expiresAt`), `JwsHeader.with(MacAlgorithm.HS256)` | Spring Security OAuth2 JOSE (org.springframework.security.oauth2.jwt / .jose.jws; Nimbus underneath) | build and sign a token | JwtConfig, TokenService (1f) |
| `JwtDecoder`, `NimbusJwtDecoder.withSecretKey(...).macAlgorithm(...)`, `JwtValidators.createDefaultWithIssuer`, `Jwt` (`getSubject`, `getClaimAsString`, `getTokenValue`), `JwtValidationException` | same | verify signature + alg, then exp/nbf (60 s skew) + iss; catch: `getIssuer()` wants a URL, use `getClaimAsString("iss")` | JwtConfig, tests (1f) |
| `oauth2ResourceServer(o -> o.jwt(Customizer.withDefaults()).authenticationEntryPoint(...))`, `InvalidBearerTokenException`, `AuthenticationException`, `@AuthenticationPrincipal` | Spring Security (config, oauth2.server.resource, core) | read `Authorization: Bearer`, decode with the JwtDecoder bean; "token sent but bad"; inject the Jwt into a controller | SecurityConfig, MeController (1f-3, 1g) |
| `ResponseStatusException(HttpStatus.NOT_FOUND)` | Spring Framework (web.server) | quick error response without our own exception class | MeController (1g) |
| `MultipartFile` (`isEmpty`, `getSize`, `getOriginalFilename`, `getInputStream`), `@RequestParam(name, required, defaultValue)`, `@PathVariable`, `ResponseEntity.accepted().location(uri)`, `HttpStatus.CONTENT_TOO_LARGE` / `UNSUPPORTED_MEDIA_TYPE`, `MaxUploadSizeExceededException` | Spring Framework (web.multipart, web.bind.annotation, http) | the uploaded part (streamed); query/form parameter; URL segment; 202 + Location; 413 / 415; Tomcat refused the body | DocumentController (1h) |
| `@Min`, `@Max` on a `@RequestParam` | Jakarta Bean Validation + Spring 6.1+ method validation | range check on a plain parameter; failure = 400 | DocumentController (1i) |
| `ApplicationEventPublisher.publishEvent` | Spring Framework (context) | announce an event to listeners (in-process, synchronous, same transaction) | DocumentService (1h) |
| `@Transactional(readOnly = true)` in main code, `@Component` | Spring Framework (transaction.annotation, stereotype) | one DB transaction per method, rolled back on unchecked exceptions; generic bean | DocumentService, LocalDiskStorage (1h) |
| `Mockito.spy(real)`, `then(spy).should().matches(...)` | Mockito | a real object whose calls are recorded | LoginServiceTest (1f-2) |
| `@RecordApplicationEvents`, `ApplicationEvents.stream(Type.class)` | Spring Framework test (test.context.event) | capture events published during a test | DocumentsIntegrationTest (1h) |
| `@AutoConfigureMockMvc`, `mvc.post().multipart().file(MockMultipartFile)`, `@TempDir` | Spring Boot test, Spring test, JUnit | MockMvc in a full-context test; fake multipart upload; a fresh temp folder per test | tests (1f-1h) |
| `@SpringBootTest(webEnvironment = RANDOM_PORT)`, `@LocalServerPort`, `RestClient` (`post().uri().contentType().body().retrieve().body()`) | Spring Boot test, Spring Framework (web.client) | real Tomcat on a free port; real HTTP client (signup and login) | UploadLimitOverHttpTest (1h) |
| `Socket` (`getOutputStream`, `getInputStream`, `setSoTimeout`), `InputStream.readAllBytes`, `StandardCharsets.US_ASCII` | java.net, java.io, java.nio.charset | raw TCP connection: write an HTTP request by hand, read the reply until the server closes | UploadLimitOverHttpTest (1h) |
| `ApplicationModules.of(...).verify()`, `@NamedInterface` (in `package-info.java`) | Spring Modulith (org.springframework.modulith; BOM 2.1.3, `spring-modulith-api` + `-starter-test`) | each root subpackage is a module; only root-package types are public unless published; no cycles | ModularityTest, common.validation (1j) |
| `ThreadPoolExecutor`, `ArrayBlockingQueue`, `RejectedExecutionException`, `FutureTask`, `TimeUnit`, `ReentrantLock`, `Supplier`, `Thread.ofPlatform()`, `Thread.startVirtualThread`; SAX `DefaultHandler`, `SAXException` | standard library (java.util.concurrent, java.util.function, java.lang, org.xml.sax) | worker pool with a bounded queue; a result to wait for; a lock with `tryLock`; cheap threads; XML as events | Ingestion, SSE (2c-2f) |
| `@EventListener`, `@TransactionalEventListener`, `TransactionTemplate`, `ContextClosedEvent` | Spring Framework (context.event, transaction) | listen now, or after the commit; a transaction around a block; the app is closing | IngestionQueue, Ingestor, NotificationListener (2e, 2f) |
| `@Scheduled`, `@EnableScheduling`; `@PostConstruct`, `@PreDestroy` | Spring Framework (scheduling); Jakarta (jakarta.annotation) | run repeatedly; after a bean is built, before it is destroyed | IngestionQueue (2e) |
| `SseEmitter` (`send`, `complete`, `onCompletion`, `onTimeout`, `event()`), `@RequestHeader` | Spring MVC | a response that stays open; read a header | NotificationStreams (2f) |
| `PDFParser`, `OOXMLParser`, `OfficeParser`, `TikaInputStream`, `Metadata`, `ParseContext` | Apache Tika (org.apache.tika) | text from PDF, PPTX, PPT as SAX events | TextExtractor (2c) |
| `PDDocument`, `XMLSlideShow`, `HSLFSlideShow` | Apache PDFBox, Apache POI | build sample files in tests | SampleFiles (2c) |
| `RestClientResponseException`, `ResourceAccessException`, `JdkClientHttpRequestFactory` | Spring Framework (web.client, http.client) | server answered 4xx/5xx; no answer at all; use the JDK HTTP client with timeouts | GeminiEmbedder (2d) |
| `await().atMost(...).until(...)` | Awaitility (org.awaitility) | wait in a test until something is true, without a fixed sleep | integration tests (2e, 2f) |
| `StringRedisTemplate`, `RedisScript`, `opsForValue()` | Spring Data Redis (org.springframework.data.redis; client library Lettuce) | talk to Redis; run a Lua script; get and set values | TokenBucket, AnswerCache (3d) |
| `GenericContainer` | Testcontainers | any Docker image as a throwaway container | TestcontainersConfiguration (3d) |
| `useState`, `useEffect`, `useRef`, `useCallback`, `createRoot`, `StrictMode` | React | a value the page depends on; code when a component appears; a box that survives renders; the same function between renders | frontend (3f) |
| `fetch`, `AbortController`, `ReadableStream`, `TextDecoder`, `sessionStorage`, `FormData` | browser | HTTP; cancel; data as it arrives; bytes to text; storage for one tab; form with a file | api.ts, sse.ts (3f) |
| `describe`, `it`, `expect` | Vitest | group, name and check frontend tests | sse.test.ts (3f) |
| `Validator`, `ConstraintViolation` | Jakarta Validation (jakarta.validation) | run the checks of a record by hand, outside a controller | ToolBox (4) |
| `JsonMapper.convertValue` | Jackson (tools.jackson) | a Map into a record | ToolBox, QuizMaker (4) |
| `NestedExceptionUtils` | Spring (org.springframework.core) | finds the innermost cause of an exception | GeminiClient (4) |
| `functionDeclarations`, `functionCall`, `functionResponse`, `thoughtSignature`, `toolConfig` | Gemini API | JSON fields of tool calling; the signature must go back unchanged | GeminiChat (4) |
| `@RabbitListener`, `RabbitTemplate`, `CorrelationData`, `QueueBuilder`, `FanoutExchange`, `AnonymousQueue`, `Binding`, `AmqpHeaders`, `JacksonJsonMessageConverter` | Spring AMQP (org.springframework.amqp) | receive; send; handle for a confirmation; describe queues and exchanges; headers; messages as JSON | ingestion, notification, MessagingConfig (5) |
| `GitProperties`, `BuildProperties`; `ObjectProvider` | Spring Boot (boot.info); Spring Framework | commit and build time from files in the jar; "this bean, if there is one" | HealthController (5) |
| `RabbitMQContainer` | Testcontainers | a throwaway RabbitMQ | TestcontainersConfiguration (5) |
| `constant-arrival-rate`, `scenarios`, `thresholds`, `handleSummary` | k6 | start requests on a fixed schedule; parts of a test; limits; own output | scripts/load/load.js (5) |
| `x-delayed-retry-*`, delivery limit, dead letter, quorum queue, fanout | RabbitMQ | pause before a repeat; how many; where hopeless messages go; queue on disk; copy to all | IngestionMessaging (5) |

## 4. Ours (names we chose; renameable unless noted)
| Kind | Names | Catch |
|---|---|---|
| packages | io.github.himanshu34562.study, .warmup, .common, .common.validation, .auth, .documents | root package must hold StudyApplication (scanning) |
| types | Chunk, TextChunker, EmbeddingProvider, FakeEmbedder, InMemoryVectorStore (Hit, Entry), AskNotes, StudyApplication, HealthController (Health), TestcontainersConfiguration, User, UserRepository, PasswordConfig, EmailTakenException, SignupService, SignupRequest, SignupResponse, AuthController, AuthExceptionHandler, ApiExceptionHandler (FieldProblem), MaxUtf8Bytes, MaxUtf8BytesValidator, Sample (test), SecurityConfig | test classes must end in Test (surefire) |
| methods | chunk, embed, embedOne, dimensions, modelName, addAll, search, size, cosine, findPassages, embedText, normalize, health, databaseIsUp, length, postgres, insert, findByEmail, passwordEncoder (also the bean name), signUp, setUp, isPasswordWithinBcryptLimit (must start with `is`), BCRYPT_MAX_BYTES, emailTaken, maxBytes, startValidator, closeValidator (isPasswordWithinBcryptLimit removed in 1d-3c), apiSecurity (bean name), writeUnauthorized; paths /auth, /auth/signup | record components define getter names; `postgres` is also the bean's name |
| types (1f-1j) | JwtProperties, JwtConfig, TokenService (AccessToken), LoginService, InvalidCredentialsException, LoginRequest, TokenResponse, MeController (MeResponse), StorageProperties, DocumentsConfig, DocumentType, DocumentStorage (StagedFile), LocalDiskStorage, Document, DocumentRepository, DocumentUploaded, DocumentExceptions (Empty/TooLarge/UnsupportedType/NotFound), DocumentService, DocumentController (DocumentResponse, DocumentPage), DocumentsExceptionHandler; tests JwtTestSupport, ModularityTest | `DocumentUploaded` is public: Phase 2 listens to it from another module |
| methods, paths (1f-1j) | jwtEncoder, jwtDecoder (bean names), signingKey, issue, login, bearer, me, findById, nextId, findByIdAndOwner, listByOwner, stage, commit, discard, resolve, readHead, detect, mimeType, upload, get, list, cleanFilename, ownerId; MAGIC_LENGTH, MAX_FILENAME_LENGTH, DOCUMENT_ROW; paths /auth/login, /me, /documents, /documents/{id}; part name `file`; query params limit, before | `file`, `limit`, `before` are API names clients use |
| JSON keys (1f-1i) | accessToken, tokenType, expiresIn; id, email, createdAt (/me); id, filename, contentType, sizeBytes, status, createdAt; items, nextBefore | record component names = API |
| config keys (ours) | app.jwt.secret/issuer/ttl, app.storage.dir/max-file-size; env JWT_SECRET, STORAGE_DIR | JWT_SECRET has no default on purpose |
| constants | DEFAULT_DIMENSIONS, CHUNK_SIZE, CHUNK_OVERLAP, TOP_K, ALPHABET, TOLERANCE, PGVECTOR, COLUMNS, USER_ROW | none |
| fields, parameters | jdbc, embedder, entries, chunks, ... | Spring injects by type, so `jdbc` is just our name |
| JSON keys | status, database; email, password (request); id, email (signup response); errors, field, message (validation problems) | come from record component names: renaming changes the API |
| types (Phase 2) | EmbeddingException, EmbeddingProperties, GeminiEmbedder, Retrier (Sleeper), AiConfig; PageText, PageCollector, TextExtractor, ChunkRepository, ChunkHit, ChunkSearch, Ingestor, IngestionQueue, IngestionProperties, IngestionConfig, IngestionException, DocumentProcessed; DocumentProcessing (Claimed); Notification, NotificationView, NotificationRepository, NotificationListener, NotificationStreams, NotificationController | `Chunk` and `TextChunker` are now in `ingestion`, the embedders in `common.ai` |
| API and config (Phase 2) | paths /documents/{id}/retry, /notifications, /notifications/stream; JSON failureReason, type, documentId, message; app.ingestion.*, app.embedding.*, app.notification.heartbeat; env GEMINI_API_KEY, EMBEDDING_PROVIDER | `Last-Event-ID`, `id:`, `event:`, `data:` come from the SSE standard |
| types (Phase 3) | ChatProvider (Role, Message, ChatResult), GeminiChat, FallbackChat, FakeChat, GeminiClient, AiException (was EmbeddingException); RateLimit, TokenBucket, UserLimit; Passage, SearchController, Sha256; ChatService, RagPrompt, Answer, Citation, AnswerCache, ConversationRepository, ChatController | `RagPrompt.VERSION` must go up when the prompt changes |
| API and config (Phase 3) | /chat, /conversations, /search; question, answer, citations, number, page, snippet; app.chat.*, app.gemini.*, app.limits.*; env CHAT_PROVIDER, REDIS_HOST | `Retry-After` is a standard HTTP header |
| types (Phase 4) | ToolSpec, ToolCall, ToolResult, ToolUse; AgentTool, AgentRun, ToolBox, AgentService, AgentPrompt, QuizMaker, Summarizer, DocumentTools, RevisionTools, Schema; Conversations, Citations; DocumentText | tool names and descriptions are prompt text: changing them changes behaviour |
| API and config (Phase 4) | /agent, /quizzes, /revision-items; request, steps, quizId, answers, right, correct, done; app.agent.max-steps, max-tool-calls, max-time | |
| types (Phase 5) | IngestDocument, IngestionMessaging, IngestionRelay, IngestionListener, NotificationBroadcast, MessagingConfig | queue names documents.ingest, documents.ingest.dead and exchange notifications are stored in RabbitMQ: renaming leaves the old ones behind |
| API and config (Phase 5) | commit, builtAt (/health); app.ingestion.consume, max-redeliveries, retry-delay, lost-after; app.embedding.fake-delay; env RABBITMQ_HOST, RABBITMQ_USER, RABBITMQ_PASSWORD, INGESTION_CONSUME | retry-delay and max-redeliveries can't be changed on an existing queue |

## 5. Non-Java files
| File | From the format | From the tool that reads it | Ours |
|---|---|---|---|
| pom.xml (XML, Maven) | project, modelVersion, groupId, artifactId, version, packaging, parent, relativePath, properties, dependencies, dependency, dependencyManagement, scope, type, build, plugins, executions, execution, goals, goal, configuration | property names java.version (Boot parent), maven.compiler.release, project.build.sourceEncoding; -SNAPSHOT; phases compile/test/package/verify; goals repackage, dependency:tree; plugins maven-dependency-plugin (goal `properties`: sets `${group:artifact:type}` = jar path, e.g. `${org.mockito:mockito-core:jar}`) and maven-surefire-plugin (`argLine`: options for the forked test JVM); JVM options inside argLine: -javaagent: (load an agent at startup), -Xshare:off (no class-data-sharing cache) | io.github.himanshu34562, study-backend, 0.1.0 |
| compose.yaml (YAML, Docker Compose) | YAML lists and maps | name, services, image, environment, ports, volumes, command, mem_limit, healthcheck, CMD-SHELL, `${VAR:-default}`; POSTGRES_DB/USER/PASSWORD and /var/lib/postgresql from the postgres image; shared_buffers, pg_isready from Postgres | study-assistant, postgres (service), pgdata, study, study-dev-only |
| application.yml (YAML, Spring Boot) | YAML nesting = dotted keys | spring.application.name, spring.datasource.url/username/password, spring.datasource.hikari.* (to HikariCP), spring.mvc.problemdetails.enabled (errors as RFC 9457 `application/problem+json`: type, title, status, detail, instance), `${VAR:default}`; catch: indentation decides the parent key, and a misplaced key is silently ignored; jdbc:postgresql:// URL (driver) | study-backend, the values |
| SQL | SELECT, `SELECT 1` (cheapest "are you there?" query), CREATE EXTENSION IF NOT EXISTS, `::` cast | `vector` type, `<=>` cosine distance (pgvector); CREATE TABLE, PRIMARY KEY, NOT NULL, DEFAULT, CREATE UNIQUE INDEX ... ON (expression index), RETURNING, `--` comments; types uuid, text, timestamptz; functions uuidv7(), now(), lower() (Postgres); file name `V<n>__<desc>.sql`, folder db/migration, table flyway_schema_history, checksum (Flyway) | users, id, email, password_hash, created_at, users_email_lower_key |
| commands | none | mvn verify (Maven); java -cp/-jar/-Xmx256m (JVM); jshell, javap (JDK); docker compose up -d --wait/ps/exec/stop/start/down, docker stats (Docker); psql (Postgres); curl -i | none |
| ci.yml (YAML, GitHub Actions) | YAML | name, on (push, branches, pull_request), concurrency (group, cancel-in-progress), permissions (contents: read), jobs, runs-on, timeout-minutes, defaults.run.working-directory, steps, uses, with, run, if: failure(), `${{ github.ref }}`; actions/checkout@v7, actions/setup-java@v6 (distribution, java-version, cache: maven), actions/upload-artifact@v7 (name, path, retention-days); `mvn -B` (batch mode) | CI, verify, surefire-reports |
| application.yml, SQL (1f-1i) | YAML | spring.servlet.multipart.max-file-size / max-request-size (Boot -> Tomcat), `25MB`/`60m` formats; SQL REFERENCES ... ON DELETE CASCADE, CHECK, UNIQUE, CREATE INDEX ... (col, col DESC), `SELECT uuidv7()`, `WHERE id < ? ORDER BY id DESC LIMIT ?` (keyset) | documents table and its columns, documents_owner_id_id_idx |
| SQL (Phase 2) | ALTER TABLE ... ADD COLUMN, ON CONFLICT ... DO UPDATE SET, UPDATE ... RETURNING, = ANY (array) | `vector(768)`, `USING hnsw`, `vector_cosine_ops`, `hnsw.iterative_scan` (pgvector); SET LOCAL, partial index `WHERE ...` (Postgres) | tables chunks, notifications and their columns and indexes |
| token-bucket.lua (Lua, run by Redis) | local, if/then/else/end, function | KEYS, ARGV, redis.call; commands TIME, HMGET, HSET, PEXPIRE (Redis) | tokens, at, rate, burst |
| package.json, tsconfig.json, vite.config.ts | JSON, TypeScript | scripts, dependencies, devDependencies (npm); compilerOptions (tsc); plugins, server.proxy (Vite) | study-frontend, BACKEND_URL |
