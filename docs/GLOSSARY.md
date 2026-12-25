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

## 3. Third-party libraries (the import prefix tells you which)
| Term | Library (prefix) | Job | First seen |
|---|---|---|---|
| `@Test`, `assertEquals`, `assertTrue`, `assertFalse`, `assertThrows`, `assertArrayEquals` | JUnit 6 (org.junit.jupiter) | mark tests; check results | SmokeTest |
| `assertThat(...)` | AssertJ (org.assertj) | readable chained assertions | HealthControllerTest |
| `SpringApplication.run`, `@SpringBootApplication` | Spring Boot (org.springframework.boot) | start the app; config + scan + auto-config | StudyApplication |
| `@SpringBootTest`, `@WebMvcTest`, `@TestConfiguration`, `@ServiceConnection` | Spring Boot test | full-context test; web slice; test-only beans; point app at a container | tests |
| `@RestController`, `@GetMapping` | Spring Framework (org.springframework.web) | controller bean; route GET path | HealthController |
| `@Autowired`, `ApplicationContext`, `@Bean`, `@Import` | Spring Framework (beans, context) | inject; bean container; define bean; add config | tests |
| `JdbcTemplate` (`execute`, `queryForObject`) | Spring Framework (org.springframework.jdbc) | run SQL | StudyApplicationTest |
| `MockMvcTester`, `HttpStatus`, `MediaType` | Spring Framework (test, http) | fake HTTP requests; status and content types | HealthControllerTest |
| `ResponseEntity` (`ok`, `status(...).body(...)`, `getBody`), `HttpStatus.SERVICE_UNAVAILABLE` | Spring Framework (org.springframework.http) | response body + chosen status code (503) | HealthController |
| `DataAccessException`, `DataAccessResourceFailureException` | Spring Framework (org.springframework.dao) | unchecked, database-neutral DB errors; "can't reach the DB" | HealthController, its test |
| `@MockitoBean` | Spring Framework test (org.springframework.test.context.bean.override.mockito) | replace a bean with a Mockito mock in a test context | HealthControllerTest |
| `given(...).willReturn(...)` / `.willThrow(...)` | Mockito (org.mockito.BDDMockito) | script what a mock answers | HealthControllerTest |
| constructor injection (no annotation, one constructor) | Spring Framework (behaviour, no import) | Spring passes beans into the constructor by type | HealthController |
| `PostgreSQLContainer`, `DockerImageName` | Testcontainers (org.testcontainers) | throwaway DB in Docker; image names | TestcontainersConfiguration |
| no import in our code: Jackson 3, HikariCP, PostgreSQL driver, Tomcat, Logback, Ryuk, Mockito | (via starters) | JSON; pool; DB protocol; HTTP server; logs; container cleanup; mocks | 4a-4e |

## 4. Ours (names we chose; renameable unless noted)
| Kind | Names | Catch |
|---|---|---|
| packages | io.github.himanshu34562.study, .warmup, .common | root package must hold StudyApplication (scanning) |
| types | Chunk, TextChunker, EmbeddingProvider, FakeEmbedder, InMemoryVectorStore (Hit, Entry), AskNotes, StudyApplication, HealthController (Health), TestcontainersConfiguration | test classes must end in Test (surefire) |
| methods | chunk, embed, embedOne, dimensions, modelName, addAll, search, size, cosine, findPassages, embedText, normalize, health, databaseIsUp, length, postgres | record components define getter names; `postgres` is also the bean's name |
| constants | DEFAULT_DIMENSIONS, CHUNK_SIZE, CHUNK_OVERLAP, TOP_K, ALPHABET, TOLERANCE, PGVECTOR | none |
| fields, parameters | jdbc, embedder, entries, chunks, ... | Spring injects by type, so `jdbc` is just our name |
| JSON keys | status, database | come from record component names: renaming changes the API |

## 5. Non-Java files
| File | From the format | From the tool that reads it | Ours |
|---|---|---|---|
| pom.xml (XML, Maven) | project, modelVersion, groupId, artifactId, version, packaging, parent, relativePath, properties, dependencies, dependency, dependencyManagement, scope, type, build, plugins, executions, execution, goals, goal, configuration | property names java.version (Boot parent), maven.compiler.release, project.build.sourceEncoding; -SNAPSHOT; phases compile/test/package/verify; goals repackage, dependency:tree; plugins maven-dependency-plugin (goal `properties`: sets `${group:artifact:type}` = jar path, e.g. `${org.mockito:mockito-core:jar}`) and maven-surefire-plugin (`argLine`: options for the forked test JVM); JVM options inside argLine: -javaagent: (load an agent at startup), -Xshare:off (no class-data-sharing cache) | io.github.himanshu34562, study-backend, 0.1.0 |
| compose.yaml (YAML, Docker Compose) | YAML lists and maps | name, services, image, environment, ports, volumes, command, mem_limit, healthcheck, CMD-SHELL, `${VAR:-default}`; POSTGRES_DB/USER/PASSWORD and /var/lib/postgresql from the postgres image; shared_buffers, pg_isready from Postgres | study-assistant, postgres (service), pgdata, study, study-dev-only |
| application.yml (YAML, Spring Boot) | YAML nesting = dotted keys | spring.application.name, spring.datasource.url/username/password, spring.datasource.hikari.* (to HikariCP), `${VAR:default}`; jdbc:postgresql:// URL (driver) | study-backend, the values |
| SQL | SELECT, `SELECT 1` (cheapest "are you there?" query), CREATE EXTENSION IF NOT EXISTS, `::` cast | `vector` type, `<=>` cosine distance (pgvector) | none yet |
| commands | none | mvn verify (Maven); java -cp/-jar/-Xmx256m (JVM); jshell, javap (JDK); docker compose up -d --wait/ps/exec/stop/start/down, docker stats (Docker); psql (Postgres); curl -i | none |
