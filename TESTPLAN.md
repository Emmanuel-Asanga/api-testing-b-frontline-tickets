# API Test Plan: Frontline Tickets

## 1. Introduction

**Purpose.** Frontline Tickets sells event tickets through a REST API that its website relies on for every sale. A past release let a retried request issue two tickets for one purchase. This project adds an automated suite that detects such regressions before a release.

**System under test.** The Frontline Tickets API ([spring-web-b-frontline-tickets](https://github.com/Emmanuel-Asanga/spring-web-b-frontline-tickets)), a Spring Boot application backed by PostgreSQL. This plan was written against commit `7035eb2`. The application is tested over HTTP and its source is never changed to make a test pass.

**Objectives.**

1. Prove that a retried claim never issues a second ticket (**CL-03**).
2. Prove that a sold-out event is rejected and never oversold (**CL-08**).
3. Verify every endpoint against its contract: status, headers and body, for success and error responses.

**Basis.** Expected results come from the API's OpenAPI document (`GET /v3/api-docs`), its source code, and manual requests to the running API. Where they disagree, section 11.1 records the contract gap and the agreed test expectation, and section 11.2 reports behaviour considered an API defect.

**Terms.** This plan keeps four things separate:

| Term | Meaning |
|---|---|
| OpenAPI requirement | What the API's OpenAPI document states |
| Observed behaviour | What the running API was seen to do at commit `7035eb2` |
| Agreed test expectation | The result the tests assert |
| Reported defect | Behaviour judged to be wrong in the API and reported for correction |

## 2. Scope

**In scope**

- All 12 operations on events, ticket types and claims (section 4)
- Validation, unknown resources, conflicts, retry safety, sold-out rejection and simultaneous claims
- Response status, headers and body structure
- Removed or changed parts of the OpenAPI document

**Out of scope**

- Load and performance testing, security testing and the website's user interface
- Authentication and payment, which the API does not have
- Direct database checks: the suite uses only the public API
- The exact moment sales close at an event's start time, because the suite cannot control the API's clock

## 3. Test environment and tools

| Tool | Use |
|---|---|
| Java 21 | Runs the API and the suite |
| Maven | Builds the project and runs the suite |
| REST Assured | Sends requests and checks responses |
| JUnit 5 | Runs and organises the tests |
| PostgreSQL 16 (Docker container) | Standard environment: separate, disposable database for the API under test; not the developer's local database |
| PostgreSQL 18.7 (local installation) | Additional development environment, for running the suite without Docker |
| Postman | Manual exploration and a companion collection |
| Docker | Packages the suite so it runs the same way everywhere |
| GitHub Actions | Runs the suite automatically |
| Allure | Produces the readable test report |

PostgreSQL 16 is the baseline for test results, locally and in the pipeline. A local PostgreSQL 18.7 run uses its own database, `frontline_tickets_apitest`, and is for development only.

Exact dependency versions are pinned in `pom.xml` and listed in the README.

## 4. API endpoint coverage

The Success and Errors columns list the statuses stated in the OpenAPI document.

| Method | Path | Purpose | Success | Errors | Scenarios |
|---|---|---|---|---|---|
| GET | `/api/events` | List events | 200 | none documented | EV-01 |
| POST | `/api/events` | Add an event | 201 + `Location` | 400 | EV-03, EV-06, EV-10, EV-12 |
| GET | `/api/events/{id}` | Read an event | 200 | 400, 404 | EV-02, EV-05, EV-08, EV-09 |
| PUT | `/api/events/{id}` | Replace an event | 200 | 400, 404 | EV-04, EV-07 to EV-10 |
| DELETE | `/api/events/{id}` | Remove an event and its ticket types | 204 | 400, 404 | EV-05, EV-08, EV-09, EV-11 |
| GET | `/api/events/{eventId}/ticket-types` | List an event's ticket types | 200 | 400, 404 | TT-01, TT-08, TT-10, TT-13 |
| POST | `/api/events/{eventId}/ticket-types` | Add a ticket type | 201 + `Location` | 400, 404 | TT-03, TT-06, TT-08, TT-10 to TT-12, TT-14 |
| GET | `/api/events/{eventId}/ticket-types/{id}` | Read a ticket type | 200 | 400, 404 | TT-02, TT-05, TT-08 to TT-10 |
| PUT | `/api/events/{eventId}/ticket-types/{id}` | Replace a ticket type | 200 | 400, 404 | TT-04, TT-07 to TT-11, CL-10 |
| DELETE | `/api/events/{eventId}/ticket-types/{id}` | Remove a ticket type | 204 | 400, 404 | TT-05, TT-08 to TT-10 |
| POST | `/api/events/{eventId}/ticket-types/{ticketTypeId}/claims` | Claim one ticket | 201 + `Location` | 400, 404, 409 | CL-01, CL-03 to CL-16, CL-19, CL-20 |
| GET | `/api/claims/{claimId}` | Read a claim | 200 | 400, 404 | CL-02, CL-17, CL-18 |

Claims cannot be changed or deleted through the API, so PUT and DELETE are covered on events and ticket types.

**Valid requests**

```
POST /api/events
{ "name": "Harbour Jazz", "venue": "Accra Arena", "startsAt": "<future date>T18:00:00" }

POST /api/events/{eventId}/ticket-types
{ "name": "Standard", "price": 150.00, "capacity": 2 }

POST /api/events/{eventId}/ticket-types/{ticketTypeId}/claims
Idempotency-Key: <new UUID>
{ "buyerName": "Ama Mensah", "buyerEmail": "ama@example.com" }
```

**Validation rules (observed behaviour)**

G1, G3, G6 and G7 in section 11 record where these differ from the OpenAPI document.

- Event: `name` and `venue` not blank; `startsAt` required, as a local date and time without a time zone (G3)
- Ticket type: `name` not blank; `price` required, 0 or more; `capacity` required, 1 or more (G1); a fractional `capacity` such as `1.5` was accepted and stored as `1` (G6)
- Claim: `buyerName` and `buyerEmail` not blank (G7); `buyerName` up to 100 characters; `buyerEmail` a valid address, up to 254 characters; `Idempotency-Key` header required, not blank, up to 255 characters

## 5. Test scenarios

Expected results are the agreed test expectations. A reference such as (G2) marks one that differs from the OpenAPI document; see section 11.1. G3, G4 and G5 apply to many scenarios, so they are not marked on each one. Each automated test carries its scenario ID in its name. `ApiError` and "basic error" are the two error bodies defined in section 8.

### Events

| ID | Scenario | Expected result | Regression detected |
|---|---|---|---|
| EV-01 | List after creating two events | 200; both present, in id order | Missing events or wrong order |
| EV-02 | Read an event | 200; values match those sent | Wrong record or lost field |
| EV-03 | Create an event, then follow `Location` | 201; `Location` returns the event | Event not saved or broken link |
| EV-04 | Replace every field, then read | 200; new values saved | Update answered but not saved |
| EV-05 | Delete an event, then read it | 204 with no body, then 404 | Delete has no effect |
| EV-06 | Create with missing or blank fields | 400 `ApiError` naming each field | Validation removed |
| EV-07 | Update with invalid fields, then read | 400 `ApiError`; event unchanged | Invalid data overwrites valid data |
| EV-08 | GET, PUT and DELETE an unknown event | 404 `ApiError` | Server error, or PUT creates a record |
| EV-09 | GET, PUT and DELETE with a non-numeric id | 400 basic error (G2 for PUT) | Invalid id causes a server error |
| EV-10 | POST and PUT malformed JSON | 400 basic error (G2) | Unreadable body causes a server error |
| EV-11 | Delete an event that has ticket types | 204; its ticket types return 404 | Orphaned ticket types |
| EV-12 | Create with a time zone offset in `startsAt`, such as `+02:00` | 400 basic error (G3) | Start time misread as another time |

### Ticket types

| ID | Scenario | Expected result | Regression detected |
|---|---|---|---|
| TT-01 | List ticket types when two events have them | 200; only the requested event's types | Types leak between events |
| TT-02 | Read a ticket type | 200; values match those sent | Wrong price or capacity |
| TT-03 | Create a ticket type, then follow `Location` | 201; `Location` returns the ticket type | Not saved or broken link |
| TT-04 | Replace every field, then read | 200; new values saved | Update answered but not saved |
| TT-05 | Delete a ticket type, then read it | 204 with no body, then 404 | Delete has no effect |
| TT-06 | Create with blank name, missing or negative price, or capacity 0 | 400 `ApiError` naming each field | Negative prices or empty stock allowed |
| TT-07 | Update with invalid fields, then read | 400 `ApiError`; ticket type unchanged | Invalid data overwrites valid data |
| TT-08 | Every operation with an unknown event; GET, PUT and DELETE with an unknown ticket type | 404 `ApiError` | Existence check removed |
| TT-09 | GET, PUT and DELETE a ticket type through a different event | 404 `ApiError`; ticket type unchanged | One event changes another's tickets |
| TT-10 | Non-numeric event or ticket type id | 400 basic error (G2 for POST and PUT) | Invalid id causes a server error |
| TT-11 | POST and PUT with malformed JSON or without `capacity` | 400 basic error (G1, G2) | Error behaviour changes unnoticed |
| TT-12 | Create with price 0 and capacity 1 | 201 | Lowest valid values refused |
| TT-13 | List ticket types for an event with none | 200; empty array | Empty list treated as not found |
| TT-14 | Create with a `capacity` of `1.5` | 400; skipped while defect G6 exists (section 11.2) | Capacity changed without warning |

### Claims

| ID | Scenario | Expected result | Regression detected |
|---|---|---|---|
| CL-01 | Claim an available ticket | 201; complete claim, `Location`, no `Idempotent-Replayed` | Wrong event, price or buyer on a ticket |
| CL-02 | Read the claim through its `Location` | 200; same values as the claim response | Claim answered but not saved |
| **CL-03** | **Retry the same claim** | **Section 6** | **Duplicate tickets** |
| CL-04 | Retry a successful claim after the tickets sell out | 201; original claim | Ticket holder told "sold out" |
| CL-05 | Send 20 identical claims at once (capacity 2) | All 201 with one claim id; one ticket left | Duplicates when requests overlap |
| CL-06 | Reuse a key with a different buyer, or for a different ticket type | 409 `ApiError` about the key; no ticket used | Buyer receives another buyer's ticket, or the wrong ticket |
| CL-07 | Same buyer claims again with a new key | 201; a different claim | Genuine second purchase blocked |
| **CL-08** | **Claim a sold-out ticket** | **Section 7** | **Overselling** |
| CL-09 | 20 buyers claim 3 tickets at once, in 10 rounds with new tickets | In every round, exactly 3 receive 201 and 17 receive 409 | Overselling when requests overlap |
| CL-10 | Lower capacity below the tickets issued, then claim | 409 `ApiError`, sold out | Changing capacity resets the count |
| CL-11 | Claim for an event that has started | 409 `ApiError`, event started | Tickets sold for past events |
| CL-12 | Send invalid buyer details, then a valid claim for the last ticket | 400 `ApiError` naming each field (G7 for empty values), then 201 | Refused request uses a ticket |
| CL-13 | Name of 100 and 101 characters; email of 254 and 255 | 201 at the limit, 400 above it | Wrong length limits |
| CL-14 | Key missing, blank or 256 characters; key of 255 characters | 400 `ApiError` naming the header; 201 at 255 | Claims accepted without retry protection |
| CL-15 | Malformed JSON; non-numeric event or ticket type id | 400 `ApiError` | Claim error contract broken |
| CL-16 | Unknown event, unknown ticket type, or another event's ticket type | 404 `ApiError` | Ticket issued for the wrong event |
| CL-17 | Read an unknown claim; read with a non-numeric id | 404 `ApiError`; 400 `ApiError` | Lookup causes a server error |
| CL-18 | Edit, then delete, the event and ticket type of a claim | Claim still returns its original values | Purchase history lost |
| CL-19 | Send a refused claim again with the same key, once a ticket is available | 409 sold out, then 201 | Buyer blocked by an earlier refusal |
| CL-20 | Retry a successful claim after its ticket type is deleted | 201; original claim | Ticket holder told "not found" |

### OpenAPI document

| ID | Scenario | Expected result | Regression detected |
|---|---|---|---|
| OA-01 | Compare the documented operations and statuses with section 4 | All still documented | Operation or status removed or renamed |
| OA-02 | Compare the documented response fields with section 8 | All still documented, with the same type | Field removed, renamed or retyped |

Additions do not break clients, so they do not fail these tests. They are attached to the report, as a reminder that they have no tests yet.

**Execution notes**

- The API validates the body before it checks the key or whether the resource exists. Send an otherwise valid request when testing 404 responses and key errors.
- Simultaneous tests start their requests together using thread coordination, not timed waits. They always hold for a correct API, but cannot guarantee catching every timing defect.

## 6. Retry-safe claim test (CL-03)

**Mechanism.** The API requires an `Idempotency-Key` header. Repeating a request with the same key and the same details returns the original claim. A new key is treated as a new purchase.

**Procedure**

1. Create a future event with one ticket type of **capacity 2**.
2. Buyer A claims a ticket with a new key. Expect 201 and record the body and `Location`.
3. Buyer A sends the identical request, with the same key, three more times.
4. For each retry, expect 201, the header `Idempotent-Replayed: true`, and the same `Location` and claim values as step 2.
5. Buyer B claims with a new key. Expect **201**.
6. Buyer C claims with a new key. Expect **409**, sold out.

**Proof.** The API does not expose a count of tickets sold, so steps 5 and 6 measure it. With capacity 2, buyer B can succeed only if buyer A's four requests issued one ticket. Buyer C's refusal shows the capacity is then used up.

**Defect detected.** If the API stopped recognising the repeated key, a retry would issue a second ticket. The retry would return a different claim and buyer B would be refused.

## 7. Sold-out rejection test (CL-08)

**Definition.** Capacity belongs to the ticket type, not the event. In this plan, a sold-out event is one whose only ticket type has no tickets left.

**Procedure**

1. Create a future event with one ticket type of **capacity 1**.
2. Buyer A claims the ticket. Expect 201.
3. Buyer B claims with a new key. Expect **409** with an `ApiError` body: `status` 409, `error` "Conflict", a `message` saying the ticket type is sold out, and empty `fields`. Expect no `Location` header.
4. Raise the capacity to 2 with `PUT /api/events/{eventId}/ticket-types/{id}`. Expect 200.
5. Buyer C claims with a new key. Expect **201**.
6. Buyer D claims with a new key. Expect **409**, sold out.

**Proof.** If buyer B's refused request had still been stored, both places would be taken and buyer C would be refused.

**Defect detected.** A missing or incorrect stock check would issue a ticket to buyer B. A check made after saving would refuse buyer B but fail at step 5.

**Limit of both proofs.** They rely on the API's own stock count. That count was compared with the database during analysis and matched; the suite itself does not read the database.

## 8. Response validation

| Aspect | Check |
|---|---|
| Status | Exact code |
| `Content-Type` | `application/json` whenever a body is returned; 204 responses have no body |
| `Location` | Present on every 201; ends with the path of the new resource and returns it when followed |
| `Idempotent-Replayed` | `true` on a retry; absent on a first claim |
| Structure | JSON Schema for each response type |
| Values | Compared with the data sent; prices compared as numbers |
| Generated values | Format only: `ticketReference` is `FT-` and 8 characters; `claimedAt` is a UTC timestamp |

**Response bodies**

The OpenAPI document lists these fields, except for the basic error, but marks none as required. Requiring them all is an agreed test expectation (G4).

| Body | Required fields |
|---|---|
| Event | `id`, `name`, `venue`, `startsAt` |
| Ticket type | `id`, `eventId`, `name`, `price`, `capacity` |
| Claim | `id`, `ticketReference`, `status`, `eventId`, `eventName`, `ticketTypeId`, `ticketTypeName`, `price`, `buyerName`, `buyerEmail`, `claimedAt` |
| `ApiError` | `timestamp`, `status`, `error`, `message`, `fields` (an object mapping each invalid field to its problem; empty when no field is at fault) |
| Basic error | `timestamp`, `status`, `error`, `path` |

- For validation errors, tests check which fields are named, not the exact wording.
- 409 has three causes (sold out, event started, key reused), so tests also check a key phrase in `message`.

**Future fields.** Standard and VIP tickets may add response fields. The schemas require and type-check every field listed above and allow others. No test compares a whole raw payload.

## 9. Test data and execution

- **Setup.** Each test creates its own events and ticket types through the API. Events start one year after the test runs, except in CL-11, which uses a past date.
- **Independence.** Tests share no data, use a new UUID for each purchase, never use the API's starter events, and can run in any order. List tests look for their own records, not a total.
- **Unknown resources.** Create an event or ticket type, delete it, and use its id. For claims, use `9223372036854775807`.
- **Cleanup.** Each test deletes its events, which also removes their ticket types. Claims cannot be deleted, so the API under test must use a **separate, disposable database**, never a development one.
- **Configuration.** The API's address is supplied to the suite through the `API_BASE_URL` environment variable, with `http://localhost:8081` as the default. The API reads its own connection from `DB_URL`, `DB_USERNAME` and `DB_PASSWORD`, and creates its tables and starter data at startup. No credentials are stored in this repository.
- **Execution.** Start PostgreSQL with an empty database, start the API, wait until `GET /api/events` returns 200, then run the suite with Maven. Scripts do this in the same way locally and in the pipeline; the README gives the exact commands.

## 10. CI/CD and reporting

- **Docker.** A Dockerfile packages the suite so that it can run against any reachable API address. Docker Compose starts PostgreSQL and the API for it.
- **GitHub Actions.** On every push and pull request, the workflow checks out this repository and the public API repository, records the exact API commit SHA, starts PostgreSQL, builds and starts the API, waits until it is ready, and runs the suite. Any test failure fails the build.
- **Traceability.** The pipeline tests the latest `main` branch of the API. Every run shows the tested API commit SHA in the workflow output and the Allure report, so each result can be traced to one version.
- **Artifacts.** Test results, logs and the Allure report are published for every run, including failed runs. The report of the latest run on `main` is also published as a web page on GitHub Pages, and its link is emailed to the repository owner.
- **Allure.** The report is generated automatically and shows the name, purpose and status of every scenario, with failure details and the requests and responses behind it. A sample is in `sample-report/`.

**New API versions.** A push to the API repository cannot start this workflow directly, because that repository must not be changed. A second workflow, scheduled every 15 minutes, looks at the API's `main` branch and starts the tests when it finds a new commit. A nightly run is a backup. GitHub may delay or skip scheduled runs, so both workflows can also be started by hand.

**Limitation.** A regression in the API is found after it reaches `main`, not before. To test a change before it is merged, the workflow can be run by hand against its branch.

## 11. Contract gaps, defects and assumptions

### 11.1 Contract gaps

In each case below, the API's observed behaviour contradicts its OpenAPI document or is not fully described by it. The tests assert the agreed expectation. **A passing test here does not mean that the API complies with its OpenAPI document**; the gap stays open until the document or the API is corrected.

| ID | OpenAPI requirement | Observed behaviour | Agreed test expectation |
|---|---|---|---|
| G1 | `capacity` is optional | 400 when it is missing | 400 |
| G2 | The 400 body for event and ticket type POST and PUT is an `ApiError` | Basic error for malformed JSON, a non-numeric id or a missing `capacity`; `ApiError` for failed validation | Basic error in those three cases; `ApiError` for failed validation |
| G3 | `startsAt` is a `date-time`, which requires a time zone | Local date and time, without a time zone; `+02:00` is refused | Local date and time, without a time zone; 400 for `+02:00` |
| G4 | No response field is marked as required | Every documented field was returned | Every documented field is required |
| G5 | Success content type for events and ticket types is `*/*` | `application/json` | `application/json` |
| G7 | `buyerName` and `buyerEmail` may be empty (`minLength` 0) | 400 when empty | 400 |

**G2 note.** The endpoint descriptions in the OpenAPI document mention the basic error for malformed JSON and non-numeric ids, but the response schema does not. The missing `capacity` case is not described at all.

**G3 detail.** The OpenAPI document declares `startsAt` with the format `date-time`. That format (RFC 3339) requires a time zone, for example `2030-01-01T10:00:00Z`.

| Value sent as `startsAt` | Observed behaviour |
|---|---|
| `2030-01-01T10:00:00` | 201; returned unchanged, without a time zone |
| `2030-01-01T10:00:00+02:00` | 400 basic error |
| `2030-01-01T10:00:00Z` | 201; the `Z` is discarded and `2030-01-01T10:00:00` is returned |

A client that follows the OpenAPI document can therefore have a valid value rejected, or its time zone silently dropped. The tests send and expect local values, and EV-12 checks that an offset is refused. The `Z` form is recorded here but not tested, because the correct result has not been agreed. Responses carry local values, so the response schema does not use the `date-time` format for this field.

### 11.2 Reported defects

**G6: a fractional `capacity` is accepted and silently changed**

| Aspect | Detail |
|---|---|
| OpenAPI requirement | `capacity` is an `integer` with a minimum of 1 |
| Request | `POST /api/events/{eventId}/ticket-types` with `{"name":"S","price":10.5,"capacity":1.5}` |
| Observed behaviour | 201 with `"capacity":1`; listing the event's ticket types afterwards also returned 1 |
| Behaviour expected of the API | 400, because `1.5` is not an integer |
| Impact | An event can go on sale with fewer tickets than entered, with no warning |
| Status | Open; observed at commit `7035eb2` |
| Automated test | **TT-14** expects 400. While the API still saves `1.5` as `1`, the test is reported as skipped, with the defect as the reason, so the defect stays visible without failing every run. Once the API is corrected, the test passes without any change. Any other response fails it |

### 11.3 Assumptions

- CL-20 is agreed from the API's source code and observed behaviour. The OpenAPI document promises that a retry returns the original claim, but does not mention a deleted ticket type.
- If a test reveals another genuine API defect, it is reported in section 11.2 and the test is not weakened to pass.
- Observed behaviour was recorded at commit `7035eb2`. A later commit on `main` may behave differently; a resulting test failure is investigated before any expectation is changed.
