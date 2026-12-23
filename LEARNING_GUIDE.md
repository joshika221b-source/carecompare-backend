# CareCompare lab manual and hackathon rehearsal

Use this alongside [the API contract](README.md#frontend-api-contract--60-operations). Work with a local demo database and synthetic examples. Never demonstrate with someone's prescription.

## 1. The problem

Imagine a student in Tambaram with a list of three diagnostic tests. One centre is cheap for two tests. Another offers a package. If the student spends INR 80 per journey, looking up three separate minimum prices can waste money. CareCompare prices the combined trip, checks whether each lab covers the area, and turns a choice into a booking. Cost alone cannot determine which clinical service is right.

A patient searches, confirms test names, compares plans and chooses times. A lab administrator manages the local menu, schedules and statuses. A super administrator verifies labs and monitors aggregates. Ask a teammate to act as each role. Try opening another lab's slot as labadmin and explain why the request should fail.

## 2. Tools in one sentence each

| Tool | Job in this project |
|---|---|
| Java 21 | Records carry data. Classes implement rules. BigDecimal represents money without binary floating point rounding |
| Spring Boot | Starts the web server, wires dependencies and reads configuration |
| Maven | Downloads libraries, compiles sources, runs tests and packages the executable JAR |
| REST and MVC | A resource URL and HTTP verb select a Java method that exchanges JSON |
| PostgreSQL | Stores durable related data and arbitrates concurrent changes |
| Supabase | Hosts PostgreSQL for the deployed configuration |
| JPA and Hibernate | JPA defines object persistence. Hibernate implements it and translates entity queries to SQL |
| JdbcClient | Binds values in SQL for projections, updates, aggregates and PostgreSQL-specific operations |
| JWT | A signed token identifies the account for each HTTP request |
| Flyway | Applies versioned SQL files once and checks applied versions |
| OpenAPI and Swagger | Describe and exercise HTTP operations |
| OCR | Converts pixels containing letters into text. Text PDFs can provide characters directly |
| Docker | Builds a repeatable runtime image and runs it in an isolated process |

## 3. Find your way around

Start with CareCompare.java. Spring scans the com.carecompare package beneath it. Read controller/Api.java for P0, controller/P1Api.java for accounts and bookings, and controller/P2Api.java for new routes. DTOs describe data crossing boundaries. Entity classes map selected tables. Repositories perform queries. Services decide what a request means. The optimizer accepts ordinary Java values and needs no database in its unit tests.

Exercise: trace the price of CBC from V2 through LabRepository.offers, Catalog.menu and Bookings.book into appointment_items. Change the price and read the old appointment again. The stored snapshot explains the difference.

## 4. Follow a request

```mermaid
sequenceDiagram
 participant F as Frontend
 participant S as Security
 participant C as P1Api
 participant B as Bookings
 participant R as Slots and Schedule
 participant D as PostgreSQL
 F->>S: POST appointments with JWT
 S->>C: Authenticated Profile
 C->>B: Validated Booking
 B->>R: Lock via Hibernate
 R->>D: SELECT FOR UPDATE
 D-->>B: Slot
 B->>R: Write snapshots via JDBC
 R->>D: INSERT
 B-->>C: Appointment
 C-->>F: 201 JSON
```

A missing token stops at the filter. An empty booking reaches validation or service rules. A conflicting slot reaches the transaction. A public search skips authentication. When debugging, locate the last successful layer before editing anything.

## 5. Dependency injection

An object has state and methods. A Spring-managed object is a bean. The inversion of control container decides when to construct beans. For example GroupBookings asks for Bookings, SlotRepository, Schedule and Records in its constructor. Tests can supply replacements. The class never builds its own database.

* @Component registers a general bean such as Optimizer. @Service marks business logic. @Repository marks persistence operations.
* @RestController maps requests and serializes return values. @Configuration groups setup. @Bean returns an object such as the password encoder.
* @Transactional wraps a call entering a Spring proxy. A runtime exception normally rolls back its database writes. Calls inside the same object do not create a second proxy boundary. GroupBookings enters from P2Api and its calls into Bookings join the same transaction.

## 6. JWT and security

Register supplies a name, email, phone and password. Accounts inserts a fixed PATIENT role. BCrypt salts and hashes the password. Login compares the supplied value to the stored hash. Auth signs issuer, subject and timestamps with HS256. A JWT payload can be read by its holder, so no clinical details belong there. Spring validates the signature and time, then reloads the account. Its Profile becomes the principal in SecurityContext. The request matcher checks the role and a scoped service query checks the resource.

Try GET /api/auth/me without a token (401), GET /api/admin/users with a patient token (403), and a different patient's appointment pass (404). The last response limits disclosure. CORS controls browser access across origins. It cannot replace authorization.

## 7. Relational design

Read the [complete ER diagram](README.md#schema-and-migration-order). V1 defines six catalog tables. V2 populates them using a temporary catalog that disappears on commit. V3 adds five tables. V4 only inserts demo rows. V5 adds eight tables and V6 supplies reference records. 6 + 5 + 8 = 19. Flyway history is infrastructure.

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



A primary key uniquely identifies one row. A foreign key rejects broken references. A composite key such as (lab_id,test_id) allows the same test at many labs with different prices. An index speeds lookup but costs storage and write time. GIN supports containment in covered_pincodes. A partial unique index applies only to rows satisfying a condition. Cancelled bookings remain visible without taking the slot forever.

## 8. Bitmasks and dynamic programming

Open optimization/Optimizer.java at compare and solve. Greedy means picking the cheapest next option. It fails when sharing a lab fee or buying a package changes the cost of later choices.

### Represent the tests

Use the rightmost bit for A, the next for B and the next for C. In base two, 001 = 1, 010 = 2, 100 = 4. OR keeps bits present on either side. A plus B gives 001 OR 010 = 011. The package AB plus C gives 011 OR 100 = 111. Paying for the same test twice cannot add a new bit. Java BigInteger avoids a fixed 32-bit mask size.

### A complete small run

Use fictional prices in INR and a fee of 50 for every new lab. Everyone reports in six hours. No home collection and no budget initially.

| Lab and mask | A | B | C | Package AB |
|---|---:|---:|---:|---:|
| X 001 | 90 | 200 | 300 | 140 |
| Y 010 | 200 | 80 | 160 | — |
| Z 100 | 300 | 200 | 70 | — |

Greedy picks X for A, Y for B and Z for C. Cost is 90 + 80 + 70 + 150 = 390. X's package plus Z costs 140 + 70 + 100 = **310**.

State is (covered tests, used labs). A Path stores total cost, maximum report hours, a prior path and the chosen offer. The empty state costs zero. The next test is the lowest set bit in all AND NOT covered. For every offer containing it, union the test and lab masks. Add the offer and, for a fresh lab, the fee. Skip a new lab beyond the visit limit. Keep the cheaper path for a state, breaking ties by lower hours. Layers are indexed by covered.bitCount(), so a package jumps layers.

| Covered | none | X | Y | Z | XY | XZ | YZ | XYZ |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| 000 | 0 | — | — | — | — | — | — | — |
| 001 | — | 140 | 250 | 350 | — | — | — | — |
| 011 | — | 190 | 330 | 550 | 270 | 390 | 480 | — |
| 111 | — | 490 | 490 | 620 | 400 | 310 | 450 | 390 |

No other covered masks are reachable in this example because the first missing test is always selected and the only package is AB. At 011 with XY the best path is 140 + 80 + 50 = 270. At 111 with XY, package X then C at Y costs 190 + 160 + 50 = 400. With XZ the path is 190 + 70 + 50 = 310. Follow prior pointers backwards and reverse the offers. The cheapest one-lab baseline is 490. Savings are 180. Limiting visits to one forces 490. A budget of 300 yields a shortfall of 10 on the cheapest feasible plan.

### Check the real implementation

An eligible package may overlap other requested items but cannot include unrequested tests. The algorithm charges the full price. With home collection it excludes labs without homeCharge and adds that charge once per lab on top of any configured travel. Maximum turnaround filters offers. For FASTEST_REPORTS and BALANCED the solver also tries distinct earlier deadlines when a feasible budget exists. This avoids losing faster prefixes to a cheaper slow option. Balanced score is total + 100 times visits + 10 times hours. The final byVisitCount list keeps the cheapest path for each feasible number of labs.

For n tests and m eligible labs, the number of distinct state pairs is at most 2^n times the sum of C(m,j) for j from 0 through min(m,visit limit). Call that upper bound S. With at most b offers for the next test and d deadline runs, transitions cost O(d S b) assuming constant mask and monetary operations. BigInteger actually needs time proportional to the number of machine words for mask operations. Path and state storage is O(S) per search plus choices, masks and output paths. Clearing processed layers releases maps, while prior pointers retain reachable paths. The worst case is exponential. Benchmark real inputs before increasing catalog size.

## 9. Concurrency

| Time | Patient A | Patient B |
|---|---|---|
| 1 | Locks slot 7 | Requests slot 7 and waits |
| 2 | Checks availability, writes rows | Still waiting |
| 3 | Commits and releases lock | Acquires lock |
| 4 | Receives booking | Rechecks, sees occupied, gets 409 |

Two unchecked reads could both say free. Pessimistic write locking serializes the decision. PostgreSQL independently enforces one active booking. Multi-book first locks the patient for retry detection, then locks slots by ascending ID. Both requests acquire 7 before 9, reducing circular waits. Invalid package membership after the first insert throws a runtime exception. The transaction removes the earlier appointment and event too. Idempotency handles a lost HTTP response by finding the previous group. A different body under the same key is a conflict.

## 10. Prescription extraction

Use a PDF containing CBC and an invented unknown word. Text extraction reads the text layer. A scanned picture needs OCR. DocumentReader checks MIME, signature and size, then validates the PDF page count or image dimensions. If a trusted provider is configured and the patient chooses consent, the backend sends raw bytes over HTTPS. Otherwise it uses PDFBox text or MANUAL. No local image OCR engine is installed. Unknown text is withheld. Match confidence describes a dictionary rule, not medical accuracy. The patient can remove a false match and add a missed ID. Only that confirmed list should enter comparison.

## 11. Natural language

In “Tambaram la CBC test 500 kulla venum”, normalization lowercases and converts punctuation to spaces. The area maps to 600045. The budget expression sees 500 kulla. Stop words such as la are removed. The remaining CBC maps to Complete Blood Count through test_aliases. When a PIN is present it is extracted before searching for amounts. Unicode combining marks are preserved so Tamil vowel signs stay with letters. “சர்க்கரை” alone may mean multiple glucose tests. Display the candidate names and ask the user. Frontend speech recognition supplies text. This parser cannot understand every dialect or negation.

## 12. In-app events

Bookings.price locks the price, writes the change and calls Alerts.drop on a decrease. A SQL update returns the matching watches, then an insert creates one event per owner. For cancellations, Alerts.event moves all waiting entries to NOTIFIED and sends availability messages. Transactions include the event rows, so a rollback leaves no phantom message. A unique event key handles duplicates. This is synchronous database work. No queue worker or paid message service is running.

## 13. Passes

Confirmation produces a random CC-prefixed UUID. The app can draw its text as a QR image. Scanning simply recovers the text. Staff must still authenticate and ask the server whether this lab has a matching, confirmed and unexpired appointment. A screenshot alone proves nothing. Do not encode or print patient tests in the QR. Cancel the visit and repeat verification to demonstrate invalidation.

## 14. Shipping the app

Think of an image as a reusable filesystem and launch configuration. A container is one running copy. The Dockerfile compiles with Maven and copies only the JAR to a non-root Java runtime. Local Compose uses a persistent PostgreSQL volume. Supabase mode takes a hosted JDBC URL. Render builds the image from GitHub and supplies PORT. Environment variables keep credentials outside the image. Configure exact CORS origins and use HTTPS. Practice against the local profile first. See the README for commands and migration precautions.

## 15. Files to show

All paths below start at `src/main/java/com/carecompare/`. Open the named method and follow one input through the collaborator column. Tests start at `src/test/java/com/carecompare/`.

| File | Main operation and data | Collaborator and demo |
|---|---|---|
| CareCompare.java | main starts the server | SpringApplication scans beans |
| config/WebConfig.java | chain builds URL rules, decoder checks JWT | Accounts supplies live roles. Show protected review POST |
| config/Limits.java | preHandle checks a rolling window | SecurityContext supplies patient ID. Show Retry-After |
| controller/Api.java | compare turns Request into Comparison | Catalog supplies offers |
| controller/P1Api.java | book receives Profile and Booking | Bookings creates Appointment |
| controller/P2Api.java | extract receives multipart file and consent | DocumentReader then Prescriptions |
| dto/Request.java | Compact constructor defaults missing mode and travel | Show optimizer inputs |
| dto/Offer.java | Lab, test IDs, package and price | Contrast package and single |
| dto/Comparison.java | Recommendation, plan and visit alternatives | Read savings and costs |
| dto/P1.java | Booking and appointment records | Show price snapshots |
| dto/P2.java | Visit, estimate, review and other validated inputs | Demonstrate invalid rating |
| entity/Lab.java | Hibernate maps labs | Show nullable lift and PIN array |
| entity/AppointmentSlot.java | ID, lab and timestamps | SlotRepository locks this row |
| entity/DiagnosticTest.java | Canonical name and alias set | Match CBC |
| repository/LabRepository.java | offers combines individual and package prices | Show active filter |
| repository/TestRepository.java | search loads names and aliases | Try LFT |
| repository/Accounts.java | find returns enabled profile | Show excluded hashes |
| repository/Pricing.java | update persists price and audit | Open price history |
| repository/Schedule.java | book saves item members and amounts | Show old bookings after edits |
| repository/SlotRepository.java | lock takes ID and optional lab | Explain PESSIMISTIC_WRITE |
| repository/Records.java | rows binds parameters and maps SQL labels to JSON keys | Explain database projections |
| service/Auth.java | login checks BCrypt and returns Token | Accounts and Nimbus encoder |
| service/Catalog.java | compare builds verified options | Calls Optimizer |
| optimization/Optimizer.java | solve expands State and reconstructs Path | Show package jump |
| service/Bookings.java | transition checks status after locking | Alerts creates events |
| service/GroupBookings.java | book processes Group and key | Show sorted locks and rollback |
| service/PrescriptionExtractionService.java | extract defines document contract | Substitute another provider |
| service/DocumentReader.java | extract returns method and transient text | PDFBox and HTTP fallback |
| service/DiagnosticTestMatchingService.java | match returns candidates and unknown flags | Catalog aliases and longest phrase |
| service/Prescriptions.java | confirm stores selected IDs | Show patient ownership |
| service/Estimates.java | compare calculates signed savings | Reuses Catalog |
| service/Alerts.java | drop and event insert notifications | Show duplicate suppression |
| service/NaturalSearch.java | parse extracts filters and intent | Matching then optimization |
| service/Community.java | review checks completed appointment, impact aggregates contributions | Show public privacy |
| service/Dashboard.java | analytics aggregates by date | Show method authorization |
| exception/Errors.java | error maps exceptions to problem JSON | Hide SQL details |

Open OptimizerTest for exact costs, P1Test for a single-slot race, P2Test for grouped bookings and service integration, and service/DocumentReaderTest for an offline provider failure.

## 16. Viva practice

1. **Who is the primary user?** A patient comparing a confirmed list of diagnostic tests.

2. **Why start in Chennai?** Five mapped areas make the location and language rules small enough to demonstrate and validate.

3. **What makes the comparison useful?** It includes packages, trips and optional home charges across labs.

4. **Why a monolith?** Booking and event writes can share one transaction and deployment.

5. **Why Java records?** They give DTOs named fields, accessors and value equality with little boilerplate.

6. **Why BigDecimal?** Decimal arithmetic keeps monetary amounts exact with explicit rounding.

7. **What does Maven pin?** The wrapper pins Maven and the POM declares the dependency versions and Java target.

8. **Why Spring Boot?** Auto-configuration starts MVC, validation and persistence with a consistent lifecycle.

9. **What is dependency injection?** Spring supplies the collaborators a class declares in its constructor.

10. **Where is a transaction started?** A call through the service proxy enters the transaction boundary.

11. **Why combine JDBC and JPA?** JPA maps entities and locks slots. JDBC handles PostgreSQL projections and multi-row updates.

12. **Why Flyway?** It orders schema changes and validates applied checksums.

13. **Why does V4 disappear in production?** Only the demo profile includes its migration location.

14. **How many permanent application tables?** Nineteen. V2's temporary catalog disappears on commit.

15. **Why a composite foreign key?** A booking cannot pair a slot with an unrelated lab.

16. **Why index an array?** A GIN index supports PIN containment searches.

17. **What does BCrypt store?** A salted password hash with a work factor.

18. **Can someone read a JWT?** Yes. A signature detects modification, so the payload should contain minimal information.

19. **What happens after expiry?** Authentication returns 401. The client must log in again.

20. **How do roles stay current?** The server loads the enabled profile on every token request.

21. **Can a lab admin set a different lab header?** A conflicting selection is refused and SQL restricts the scope.

22. **Can someone register as super admin?** No. Registration inserts PATIENT regardless of extra fields.

23. **What does CORS protect?** Browser access to cross-origin responses. Authorization still runs on the server.

24. **What limits brute-force attempts?** A rolling login window per remote address. Production needs shared controls across replicas.

25. **What is a bitmask?** A set encoded by bits, with one position per element.

26. **Why use two masks?** One tracks test coverage and another tracks labs already charged.

27. **Why does greedy fail?** The cheapest next item can force extra trips and miss a package.

28. **Why process the first missing test?** Every complete plan needs it. Expanding its offers reduces redundant orderings.

29. **Can a package add an unwanted test?** The optimizer filters packages containing unrequested IDs.

30. **How are report hours combined?** Parallel visits use the maximum selected turnaround.

31. **Why solve at multiple deadlines?** A fast path may cost more than a slow prefix and otherwise get discarded.

32. **What if nothing fits the budget?** Return the cheapest feasible plan with a shortfall.

33. **What if a test has no eligible offer?** Return HTTP 422.

34. **What is the baseline for savings?** The cheapest eligible one-lab plan. A hospital quote uses the entered total separately.

35. **Is DP polynomial here?** No. Both masks can generate exponentially many combinations.

36. **How can this scale?** Pre-filter eligible offers, measure state counts and introduce workload limits before large deployments.

37. **What is a race condition?** Concurrent operations see stale availability and both try to reserve it.

38. **What is the final double-booking safeguard?** The unique slot index over non-cancelled appointments.

39. **Why lock in order?** Consistent ordering reduces cycles between competing transactions.

40. **What happens if booking two fails?** The whole group rolls back, including earlier events.

41. **Why use a retry key?** A client that missed the response can recover the original group.

42. **Does a waitlist guarantee a slot?** No. Everyone waiting is notified and normal locking decides the next booking.

43. **Can one drop send duplicate alerts?** The same price-history event is unique per recipient and type.

44. **What does OCR accuracy mean here?** No clinical accuracy is claimed. Scores are heuristic and confirmation is mandatory.

45. **What if the OCR service fails?** Try local PDF text, otherwise show manual selection.

46. **What is retained after upload?** Catalog matches, selection state and history metadata. No file or raw OCR text is persisted by the application.

47. **Why keep Tamil combining marks?** Removing them can alter the written word.

48. **Why ask about blood sugar?** The catalog contains several distinct glucose tests.

49. **Is voice recorded?** No. Frontend speech-to-text supplies a query string.

50. **Does a missing lift flag mean no lift?** No. Null means unknown.

51. **How is a review validated?** The patient must own a completed visit at the lab and its appointment ID must be unique.

52. **What protects a pass?** An unpredictable identifier, staff authorization and live status and expiry checks.

53. **Who verifies an actual subsidy?** The official program or facility. Demo data cannot determine eligibility.

54. **How is impact estimated?** Divide simulated INR by 500 and round down. This is an illustration only.

55. **Why is historical savings null?** No reliable hospital baseline was persisted for those visits.

56. **What is a possible revenue model?** A transparent lab software subscription could fund operations. No paid ranking or payment processing is implemented.

57. **How would you measure social impact?** With consent, compare actual costs and access outcomes against documented baselines rather than simulation counts.

58. **What would you build next?** Prioritize clinician-reviewed content, privacy controls, monitoring and validated regional vocabulary.

## 17. Live demonstration

**30 seconds.** “A patient may know which tests they need and still have no idea what the whole trip will cost. CareCompare compares packages and journeys across Chennai demo labs. It presents the options in plain language, accepts Tamil text and reserves appointments together. The patient decides what to book.”

**Two minutes.** Use the pitch for the first 30 seconds. Spend 30 seconds comparing three tests with and without travel. Spend 30 seconds filtering by PIN and lift, then show the ambiguity response for a general sugar query. Finish with a confirmed pass and explain why staff must verify it online.

**Five minutes.** Start Swagger and show GET health, tests/search and labs during minute one. In minute two run compare with diagnosticTestIds [1,2,3,4,5,6], varying estimatedTravelCostPerLab between 0 and 150. Read actual plan totals. Open Optimizer.solve. In minute three log in with the demo patient and compare a synthetic hospital quote. In minute four use future slots on different dates at labs 1 and 2 and disjoint tests. POST multi-book twice with the same key. In minute five switch to labadmin, confirm lab 1, check the pass, and show the race test.

**Ten minutes.** Use the five-minute sequence, then add the following.

1. Minute six: upload a synthetic text PDF without external consent. Confirm two IDs. Show MANUAL with a PNG and explain the limitation.
2. Minute seven: create a price watch, change the price as staff, and show the patient's inbox. Inspect Alerts.drop.
3. Minute eight: use a second registered patient to wait for a different booked slot. Cancel the original and show SLOT_AVAILABLE. Display P2Test.race and the V3 index.
4. Minute nine: complete a confirmed visit, submit a rating as the owner and open public reviews. Show that no appointment or patient identifier is returned.
5. Minute ten: open the super dashboard, describe unavailable historical savings, then demonstrate a simulated contribution. State explicitly that no funds moved and no beneficiary count was measured.

Before presenting, prepare fresh future slots, two browser sessions and a synthetic PDF. Never promise a particular cheapest plan after changing demo prices. Use the live numbers and explain how the fees affected the outcome.
