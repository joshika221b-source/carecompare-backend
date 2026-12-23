# CareCompare • Chennai diagnostic cost planner

A patient may receive one quotation for several tests. Comparing sticker prices alone can miss a discounted panel, the second trip across town, or an inaccessible building. CareCompare turns a confirmed list of tests into priced alternatives and lets the patient reserve slots. All example labs are fictional. This application does not diagnose, establish clinical equivalence or promise assistance.

## What the team built

* **P0** searches names and aliases, lists lab menus, and compares individual tests and packages with travel, home collection and report deadlines.
* **P1** adds patient registration, JWT login, lab-specific price history, schedules and appointment lifecycle management.
* **P2** adds prescription review, estimate comparison, multiple bookings in one transaction, passes, notifications, Tamil and English search, accessibility, reviews, public references, simulation and aggregate administration.

Java 21, Spring Boot 3.4.12, MVC, Security (Nimbus JWT), Bean Validation, JPA/Hibernate, Spring JDBC, PostgreSQL, Flyway, PDFBox 3.0.6, Springdoc, Maven Wrapper 3.9.9 and JUnit with Zonky embedded PostgreSQL run in one service. PDFBox is the only direct P2 Maven addition. No external OCR is required.

```mermaid
flowchart LR
  UI[Browser or mobile] --> S[Security and CORS]
  S --> C[MVC controllers]
  C --> B[Transactional services]
  B --> O[Optimizer]
  B --> R[JPA and JDBC repositories]
  R --> D[(PostgreSQL)]
  B --> P[DocumentReader]
  P -->|Consent and configuration| E[HTTPS OCR]
```

Under `src/main/java/com/carecompare`, controller maps HTTP, dto holds inputs and outputs, config defines access, service coordinates rules, repository contains queries, entity maps selected rows, optimization runs DP, exception maps errors and util sums money. `src/main/resources` contains YAML and db migrations. `src/test/java` contains HTTP, concurrency and unit tests. See [the student guide](LEARNING_GUIDE.md) for the worked algorithm and viva.

## Start here

Install a JDK 21 and PostgreSQL 14+ or use the Docker local profile. Run from the directory containing pom.xml. Copy .env.example only if you have no .env. Export values through your IDE or shell. The Java process does not parse .env. Keep secrets out of source control.

```bash
export DB_URL=jdbc:postgresql://localhost:5432/carecompare DB_USERNAME=care
read -rsp 'Local database password > ' DB_PASSWORD
export DB_PASSWORD
export JWT_SECRET="$(openssl rand -base64 48)"
./mvnw clean test
./mvnw clean package
SPRING_PROFILES_ACTIVE=demo ./mvnw spring-boot:run
```

PowerShell equivalents after setting environment variables are `.\mvnw.cmd clean test`, `.\mvnw.cmd clean package` and `.\mvnw.cmd spring-boot:run`. For a separate local demo database set `$env:SPRING_PROFILES_ACTIVE='demo'`. Remove that profile for normal operation. Keep a stable random secret for deployed instances.

| Setting | Meaning |
|---|---|
| DB_URL, DB_USERNAME, DB_PASSWORD | Required JDBC URL and role credentials |
| JWT_SECRET, JWT_EXPIRATION_MS | At least 32 random bytes of key material, lifetime 86400000 ms by default |
| ALLOWED_ORIGINS | Comma-separated exact browser origins. Defaults to localhost ports 3000 and 5173. Legacy CORS_ALLOWED_ORIGINS works if the new variable is absent |
| OCR_API_URL, OCR_API_KEY | Both optional. Only configure a trusted HTTPS processor |
| MAX_UPLOAD_SIZE | 5MB default multipart limit, including request overhead |
| SERVER_PORT, PORT | 8080 by default. PORT takes precedence |
| LOGIN_LIMIT, REGISTER_LIMIT, EXTRACT_LIMIT, PROFILE_LIMIT | Rolling minute limits 10, 5, 5, 60 respectively |
| LOCAL_DB_PASSWORD | Required for first local Compose startup |
| SPRING_PROFILES_ACTIVE | demo only on disposable development databases. Set production on Render |

Open [Swagger UI](http://localhost:8080/swagger-ui.html) and [OpenAPI JSON](http://localhost:8080/v3/api-docs). Login, copy accessToken, choose Authorize and paste only the token. Every authenticated request reloads account status and current roles. Registration always creates a PATIENT. Logout removes the token on the client. There is no refresh endpoint.

| Code | Role | Development login | Access |
|---|---|---|---|
| X | Public | None | Discovery, comparison, public reviews and impact |
| U | Any signed-in account | All below | Profile, own notifications, simulation, scoped passes |
| P | PATIENT | patient@carecompare.com | Own records, reservations, reviews and alerts |
| A | LAB_ADMIN or SUPER_ADMIN | labadmin@carecompare.com | Assigned lab 1 for the demo lab admin. Super admin selects a lab |
| S | SUPER_ADMIN | superadmin@carecompare.com | Global dashboards and verification |

All three V4 demo users use **DemoCare!42**. Use only with demo data. The demo profile creates future slots once. Add more with the slots endpoint. V5 flags the original demo accounts. Their login is disabled outside demo and in prod/production. Never reuse a demo database or secret for deployment.

```mermaid
sequenceDiagram
 participant UI
 participant Auth
 participant DB
 UI->>Auth: Email and password
 Auth->>DB: Find enabled user
 Auth->>Auth: BCrypt comparison
 Auth-->>UI: HS256 JWT and expiry
 UI->>Auth: Bearer JWT
 Auth->>Auth: Check signature, issuer, subject and expiration
 Auth->>DB: Load current profile and assignment
 Auth-->>UI: Authorized resource or 401/403
```

## Schema and migration order

Flyway owns the carecompare schema. Hibernate validates it. There are **19 persistent application tables**. Flyway history and V2's transaction-local catalog are excluded. db/migration contains V1 core, V2 fictional Chennai catalog and V3 identity and scheduling. db/demo adds V4 only under demo. db/advanced contains V5 schema and V6 reference data in both modes. Do not change earlier checksums or switch an existing V5+ production database into demo. A normal fresh install skips V4. Back up persistent databases before migration.

```mermaid
erDiagram
 labs ||--o{ lab_tests : offers
 diagnostic_tests ||--o{ lab_tests : priced
 diagnostic_tests ||--o{ test_aliases : named
 labs ||--o{ packages : sells
 packages ||--o{ package_tests : contains
 diagnostic_tests ||--o{ package_tests : included
 labs o|--o{ users : assigned
 users o|--o{ labs : verifies
 lab_tests ||--o{ price_history : tracked
 users ||--o{ price_history : changes
 labs ||--o{ appointment_slots : schedules
 appointment_slots ||--o{ appointments : history
 users ||--o{ appointments : books
 labs ||--o{ appointments : receives
 appointments ||--|{ appointment_items : snapshots
 packages o|--o{ appointment_items : selected
 diagnostic_tests o|--o{ appointment_items : selected
 users ||--o{ prescriptions : owns
 prescriptions ||--o{ prescription_tests : suggests
 diagnostic_tests ||--o{ prescription_tests : identifies
 appointments ||--o| reviews : permits
 labs ||--o{ reviews : rated
 users ||--o{ reviews : writes
 users ||--o{ notifications : reads
 users ||--o{ test_price_watches : watches
 diagnostic_tests ||--o{ test_price_watches : tracked
 labs o|--o{ test_price_watches : scoped
 users ||--o{ slot_waitlists : waits
 appointment_slots ||--o{ slot_waitlists : alerts
 labs ||--o{ slot_waitlists : belongs
 users o|--o{ sponsorships : simulates
 public_schemes {
   bigint id PK
   text name
   boolean is_demo
 }
```

## Data dictionary

All single-column primary IDs are bigint identities. Money is PostgreSQL numeric and Java BigDecimal. Timestamps represent instants. Dates displayed by the booking APIs use Asia/Kolkata. The exact column definitions, defaults, checks and indexes are in [V1](src/main/resources/db/migration/V1__schema.sql), [V3](src/main/resources/db/migration/V3__p1_auth_and_appointments.sql) and [V5](src/main/resources/db/advanced/V5__advanced_healthcare_features.sql).

| Table | Purpose and constraints |
|---|---|
| labs | Unique name, locality, verified, home charge, nullable accessibility flags, indexed text array of PINs, subsidy and latest verification audit |
| diagnostic_tests | Unique canonical name, explanation, measures, preparation and reference |
| test_aliases | Test ID and alias form the key. A phrase may name multiple tests |
| lab_tests | Lab plus test key, nonnegative price and positive hours |
| packages | Unique name per lab, price, hours, active flag |
| package_tests | Package plus test key |
| users | Unique lowercase email, name, phone, password hash, role, lab assignment, enabled and demo flags |
| appointment_slots | Lab and positive time interval with activity and audit timestamps |
| appointments | Patient, lab and matching slot, start/end snapshots, amount, status, UUID, audit and cancellation, unique pass, group UUID, patient retry key and signature |
| appointment_items | Appointment, exactly one test or package, name, amount and member IDs at booking |
| price_history | Lab-test pair, previous and new amounts, actor and time |
| prescriptions | Patient, method, status, creation and confirmation timestamps |
| prescription_tests | Unique test per prescription, catalog phrase, confidence, match type and selection flag |
| reviews | One per appointment, matching lab and patient, 1-5 rating, comment and timestamps |
| notifications | Owner, type, title, message, reference, creation and read state. Unique per owner/event |
| test_price_watches | Patient, test, optional lab, positive target, active state and trigger timestamp |
| slot_waitlists | Patient and matching lab-slot pair, status and notification time. Unique while waiting |
| public_schemes | Unique name, description, eligibility, benefits, locality, PIN, URL, type, demo and verified indicators |
| sponsorships | Optional account, positive amount, category, anonymous flag and simulation-only state |

## Comparison and booking rules

For each request the optimizer maps tests and eligible labs to separate BigInteger masks. It expands the first uncovered test, pays the whole offer and adds per-lab fees only on first use. Packages cannot contain unrequested tests. A requested test may occur in overlapping P0 packages. The multi-book API rejects repeated members, so ask the user to select disjoint offers before submitting. The cheapest plan above budget includes a shortfall. Use CHEAPEST_TOTAL, MINIMUM_VISITS, FASTEST_REPORTS, HOME_COLLECTION or BALANCED. A home collection request excludes labs with null home charge. Travel is separate, so explicitly use zero if appropriate.

```mermaid
flowchart LR
 A[Confirmed IDs] --> B[Filter verified offers]
 B --> C[Empty masks]
 C --> D[First missing test]
 D --> E[Add offer and new lab fee]
 E --> F{Full coverage?}
 F -->|No| D
 F -->|Yes| G[Rank feasible plans and trace parents]
```

Estimate inputs accept IDs, testNames, extractedText and quotedPrices keyed by test ID. If text is uncertain, show candidates, confirm the entire list and resubmit IDs with an updated quote. No savings are calculated for incomplete matches. A signed difference of hospital total minus plan total is divided by the hospital total and multiplied by 100. Negative amounts mean the quoted option costs less. An offer can cover several tests. Never sum its price per member.

### Documents and search

Upload a JPEG, PNG or text PDF with at most five unencrypted pages. Images are capped at 6000 pixels per side and 12 million pixels. Multipart temporary files follow servlet cleanup. Only catalog phrases and selections are persisted. External processing requires consent=true for this request, a trusted HTTPS endpoint and key. The adapter posts raw bytes with their MIME type and Authorization Bearer key. It accepts HTTP 200 JSON `{"text":"CBC"}` up to 256 KiB and 50,000 characters. Limits are 3 seconds connect, 12 seconds request and 8 seconds body read. Failure falls back to PDFBox or MANUAL. No local image engine is bundled. Always ask the patient to confirm IDs. Local testing uses synthetic files only.

```mermaid
flowchart TD
 File --> Validate
 Validate --> Local[PDF text or manual]
 Validate -->|Opt in| OCR[Optional HTTPS processor]
 OCR -->|Failure| Local
 OCR --> Match
 Local --> Match
 Match --> Review[Patient edits candidates]
 Review --> Confirm[Save chosen IDs]
 Confirm --> Compare[Separate optimization request]
```

Natural search accepts speech transcripts, not audio. Try “Tambaram la CBC test 500 kulla venum” or “தாம்பரத்தில் 500 ரூபாய்க்குள் சர்க்கரை பரிசோதனை”. Generic sugar and thyroid phrases require clarification. PINs constrain the coverage array. False and unknown accessibility are different. Query parameters wheelchairAccessible and hasLift accept true or false. Dates and prices are never inferred from symptoms.

### Booking lifecycle

Use returned slot IDs. Server totals cover item prices, excluding estimated travel and home charges. Supply a fresh Idempotency-Key (up to 128 characters) per checkout, keep it for retries. Without a key the canonical selection is the retry identity. A repeated key with changed selections returns 409. A retry returns the same group and current appointment states. Use a new key when rebooking a cancelled group.

```mermaid
sequenceDiagram
 participant Patient
 participant GroupBookings
 participant PostgreSQL
 Patient->>GroupBookings: Visits and retry key
 GroupBookings->>PostgreSQL: Lock patient and check key
 GroupBookings->>PostgreSQL: Lock slots by increasing ID
 GroupBookings->>GroupBookings: Check availability and time overlap
 GroupBookings->>PostgreSQL: Save P1 items, group and events
 alt Invalid selection
 GroupBookings->>PostgreSQL: Roll back all writes
 else Valid
 GroupBookings->>PostgreSQL: Commit
 GroupBookings-->>Patient: Group and total
 end
```

```mermaid
sequenceDiagram
 participant A
 participant DB
 participant B
 A->>DB: Lock slot
 B->>DB: Wait for same row
 A->>DB: Insert pending booking and commit
 DB-->>B: Lock granted
 B->>DB: Recheck availability
 DB-->>B: Occupied, return 409
```

The partial unique index protects every non-cancelled slot. Patients can cancel future pending or confirmed appointments. Lab staff can confirm a pending booking, cancel an eligible booking or complete a confirmed visit. A confirmed booking has an opaque random pass. Render qrPayload locally as a QR code. Staff scan and POST the payload to admin/passes/verify. Check the returned lab, appointment and time. Cancelled, completed, wrong-lab and expired passes return 404. Passes are reusable until invalidated. Never log payloads or put them in URLs.

### Alerts and assistance

```mermaid
flowchart LR
 Price[Lock lab price] --> Audit[Save old and new price]
 Audit --> Drop{Lower and at target or below?}
 Drop -->|Yes| Fire[Deactivate matching watches]
 Fire --> Inbox[Insert one event per patient]
 Inbox --> Commit
 Drop -->|No| Commit
```

```mermaid
flowchart LR
 Lock[Lock slot] --> Cancel[Cancel eligible booking]
 Cancel --> Release[Free slot and notify owner]
 Release --> All[Notify every waiting patient once]
 All --> Race[Patients independently request booking]
```

Alerts are in-app only. No automatic booking, priority or payment. Watches are one-shot. Availability is checked again when booking. Reviews require a completed appointment. Comments are public, so warn users to omit identifying and clinical details.

V6 includes one [National Health Mission reference](https://www.nhm.gov.in/New-update-2024-25/guidlines/Operational%20Guidelines_FDSI.pdf) and four fictional centre examples. Confirm local availability and eligibility through official channels. Demo subsidies and coverage are illustrative. Test explanations link to MedlinePlus in sourceUrl when available. Follow the ordering clinician's instructions. Sponsorships simulate INR only. Estimated tests equal floor of total divided by INR 500. Contributor counts include distinct known accounts only, excluding unlinked seeds. No impact figure represents actual beneficiaries. Public responses never identify donors.

## Frontend API contract • 60 operations

Each row inherits these rules. Paths use numeric {id} of the named resource. Review and lab slot paths take a lab ID, price paths take a diagnostic test ID. All except X require Authorization: Bearer followed by the JWT. A routes and pass access require X-Lab-Id for super admins. Omit it for lab admins. The group route accepts Idempotency-Key. Use Content-Type application/json for JSON bodies. A tilde means no body. Multipart uses field file and the browser supplies the boundary. Responses are JSON except 204. Examples show selected fields and illustrative IDs, prices and times. Use the running Swagger page for full P0 and P1 models.

Query entries list parameter names, not literal query strings. Only the tests search query is required. filters means pincode (six digits starting 1–9), wheelchairAccessible and hasLift. page starts at 0, size defaults to 20 (1–100). status is PENDING, CONFIRMED, CANCELLED or COMPLETED. Dates are YYYY-MM-DD. from and to include both dates, restricting created events in Chennai time. Catalog totals, patient counts and active watches are current snapshots. Estimated savings remains null without a recorded reliable baseline. sort accepts newest, highest or lowest. unreadOnly and consent default false. role takes an exact role name. location matches locality ignoring case. National references remain visible across locations.

Errors for every operation use HTTP problem JSON such as `{"status":409,"title":"Conflict"}`. Inputs can return 400 for validation and 415 for wrong media. Any bearer can fail with 401. Protected routes use 403 for the wrong role. ID operations return 404 for missing or inaccessible records. Duplicate and conflicting writes return 409. Scanner uploads also return 413 for size. Comparison and optimization return 422 for missing coverage. Limited requests return 429 with Retry-After seconds. Unexpected errors use 500 and database access failure can use 503. On conflict refresh the affected resource. Do not automatically retry mutations without idempotency.

| Method and path | Role | Purpose | Query | Request | Status and response |
|---|---|---|---|---|---|
| GET `/api/health` | X | Health check | — | `~` | 200 `{"status":"UP"}` |
| GET `/api/tests` | X | List canonical tests | — | `~` | 200 `[{"id":1,"name":"Complete Blood Count","aliases":["CBC"]}]` |
| GET `/api/tests/search` | X | Search by phrase or alias | query=CBC | `~` | 200 `[{"id":1,"name":"Complete Blood Count"}]` |
| GET `/api/tests/{id}` | X | Read one test | — | `~` | 200 `{"id":1,"name":"Complete Blood Count"}` |
| GET `/api/labs` | X | List labs | filters | `~` | 200 `[{"id":1,"coveredPincodes":["600045","600063"],"wheelchairAccessible":true}]` |
| GET `/api/labs/{id}` | X | Get lab | — | `~` | 200 `{"id":1,"locality":"Tambaram","verified":true}` |
| GET `/api/labs/{id}/tests` | X | Individual offers | — | `~` | 200 `[{"labId":1,"diagnosticTestIds":[1],"price":325}]` |
| GET `/api/labs/{id}/packages` | X | Package offers | — | `~` | 200 `[{"labId":1,"packageId":1,"diagnosticTestIds":[2,5,19]}]` |
| POST `/api/compare` | X | Compare by visits | filters | `{"diagnosticTestIds":[1]}` | 200 `{"recommended":{"plan":{"labVisits":1}},"byVisitCount":[{"labVisits":1}]}` |
| POST `/api/optimize` | X | Rank plans | filters | `{"diagnosticTestIds":[1],"maxLabVisits":2}` | 200 `{"plan":{"labVisits":1},"shortfall":0}` |
| POST `/api/auth/register` | X | Register patient | — | `{"fullName":"Demo User","phone":"9000000000","email":"new@example.org","password":"DemoCare!42"}` | 201 `{"id":4,"role":"PATIENT"}` |
| POST `/api/auth/login` | X | Obtain JWT | — | `{"email":"patient@carecompare.com","password":"DemoCare!42"}` | 200 `{"accessToken":"example","expiresAt":"2030-01-01T00:00:00Z","user":{"id":1}}` |
| GET `/api/auth/me` | U | Current profile | — | `~` | 200 `{"id":1,"role":"PATIENT"}` |
| GET `/api/labs/{id}/slots` | X | Future openings | date | `~` | 200 `[{"id":7,"labId":1,"active":true}]` |
| POST `/api/appointments` | P | Reserve one slot | — | `{"slotId":7,"testIds":[1],"packageIds":[]}` | 201 `{"id":9,"status":"PENDING"}` |
| GET `/api/appointments/my` | P | Personal visits | page,size,status | `~` | 200 `[{"id":9,"status":"PENDING"}]` |
| PATCH `/api/appointments/{id}/cancel` | P | Cancel own visit | — | `~` | 200 `{"id":9,"status":"CANCELLED"}` |
| GET `/api/admin/tests` | A | Current prices | — | `~` | 200 `[{"labId":1,"price":300,"diagnosticTestIds":[1]}]` |
| PATCH `/api/admin/tests/{id}/price` | A | Change test price | — | `{"price":250}` | 200 `{"price":250}` |
| GET `/api/admin/tests/{id}/price-history` | A | Price audit | — | `~` | 200 `[{"previousPrice":300,"newPrice":250,"changedBy":2}]` |
| GET `/api/admin/packages` | A | Active panels | — | `~` | 200 `[{"packageId":1,"price":700}]` |
| POST `/api/admin/packages` | A | Create panel | — | `{"name":"Pair","price":500,"hours":12,"testIds":[1,2]}` | 201 `{"packageId":20,"name":"Pair"}` |
| PUT `/api/admin/packages/{id}` | A | Replace panel | — | `{"name":"Pair","price":450,"hours":10,"testIds":[1,2]}` | 200 `{"packageId":20,"price":450}` |
| DELETE `/api/admin/packages/{id}` | A | Deactivate panel | — | `~` | 204 `~` |
| GET `/api/admin/slots` | A | Lab schedule | date | `~` | 200 `[{"id":7,"active":true}]` |
| POST `/api/admin/slots` | A | Add time | — | `{"startTime":"2030-01-01T05:00:00Z","endTime":"2030-01-01T06:00:00Z"}` | 201 `{"id":8,"active":true}` |
| PUT `/api/admin/slots/{id}` | A | Edit time | — | `{"startTime":"2030-01-02T05:00:00Z","endTime":"2030-01-02T06:00:00Z"}` | 200 `{"id":8,"active":true}` |
| DELETE `/api/admin/slots/{id}` | A | Disable slot | — | `~` | 204 `~` |
| GET `/api/admin/appointments` | A | Incoming visits | page,size,date,status | `~` | 200 `[{"id":9,"status":"PENDING"}]` |
| GET `/api/admin/appointments/{id}` | A | Visit details | — | `~` | 200 `{"id":9,"slotId":7,"status":"PENDING"}` |
| PATCH `/api/admin/appointments/{id}/status` | A | Transition visit | — | `{"status":"CONFIRMED"}` | 200 `{"status":"CONFIRMED"}` |
| POST `/api/prescriptions/extract` | P | Upload document | consent | `multipart` | 200 `{"prescriptionId":1,"requiresConfirmation":true,"matchedTests":[]}` |
| POST `/api/prescriptions/confirm` | P | Save reviewed IDs | — | `{"prescriptionId":1,"diagnosticTestIds":[1]}` | 200 `{"status":"CONFIRMED","diagnosticTestIds":[1]}` |
| GET `/api/prescriptions/my` | P | My scans | page,size | `~` | 200 `[{"prescriptionId":1,"diagnosticTestIds":[1]}]` |
| POST `/api/compare/hospital-estimate` | P | Evaluate quote | — | `{"quotedTotal":3500,"testNames":["CBC"],"quotedPrices":{"1":3500}}` | 200 `{"hospitalTotal":3500,"requiresConfirmation":false,"optimisedTotal":300,"savingsAmount":3200}` |
| POST `/api/appointments/multi-book` | P | Atomic group | — | `{"bookings":[{"labId":1,"slotId":7,"diagnosticTestIds":[1]},{"labId":2,"slotId":8,"diagnosticTestIds":[2]}]}` | 200 `{"status":"BOOKED","bookingGroupReference":"123e4567-e89b-12d3-a456-426614174000","appointments":[{"id":9},{"id":10}]}` |
| GET `/api/appointments/{id}/pass` | U | Read valid pass | — | `~` | 200 `{"appointmentId":9,"qrPayload":"CC-example","status":"CONFIRMED"}` |
| POST `/api/admin/passes/verify` | A | Validate scanned code | — | `{"qrPayload":"CC-example"}` | 200 `{"appointmentId":9,"status":"CONFIRMED"}` |
| GET `/api/tests/{id}/explain` | X | Explain test | — | `~` | 200 `{"testId":1,"shortName":"CBC","simpleExplanation":"Counts different types of cells in blood."}` |
| POST `/api/alerts/price-watch` | P | Start watch | — | `{"diagnosticTestId":1,"labId":1,"targetPrice":250}` | 200 `{"id":1,"active":true}` |
| GET `/api/alerts/price-watch/my` | P | Watch history | — | `~` | 200 `[{"id":1,"active":true}]` |
| DELETE `/api/alerts/price-watch/{id}` | P | Stop watch | — | `~` | 204 `~` |
| POST `/api/alerts/slot-waitlist` | P | Wait for cancellation | — | `{"labId":1,"slotId":7}` | 200 `{"id":2,"status":"WAITING"}` |
| GET `/api/alerts/slot-waitlist/my` | P | Wait history | — | `~` | 200 `[{"id":2,"slotId":7}]` |
| DELETE `/api/alerts/slot-waitlist/{id}` | P | Leave waitlist | — | `~` | 204 `~` |
| GET `/api/notifications/my` | U | List inbox | page,size,unreadOnly | `~` | 200 `[{"id":3,"type":"BOOKING_SUCCESS","isRead":false}]` |
| GET `/api/notifications/unread-count` | U | Unread count | — | `~` | 200 `{"unreadCount":1}` |
| PATCH `/api/notifications/{id}/read` | U | Mark one read | — | `~` | 204 `~` |
| PATCH `/api/notifications/read-all` | U | Mark all read | — | `~` | 204 `~` |
| POST `/api/search/natural` | X | Parse speech text | — | `{"query":"CBC under 500 near Tambaram"}` | 200 `{"parsedIntent":{"diagnosticTestIds":[1],"pincode":"600045"},"requiresClarification":false}` |
| GET `/api/schemes` | X | Reference directory | location,pincode | `~` | 200 `[{"location":"India","isDemo":false}]` |
| GET `/api/labs/subsidised` | X | Demo subsidies | location,pincode | `~` | 200 `[{"id":1,"subsidised":true}]` |
| POST `/api/sponsorships` | U | Simulate contribution | — | `{"amount":500,"anonymous":true,"contributionType":"DIAGNOSTIC_SUPPORT"}` | 200 `{"sponsorshipId":4,"status":"SIMULATED","amount":500}` |
| GET `/api/sponsorships/impact` | X | Simulation totals | — | `~` | 200 `{"simulation":true,"totalSimulatedContributions":1500,"estimatedTestsSupported":3}` |
| GET `/api/admin/users` | S | Account directory | page,size,search,role | `~` | 200 `[{"id":1,"role":"PATIENT","enabled":true}]` |
| GET `/api/admin/labs` | S | Lab metrics | — | `~` | 200 `[{"id":1,"testCount":30}]` |
| PATCH `/api/admin/labs/{id}/verification` | S | Audit verification | — | `{"verified":true}` | 200 `{"id":1,"verified":true}` |
| GET `/api/admin/analytics` | S | Aggregate activity | from,to | `~` | 200 `{"totalLabs":10,"totalEstimatedSavings":null}` |
| POST `/api/labs/{id}/reviews` | P | Review completed visit | — | `{"appointmentId":9,"rating":5,"comment":"Helpful"}` | 200 `{"id":2,"rating":5}` |
| GET `/api/labs/{id}/reviews` | X | Public ratings | page,size,sort | `~` | 200 `{"averageRating":5,"totalReviews":1,"reviews":[{"rating":5}]}` |

## JavaScript integration

Use this module in a browser. Keep separate sessions for different roles. Pass actual IDs from previous responses. The functions are independent examples. Render comments as text, never HTML. Do not send uploads to the provider unless the patient opts in.

```js
const base = "http://localhost:8080/api/";
let token; // memory only, clear on logout
async function api(path, method="GET", data, headers={}) {
  const form = data instanceof FormData;
  const response = await fetch(base + path, {
    method, headers: {
      ...(token ? {Authorization: "Bearer " + token} : {}),
      ...(data && !form ? {"Content-Type":"application/json"} : {}), ...headers
    },
    body: form ? data : JSON.stringify(data)
  });
  if (response.status === 204) return;
  const result = await response.json();
  if (!response.ok) throw Object.assign(new Error(result.title), {result});
  return result;
}
const register = (fullName,email,password,phone) =>
  api("auth/register","POST",{fullName,email,password,phone});
async function login(email,password) {
  token = undefined;
  const session = await api("auth/login","POST",{email,password});
  token = session.accessToken;
  return session.user;
}
const find = query => api("tests/search?query="+encodeURIComponent(query));
const compare = diagnosticTestIds => api("compare","POST",{diagnosticTestIds});
const optimize = diagnosticTestIds => api("optimize","POST",{diagnosticTestIds});
function scan(file, consent=false) {
  const data = new FormData();
  data.append("file",file);
  return api("prescriptions/extract?consent="+consent,"POST",data);
}
const confirmTests = (prescriptionId,diagnosticTestIds) =>
  api("prescriptions/confirm","POST",{prescriptionId,diagnosticTestIds});
const quote = (diagnosticTestIds,quotedTotal) =>
  api("compare/hospital-estimate","POST",{diagnosticTestIds,quotedTotal});
const reserve = (bookings,key) =>
  api("appointments/multi-book","POST",{bookings},{"Idempotency-Key":key});
const pass = id => api("appointments/"+id+"/pass");
const inbox = () => api("notifications/my?unreadOnly=true");
const markRead = id => api("notifications/"+id+"/read","PATCH");
const natural = query => api("search/natural","POST",{query});
const review = (lab,appointmentId,rating,comment) =>
  api("labs/"+lab+"/reviews","POST",{appointmentId,rating,comment});
const dashboard = () => api("admin/analytics");
const staffInbox = lab => api("admin/appointments","GET",undefined,
  lab ? {"X-Lab-Id":String(lab)} : {});
```

## Docker, Supabase and Render

Set JWT_SECRET and LOCAL_DB_PASSWORD in .env for local Compose. Supply the three DB variables for hosted mode. Compose loads those specific values. Local mode overrides the JDBC URL, keeps PostgreSQL private and waits for readiness. Use one profile at a time. The named volume persists across restarts. Compose maps SERVER_PORT on the host to container port 8080.

```bash
docker compose --profile local config --quiet
docker build -t carecompare-backend .
docker compose --profile local up --build
# After stopping local services, for a configured hosted database
docker compose --profile supabase up --build
```

1. Create a dedicated Supabase project. In Connect, choose the [session pooler](https://supabase.com/docs/guides/database/connecting-to-postgres) on 5432 and use the provided role, typically postgres.PROJECT_REF. Use jdbc:postgresql://HOST:5432/postgres?sslmode=require or stronger verify-full with the trusted CA configured. Do not paste a password into a JDBC URL. Limit concurrent connections to your plan.
2. Grant the migration role CREATE on the database to create carecompare or pre-create the schema with the appropriate owner. It needs schema usage and ownership for DDL. Keep carecompare out of public data APIs. Restrict DB access. Use separate runtime and migration credentials before handling real patient data.
3. Push reviewed files to a private GitHub repository. Exclude .env, logs and target. Create a [Render Docker web service](https://render.com/docs/docker), link the repository, set root to the folder containing Dockerfile, choose Docker and let the image entrypoint run. Set production profile, secrets, exact HTTPS frontend origins and database variables in Render. PORT is supplied at runtime.
4. Configure /api/health as the HTTP health check. This is liveness only. Check startup migration logs, GET /api/tests, unauthenticated rejection at /api/auth/me and authorized profile access on a staging account. Verify browser preflight before connecting the frontend. Never enable demo on the live database.

## Troubleshooting, tests and limits

* Maven tests require a writable dependency cache, local loopback and permission to launch native PostgreSQL binaries as a regular user. No Docker or live database credentials are required. Inspect target/surefire-reports. Run the wrapper from the backend directory.
* For a connection timeout check pooler host, port, IPv4 connectivity, TLS and username. For migration errors check schema ownership and V4 profile history. Restore original checksums before retrying. Never reset a shared database.
* A 401 can mean a stale JWT or disabled demo account. For 403 check role, selected lab and browser origin. For 429 honor Retry-After. With a proxy the remote socket address may be shared. The limiter ignores untrusted forwarded headers, keeps at most 10,000 windows per instance and resets on restart. Configure trusted proxy handling only for known infrastructure.
* If no slots appear, add future times. Inactive package names remain reserved. A scan with no text requires manual choices. Avoid personal data in search queries and comments.
* This is a hackathon implementation. Before live use add clinical review for remaining test references, explicit consent and retention governance, file processing isolation, comment moderation, stronger abuse controls across replicas, operational monitoring, backups, verification history and appointment attendance checks. The optimizer is exponential and intended for a small catalog. Bound requests and benchmark larger workloads before deployment. Public schemes and demo benefits do not guarantee support.
## P1 curl examples

Run individually. Set TOKEN and ADMIN to the respective login tokens. Replace ID for each test, appointment, package or slot and choose available times and IDs from your database. For super admin add -H 'X-Lab-Id: 1' to each admin request.

```bash
BASE=http://localhost:8080/api
ID=1
curl -X POST "$BASE/auth/register" -H 'Content-Type: application/json' -d '{"fullName":"Demo User","email":"new@example.com","phone":"9000000000","password":"DemoCare!42"}'
curl -X POST "$BASE/auth/login" -H 'Content-Type: application/json' -d '{"email":"patient@carecompare.com","password":"DemoCare!42"}'
curl -X GET "$BASE/auth/me" -H "Authorization: Bearer $TOKEN"
curl -X GET "$BASE/labs/1/slots"
curl -X POST "$BASE/appointments" -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' -d '{"slotId":1,"testIds":[1],"packageIds":[]}'
curl -X GET "$BASE/appointments/my" -H "Authorization: Bearer $TOKEN"
curl -X PATCH "$BASE/appointments/$ID/cancel" -H "Authorization: Bearer $TOKEN"
curl -X GET "$BASE/admin/tests" -H "Authorization: Bearer $ADMIN"
curl -X PATCH "$BASE/admin/tests/$ID/price" -H "Authorization: Bearer $ADMIN" -H 'Content-Type: application/json' -d '{"price":320}'
curl -X GET "$BASE/admin/tests/$ID/price-history" -H "Authorization: Bearer $ADMIN"
curl -X GET "$BASE/admin/packages" -H "Authorization: Bearer $ADMIN"
curl -X POST "$BASE/admin/packages" -H "Authorization: Bearer $ADMIN" -H 'Content-Type: application/json' -d '{"name":"Pair","price":600,"hours":12,"testIds":[1,2]}'
curl -X PUT "$BASE/admin/packages/$ID" -H "Authorization: Bearer $ADMIN" -H 'Content-Type: application/json' -d '{"name":"Pair","price":590,"hours":10,"testIds":[1,2]}'
curl -X DELETE "$BASE/admin/packages/$ID" -H "Authorization: Bearer $ADMIN"
curl -X GET "$BASE/admin/slots" -H "Authorization: Bearer $ADMIN"
curl -X POST "$BASE/admin/slots" -H "Authorization: Bearer $ADMIN" -H 'Content-Type: application/json' -d '{"startTime":"2030-06-01T09:00:00Z","endTime":"2030-06-01T09:30:00Z"}'
curl -X PUT "$BASE/admin/slots/$ID" -H "Authorization: Bearer $ADMIN" -H 'Content-Type: application/json' -d '{"startTime":"2030-06-01T10:00:00Z","endTime":"2030-06-01T10:30:00Z"}'
curl -X DELETE "$BASE/admin/slots/$ID" -H "Authorization: Bearer $ADMIN"
curl -X GET "$BASE/admin/appointments" -H "Authorization: Bearer $ADMIN"
curl -X GET "$BASE/admin/appointments/$ID" -H "Authorization: Bearer $ADMIN"
curl -X PATCH "$BASE/admin/appointments/$ID/status" -H "Authorization: Bearer $ADMIN" -H 'Content-Type: application/json' -d '{"status":"CONFIRMED"}'
```

