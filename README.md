# Gym Management API

A Spring Boot REST backend for a gym. It manages **trainees**, **trainers**, **training types** and **trainings**. Features include JWT login, validation, server-side pagination and sorting, and profile photo upload.

**Stack:** Java 17 · Spring Boot 3.4 · Spring Data JPA (Hibernate) · Spring Security + JWT · H2 (default) or PostgreSQL · Swagger UI

## Run it

You need JDK 17+ and Maven. No database setup is needed: the default profile uses an in-memory H2 database and loads demo data on startup.

```bash
mvn spring-boot:run
```

| What | URL |
|---|---|
| Swagger UI (try every endpoint; log in, then paste the token into **Authorize**) | http://localhost:8080/swagger-ui.html |
| H2 console (off by default; start with `H2_CONSOLE_ENABLED=true` for local debugging. JDBC URL `jdbc:h2:mem:gym`, user `sa`) | http://localhost:8080/h2-console |

**Demo login:** every demo user has the password `password123`, for example `Liam.Anderson` (trainee) or `Emma.Davis` (trainer). The administrator is `Gym.Admin` (same password): only admins may change training types or read `/actuator/metrics`.

Run the tests (82 tests: HTTP integration, edge cases, repository and unit tests):

```bash
mvn test
```

### PostgreSQL instead of H2

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=dev
```

The `dev` profile reads `DB_URL` (default `jdbc:postgresql://localhost:5432/gym`), `DB_USERNAME` and `DB_PASSWORD`. Set `JWT_SECRET` (at least 32 characters) so login tokens survive a restart. If it is not set, a random secret is generated at startup. Optionally set `UPLOAD_DIR` (default `./uploads`).

## Data model

```
 User 1───1 Trainee  *───*  Trainer *───1 TrainingType
               1               1              1
               │               │              │
               *               *              *
               └──────── Training ────────────┘
```

| Entity | Relationships |
|---|---|
| `User` | Login account: username, BCrypt password, active flag, `photoPath` |
| `Trainee` | `@OneToOne` User · **`@ManyToMany` Trainer** (owning side, join table `trainer_trainee`) |
| `Trainer` | `@OneToOne` User · **`@ManyToOne` TrainingType** (specialization) · `@ManyToMany(mappedBy)` Trainee |
| `Training` | **`@ManyToOne`** Trainee, Trainer, TrainingType |
| `TrainingType` | Lookup table (Yoga, Cardio, ...) |

## Project structure

```
src/main/java/com/muro_akhaladze/gym_task
├── controller/     @RestController  – HTTP layer only (Trainee, Trainer, Training, TrainingType, User, Auth)
├── service/        @Service         – business logic (incl. login in AuthService), @Transactional
├── repository/     @Repository      – Spring Data JpaRepository interfaces
├── entity/         @Entity          – JPA model
├── dto/                             – request (validated) / response objects
├── config/         @Configuration   – Security, Web (paging JSON format)
├── security/      @Service / @Component – JWT filter/service, user details, login lockout, access guard
├── exceptions/    @RestControllerAdvice – consistent JSON errors
├── monitoring/    @Component       – Actuator health indicators and metrics
├── logging/       @Component       – request logging, transaction id
└── data/          @Component       – demo-data loader (data.json), uses services only
```

## Main endpoints

All endpoints are under `/api/v1`. **Public** means no authentication is needed; everything else needs either HTTP Basic (`Authorization: Basic base64(username:password)`, e.g. `curl -u Liam.Anderson:password123`) or `Authorization: Bearer <token>`.

| Method | Path | Notes |
|---|---|---|
| POST | `/trainees`, `/trainers` | **Public.** Register; returns the generated username and password |
| POST | `/auth/login` | **Public.** Returns a JWT |
| GET | `/auth/me` | The logged-in user (username, name, TRAINEE/TRAINER, roles) |
| POST | `/auth/logout` | Revokes every JWT issued to the caller so far; answers 200 JSON (401 without valid credentials) |
| PUT | `/auth/change-password` | Answers `{"message": ...}` |
| GET | `/trainers?specialization=&page=0&size=10&sort=lastName,asc` | **Pagination and sorting** (`Pageable`). Sort keys: `firstName`, `lastName`, `username`, `specialization` |
| GET | `/trainees/{username}/trainings?fromDate=&toDate=&trainerName=&trainingTypeName=&page=0&size=10&sort=trainingDate,desc` | Filters + `Pageable`. Sort keys: `trainingDate`, `trainingName`, `trainingDuration`, `trainingType` |
| GET | `/trainers/{username}/trainings?...` | Same, for a trainer |
| GET / PUT / DELETE | `/trainees/{username}` | Profile; delete cascades to trainings, links and photo |
| GET / PUT / DELETE | `/trainers/{username}` | Profile; delete cascades to trainings, links and photo |
| PATCH | `/trainees/{username}`, `/trainers/{username}` | Activate or deactivate (204). Inactive users can still log in, so they can reactivate |
| PUT | `/trainees/{username}/trainers` | **Many-to-many:** set the trainee's trainers |
| GET | `/trainees/{username}/unassigned-trainers` | |
| GET | `/trainings?page=&size=&sort=` | My trainings (as trainee or trainer), paged |
| POST | `/trainings` | Add a training (caller must be the trainee or trainer, both active; also links them) |
| GET / PUT / DELETE | `/trainings/{id}` | Only the trainee or trainer of that training; PUT changes name, date and duration |
| GET | `/training-types`, `/training-types/{id}` | **Public** |
| POST / PUT / DELETE | `/training-types`, `/training-types/{id}` | **Admin only** (`ROLE_ADMIN`). Create / rename / delete. Duplicate name or type still in use returns 409 |
| POST | `/users/{username}/photo` | **Photo upload** as JSON `{"fileName","contentType","contentBase64"}`. JPEG/PNG/WEBP/GIF only, checked by the file's first bytes, max 5 MB. Saved on disk, file name stored in the DB |
| GET | `/users/{username}/photo` | The photo as JSON with `contentBase64` (any logged-in user) |
| DELETE | `/users/{username}/photo` | |

A user can only read or change their own profile: an unknown username returns 404, someone else's returns 403. All errors share one JSON shape: `{"timestamp", "status", "error", "message", "path", "fieldErrors"?}`. After 3 wrong passwords (via `/auth/login` or HTTP Basic), that username is blocked for 5 minutes from that IP address only (429).

### Quick curl tour

```bash
# log in
TOKEN=$(curl -s -H "Content-Type: application/json" \
  -d '{"username":"Liam.Anderson","password":"password123"}' \
  http://localhost:8080/api/v1/auth/login | sed -E 's/.*"token":"([^"]+)".*/\1/')

# page 2 of trainers, 3 per page, sorted by last name descending
curl -H "Authorization: Bearer $TOKEN" \
  "http://localhost:8080/api/v1/trainers?page=1&size=3&sort=lastName,desc"

# upload a profile photo (base64 in JSON)
curl -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d "{\"fileName\":\"me.png\",\"contentType\":\"image/png\",\"contentBase64\":\"$(base64 -w0 photo.png)\"}" \
  http://localhost:8080/api/v1/users/Liam.Anderson/photo

# assign trainers (many-to-many)
curl -X PUT -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"trainerUsernames":["Emma.Davis","Oliver.Martinez"]}' \
  http://localhost:8080/api/v1/trainees/Liam.Anderson/trainers
```

## Assignment requirements: where to find them

| Requirement | Where |
|---|---|
| Layered packages | `controller`, `service`, `repository`, `entity` (+ `dto`, `config`) |
| Stereotype annotations | Every Spring bean class has one: `@RestController`, `@Service`, `@Repository`, `@Configuration`, `@Component`, `@RestControllerAdvice` (entities have `@Entity`; DTOs are plain data classes) |
| Constructor injection, no field `@Autowired` | All beans use constructors (explicit, or Lombok `@RequiredArgsConstructor`). There is no `@Autowired` anywhere, not even in tests (they use `@TestConstructor`) |
| ≥ 3 entities | `User`, `Trainee`, `Trainer`, `Training`, `TrainingType` |
| ≥ 2 relationship types | `@OneToOne`, `@ManyToOne`, `@ManyToMany` (`Trainee.trainers` ↔ `Trainer.trainees`) |
| Repositories extend Spring Data | All five extend `JpaRepository` |
| ≥ 2 method-name queries | `TrainerRepo.findBySpecializationTrainingTypeNameIgnoreCaseAndUserIsActiveTrue`, `findByUserIsActiveTrue`, `findByUserUserNameIn`, `findByUserUserName`; `TraineeRepo.findByUserUserName`; `TrainingTypeRepo.findByTrainingTypeNameIgnoreCase`; `UserRepo.existsByUserName` |
| ≥ 2 custom `@Query` | `TrainingRepo.findTraineeTrainings` / `findTrainerTrainings` (filters + paging), `deleteAllByTrainee` (`@Modifying`); `TrainerRepo.findTrainersNotAssignedToTrainee` (sub-select), `findByTraineeUsername`; `TraineeRepo.findByTrainerUsername` |
| `@Transactional` on data changes | Every create/update/delete in `TraineeService`, `TrainerService`, `TrainingService`, `TrainingTypeService`, `UserService` (reads use `readOnly = true`) |
| `@GetMapping` / `@PostMapping` / `@PutMapping` / `@DeleteMapping` | `TraineeController`, `TrainerController`, `UserController` |
| `@PathVariable` | `/{username}` on every profile endpoint |
| `@RequestParam` | `TrainerController.listTrainers` (`specialization` filter) |
| `@RequestBody` / `@ModelAttribute` | JSON bodies everywhere; `@ModelAttribute` for the trainings filter objects |
| JSR-303 validation + `@Valid` | `dto/**/*Request` (`@NotBlank`, `@NotNull`, `@Size`, `@Past`, `@Positive`, `@Max`, `@AssertTrue`); every `@RequestBody` and `@ModelAttribute` is `@Valid` |
| File upload | `UserController.uploadPhoto` → `FileStorageService` saves the file to `uploads/`, and the file name is stored in `users.photo_path`. (Originally `MultipartFile`; for Assignment 1 the photo now travels as base64 inside JSON, because the API must be JSON-only.) |
| Pagination and sorting (`Pageable`, `Sort`) | All three list endpoints take a `Pageable` (`@PageableDefault`); the services rebuild it with `PageRequest.of(page, size, Sort)` after mapping sort keys to entity paths. Sort keys are checked against an allowed list in both places (unknown keys return 400) |

## Assignment 1: secure, documented REST service

Tests for every point below: `src/test/java/.../AssignmentRequirementsTest.java`.

### 1. REST API (JSON, CRUD)

| Requirement | Where |
|---|---|
| `@RestController` for the domain models | `TraineeController`, `TrainerController`, `TrainingController`, `TrainingTypeController` (+ `AuthController`, `UserController`) |
| CRUD: GET / POST / PUT / DELETE | Trainee and Trainer: `POST /trainees`, `GET/PUT/DELETE /trainees/{username}` (same for trainers). Training: `GET /trainings`, `POST /trainings`, `GET/PUT/DELETE /trainings/{id}`. Training type: `GET/POST /training-types`, `GET/PUT/DELETE /training-types/{id}` |
| Correct status codes | 201 on create, 200 on read/update, 204 on delete and PATCH |
| JSON as the only format | Every controller declares `produces = application/json` and JSON bodies declare `consumes = application/json`. Other request types get 415, other `Accept` types get 406, both as JSON. That includes profile photos, which are sent and returned as base64 inside JSON. There is no multipart, binary or HTML endpoint |

Design notes: there is no "list all trainees" endpoint on purpose (one trainee should not see other trainees' personal data). `User` is the shared login record behind a trainee or trainer and is managed through those resources (`/auth/me` shows it).

### 2. Spring Security (`config/SecurityConfig.java`)

| Requirement | How |
|---|---|
| Own `SecurityConfig` instead of the defaults | `@Configuration @EnableWebSecurity` with a `SecurityFilterChain` bean. Spring Boot's form login and generated password are gone |
| Protected vs public endpoints | Public: sign-up (`POST /trainees`, `POST /trainers`, which can't require a login), `POST /auth/login`, `GET /training-types/**`, Swagger UI (`/swagger-ui/**`, `/v3/api-docs/**`). **Everything else** needs a login (`anyRequest().authenticated()`): every PUT, PATCH and DELETE, every other POST, profiles, `/auth/me`. **Role-based:** training-type changes and actuator endpoints other than `/actuator/health` need `ROLE_ADMIN` (user `Gym.Admin`); everyone else has `ROLE_USER` |
| REST-friendly authentication, no login form | **HTTP Basic** (`http.httpBasic(...)`, the same as `Customizer.withDefaults()` but with JSON 401s) and an optional **JWT** (`POST /auth/login`, then `Authorization: Bearer ...`). `SessionCreationPolicy.STATELESS`, no `formLogin` |
| Logout | `.logout(...)` at `POST /api/v1/auth/logout` (POST only). The API is stateless, so there is no session to end. Instead `TokenRevokingLogoutHandler` revokes every JWT issued to the caller (password changes do the same), and the response is 200 JSON (401 without valid credentials) instead of the default redirect to a login page |
| CSRF disabled | `.csrf(AbstractHttpConfigurer::disable)`, the same as `csrf.disable()` |
| `UserDetailsService` backed by the database | `security/CustomUserDetailsService` loads the user via `UserRepo` (table `users`); `entity/User implements UserDetails`. A `DaoAuthenticationProvider` with this service checks every Basic login and `/auth/login` |
| `BCryptPasswordEncoder` | `SecurityConfig.passwordEncoder()`. Passwords are hashed on registration, on password change and for the demo data; only the hash is stored |
| H2 console | Off by default and never public, so the database cannot be reached around the API |
| Extras | Brute-force lockout for both login methods (`BasicAuthLockoutFilter`, `LoginAttemptService`). Users may only access their own data (`AccessGuard`, training participants). 401/403 are JSON |

### 3. Centralized exception handling

`exceptions/GlobalExceptionHandler` (`@RestControllerAdvice`) turns every exception into one JSON shape (`dto/error/ErrorResponse`), always sent as `application/json` whatever the `Accept` header:

```json
{"timestamp":"2026-12-20T22:45:50+04:00","status":404,"error":"NOT_FOUND",
 "message":"Training 99999 not found","path":"/api/v1/trainings/99999"}
```

| Situation | Status |
|---|---|
| Non-existent id or username (training, training type, trainee, trainer, photo) | 404 |
| Validation errors (`@Valid`), with a message per field in `fieldErrors` | 400 |
| Malformed JSON, wrong field type (the field is named), bad path or query parameter | 400 |
| Not logged in / wrong password; someone else's resource | 401 / 403 (written by `SecurityConfig` in the same shape) |
| Duplicate, resource in use, inactive participant | 409 |
| Wrong HTTP method / unsupported Content-Type / non-JSON Accept / file too large / too many logins | 405 / 415 / 406 / 413 / 429 |
| Anything unexpected | 500 with a generic message (details only in the log) |

`exceptions/JsonErrorController` replaces Spring Boot's whitelabel `/error` page, so even errors outside controllers (servlet filters, unknown static paths) are JSON.

### 4. Swagger / OpenAPI

* `springdoc-openapi-starter-webmvc-ui`; UI at **http://localhost:8080/swagger-ui.html** (public).
* **Authorize** offers `basicAuth` (username and password) and `bearerAuth` (JWT), so every protected endpoint can be tried in the UI. Public endpoints have no padlock (`@SecurityRequirements`).
* Every controller has a `@Tag` and every method an `@Operation`. Success codes are documented (201/204 via `@ResponseStatus`). `config/OpenApiConfig` adds the error responses each operation can return (400/401/403/404/409) with the `ErrorResponse` schema. Paged endpoints return `PagedModel<T>`, so their items are documented too.

Examples (HTTP Basic):

```bash
curl -u Liam.Anderson:password123 http://localhost:8080/api/v1/auth/me                  # 200
curl http://localhost:8080/api/v1/auth/me                                                # 401 JSON
curl -u Liam.Anderson:password123 http://localhost:8080/api/v1/trainings/99999           # 404 JSON
curl -u Liam.Anderson:password123 -X POST -H "Content-Type: application/json" \
     -d '{"name":""}' http://localhost:8080/api/v1/training-types                        # 400 JSON with fieldErrors
curl -u Liam.Anderson:password123 -X POST http://localhost:8080/api/v1/auth/logout       # 200 JSON
```

## Assignment 2: logging and localization (i18n)

Tests: `LoggingTest` (log files, safe content, no forged lines, token rejections) and `LocalizationTest` (Georgian, English, German, fallback, every constraint has a key).

### Logging

Spring Boot's built-in logging (Logback), configured in `src/main/resources/logback-spring.xml`. The `-spring` name lets the file use Spring profiles and properties from `application.properties`.

| Appender | File | What | Rolling |
|---|---|---|---|
| `CONSOLE` / `PLAIN_CONSOLE` | stdout | everything at the profile's level (coloured in development, plain in prod) | - |
| `FILE` | `logs/gym-management.log` | everything at the profile's level | daily and at 10 MB, gzipped to `logs/archive/`, 30 days, 1 GB cap |
| `ERROR_FILE` | `logs/gym-management-error.log` | **WARN and ERROR only** (separate error log): server errors with stack traces, security warnings | same |
| `SECURITY_FILE` | `logs/gym-management-security.log` | audit trail of the `SECURITY_AUDIT` logger | same |

Pattern: `2026-12-24 14:37:23.425 WARN [thread] [tx=<transaction id>] [user=<username>] logger - message`.
- The transaction id comes from the `X-Transaction-Id` request header (or a new UUID) and is echoed in the response.
- The username is set right after authentication, inside the security chain.
- Both travel through the MDC (`logging/RequestLoggingFilter`, `logging/UserMdcFilter`), so they also appear on lines written for requests rejected with 401/403/405/429.

Settings in `application.properties`:
- `logging.file.path` (env `LOG_PATH`)
- `app.logging.max-file-size`, `app.logging.max-history`, `app.logging.total-size-cap`
- `logging.level.*` overrides still work, e.g. `--logging.level.org.springframework.web=DEBUG`
- The file names come from `spring.application.name` and the patterns live in the XML, so `logging.file.name` and `logging.pattern.*` are not used.

**Profiles.** Logging distinguishes `prod` from everything else.

| Profile | Application level | Frameworks | Notes |
|---|---|---|---|
| development: any profile except `prod` (the default `h2`, and `dev` = PostgreSQL) | DEBUG | INFO | coloured console; read operations log at DEBUG too |
| `prod` (`application-prod.properties`) | INFO | WARN | plain console, logs in `LOG_PATH` (default `/var/log/gym-management`, i.e. `C:\var\log\...` on Windows), 60 days, 5 GB, no demo data |

```bash
java -jar target/gym-management-1.0-SNAPSHOT.jar --spring.profiles.active=dev,prod                          # PostgreSQL + prod logging
java -jar target/gym-management-1.0-SNAPSHOT.jar --spring.profiles.active=h2,prod --app.seed.enabled=true   # quick prod-logging demo with demo users
```

**What is logged**

* **Requests:** one line per `/api` request with method, path, status and duration, written by a servlet filter. Rejected requests (401, 403, 405, 429) get one too.
* **CRUD:** create, update and delete of trainees, trainers, trainings, training types and photos at INFO; reads at DEBUG.
* **Security** (`logging/SecurityAudit`, own file):
  - logins and lockouts (JWT and HTTP Basic): `LOGIN_SUCCESS`, `LOGIN_FAILURE`, `ACCOUNT_LOCKED` (when the lock starts), `LOGIN_BLOCKED`
  - rejected requests: `UNAUTHENTICATED`, `ACCESS_DENIED`, `TOKEN_REJECTED` (reason `expired`, `invalid_signature`, `malformed`, `revoked` or `user_deleted`), `REQUEST_REJECTED` (firewall)
  - logout and passwords: `LOGOUT`, `LOGOUT_REJECTED`, `TOKENS_REVOKED`, `PASSWORD_CHANGED`, `PASSWORD_CHANGE_FAILURE`
  - account lifecycle: `USER_REGISTERED`, `USER_DELETED`, `USER_ACTIVATED`, `USER_DEACTIVATED`, `ADMIN_CREATED`
  - each line carries the user and IP, and the path where it applies
* **Exceptions** (`GlobalExceptionHandler`):
  - client mistakes (4xx) at INFO with status, error code, path and message key or field names
  - server errors (5xx, including storage failures) at ERROR with the stack trace of the original cause, so they land in the error log

**Kept out of the logs:**
- passwords, BCrypt hashes, JWTs, `Authorization` headers
- request bodies, rejected field values, photo contents; regular entries name stored files only, not absolute server paths

**Log forging is blocked twice:**
- Every pattern runs the message through `%replace`, so CR, LF, NEL, U+2028/2029 and ESC become `_`.
- Names, addresses, training and file names that contain control characters (any Unicode control character, line or paragraph separator) are rejected by validation.

`LoggingTest` checks all of this. On a Windows console, run `chcp 65001` to see Georgian text correctly; the files are always UTF-8.

### Localization (i18n)

| Piece | Where |
|---|---|
| `MessageSource` | Spring Boot's, `spring.messages.basename=messages`, UTF-8, `fallback-to-system-locale=false` |
| Georgian (**primary**, `ka`) | `messages_ka.properties`. The default when the client asks for nothing |
| Fallback | `messages.properties`: the same Georgian entries, used for unsupported languages and for any key a language file lacks |
| English (`en`) | `messages_en.properties` |
| German (`de`) | `messages_de.properties` |
| Locale resolution | `i18n/ApiLocaleResolver` (stateless, `app.i18n.supported-locales=ka,en,de`): `?lang=en`, then `Accept-Language` (q-values honoured), else Georgian. That includes unsupported languages and malformed headers; the JVM's own locale is never used. Every response states its language in `Content-Language` |
| Validation messages | DTO and entity annotations use keys (`@NotBlank(message = "{validation.firstName.required}")`), resolved by a `LocalValidatorFactoryBean` wired to the `MessageSource` (`config/I18nConfig`). The standard `jakarta.validation.constraints.*.message` defaults are localized too, so Hibernate's built-in English never leaks |
| Error responses | Services throw `ApiException(code, status, messageKey, args)`. `GlobalExceptionHandler`, the security filters (401/403/429) and the `/error` page translate the key. The machine-readable `error` code is the same in every language |
| Status messages | login, logout, password change, trainee/trainer registration, photo upload (`status.*` keys) |

All four bundles have the same 114 keys, and `messages.properties` equals `messages_ka.properties`. A test checks both, and it also fails if any constraint annotation uses literal text instead of a key.

```bash
curl -u Liam.Anderson:password123 http://localhost:8080/api/v1/trainings/99999
# {"status":404,"error":"NOT_FOUND","message":"ვარჯიში 99999 ვერ მოიძებნა",...}      Content-Language: ka
curl -u Liam.Anderson:password123 -H "Accept-Language: en" http://localhost:8080/api/v1/trainings/99999
# {"status":404,"error":"NOT_FOUND","message":"Training 99999 not found",...}
curl -u Liam.Anderson:password123 "http://localhost:8080/api/v1/trainings/99999?lang=de"
# {"status":404,"error":"NOT_FOUND","message":"Training 99999 wurde nicht gefunden",...}
```

In Swagger UI every operation has an **Accept-Language** selector (ka / en / de). Data such as the seeded training-type names ("Cardio Training") is stored as entered and is not translated. Only messages are.
