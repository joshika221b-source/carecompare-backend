# CareCompare P2 handoff

The backend exposes [60 HTTP operations](README.md#frontend-api-contract--60-operations). Use the [access matrix](README.md#start-here) to choose accounts and the [JavaScript client](README.md#javascript-integration) to connect the frontend. The [learning guide](LEARNING_GUIDE.md#17-live-demonstration) ends with a timed presentation.

| Capability | Implementation and scope |
|---|---|
| V5 and V6 | Eight new tables, 19 total, reference data and fictional Chennai coverage. V4 only under demo |
| Scanner | MIME and content validation, bounded PDFBox and image input, consent-gated HTTPS OCR, manual fallback and ownership checks |
| Estimates | Shared matcher and optimizer, signed savings, fee breakdown and clarification before comparing incomplete input |
| Group reservations | Ordered pessimistic locks, retry identity, rollback, common UUID and booking snapshots |
| Passes | Opaque QR-ready text, lab-scoped verification and live expiry/status checks |
| Explanations | Five MedlinePlus references. Explicit unavailable response elsewhere |
| Alerts | One-shot price thresholds, cancellation broadcasts and transaction-linked inbox |
| Search | English, selected Tamil and transliterated phrases, explicit uncertainty, accessibility and coverage filters |
| Assistance | One official program reference, four fictional examples and simulated contributions only |
| Administration | Current roles, scoped lab operations, global verification, users, date-filtered activity and aggregates |
| Reviews | Completed visits only, unique appointment, public alias and rating distribution |
| Security | Specific HTTP methods, restricted default origins, bounded rolling limits, generic errors, demo account isolation |
| Operations | Java 21 Docker image definition, local and Supabase profiles, Render instructions, executable Maven project |

## File inventory

Paths in the following lists are relative to src/main/java/com/carecompare unless specified. All Java names have the .java extension.

**Created**

* config/Limits, controller/P2Api, dto/P2, repository/Records
* service/Alerts, Community, Dashboard, DiagnosticTestMatchingService, DocumentReader, Estimates, GroupBookings, NaturalSearch, PrescriptionExtractionService and Prescriptions
* src/main/resources/db/advanced/V5__advanced_healthcare_features.sql and V6__chennai_demo_and_reference_data.sql
* src/test/java/com/carecompare/P2Test.java and service/DocumentReaderTest.java, src/test/resources/application-demo.properties
* Dockerfile, docker-compose.yml, .dockerignore, LEARNING_GUIDE.md and this handoff

**Updated**

* config/WebConfig, controller/Api, entity/Lab, exception/Errors, repository/Accounts, repository/LabRepository, service/Bookings and service/Catalog
* src/main/resources/application.yml and application-demo.yml
* .env.example, pom.xml and README.md

Apache PDFBox 3.0.6 is the only new direct Maven dependency. It extracts the embedded text layer without an OCR key. Camera capture, speech-to-text and QR drawing belong in the frontend.

## Security and deployment review

* [x] Public review GET and protected POST use separate rules. Profile and lab assignment come from the authenticated account.
* [x] Prescription files and unmatched text are absent from application tables. External transfer requires an opt-in. Staff verification requires a live pass for their lab.
* [x] V1–V4 and the two original test files were compared against the source snapshot. No changes were made to .env or frontend files.
* [x] Test setup uses a temporary PostgreSQL process. No migration was run on live infrastructure.
* [ ] Verify both Docker profiles and image build on a Docker host. Set a local database password and an independent JWT secret.
* [ ] Validate SSL, least privilege, migration permissions, CORS and health checks in staging. Confirm the deployment profile excludes demo accounts.
* [ ] Before clinical use, review content, retention, provider consent, upload isolation, public comment moderation, proxy trust, distributed rate controls and optimizer resource limits.

See [configuration and run instructions](README.md#start-here) and [container commands](README.md#docker-supabase-and-render). For the hackathon use a dedicated local demo database. Show search and comparison first, then prescription confirmation, group booking and pass verification, followed by alerts, reviews and the simulation dashboard.


## Verification record

The full offline Maven test run on 22 December 2026 finished successfully. The host JDK was 25.0.2 with compilation targeting Java 21. Embedded PostgreSQL was isolated from Supabase.

| Suite | Run | Passed | Failures | Errors | Skipped |
|---|---:|---:|---:|---:|---:|
| OptimizerTest | 6 | 6 | 0 | 0 | 0 |
| P1Test | 8 | 8 | 0 | 0 | 0 |
| P2Test | 13 | 13 | 0 | 0 | 0 |
| DocumentReaderTest | 1 | 1 | 0 | 0 | 0 |
| Total | 28 | 28 | 0 | 0 | 0 |

The original baseline attempt passed the optimizer tests but Windows prevented the database launcher from starting in the sandbox. All original tests subsequently passed on the expanded backend. File hashes match for both original test classes and the four original SQL migrations. Git metadata was absent, so the comparison used a pre-change source snapshot. No commit or deployment was made.

Coverage includes Spring startup in the test context, Swagger HTML and OpenAPI access, public and protected routes, clean migration, V4 upgrade, concurrency and rollback. The OCR failure test uses an injected transport. The Docker CLI was unavailable. Neither Docker image execution nor Render and hosted database connectivity was tested.

Both offline Maven test and clean package finished successfully. The clean package lifecycle reran all 28 tests in 92 seconds and produced target/carecompare-0.1.0.jar. Standalone clean test approval timed out. SnakeYAML parsed the Compose file and found all three services. Docker-specific validation is still pending.
