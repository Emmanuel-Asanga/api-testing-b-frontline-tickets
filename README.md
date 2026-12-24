# Frontline Tickets API tests

An automated test suite for the [Frontline Tickets API](https://github.com/Emmanuel-Asanga/spring-web-b-frontline-tickets), which a small events platform relies on for every ticket sale. A past release let a retried request issue two tickets for one purchase. This project exists to catch such a mistake before it reaches the website.

- **[Latest test report](https://emmanuel-asanga.github.io/api-testing-b-frontline-tickets/)**: the newest run on `main`, readable by anyone
- **[TESTPLAN.md](TESTPLAN.md)**: what is tested, the expected results, and the known contract gaps and defects

## Contents

- [How it fits together](#how-it-fits-together)
- [Run with Docker](#run-with-docker)
- [Run without Docker](#run-without-docker)
- [Configuration](#configuration)
- [Reports](#reports)
- [Pipeline](#pipeline)
- [Postman](#postman)
- [Test note and rationale](#test-note-and-rationale)
- [Technology and versions](#technology-and-versions)

## How it fits together

Two separate repositories, kept in the same parent folder:

```
SpringBoot/
├── api-testing-b-frontline-tickets/    this repository: the tests
└── spring-web-b-frontline-tickets/     the API under test, never changed by this project
```

```bash
git clone https://github.com/Emmanuel-Asanga/api-testing-b-frontline-tickets.git
git clone https://github.com/Emmanuel-Asanga/spring-web-b-frontline-tickets.git
```

The suite talks to the running API over HTTP only. It shares no code with the API and never reads its database.

```
api-testing-b-frontline-tickets/
├── src/test/java/.../apitest/          test classes
│   └── support/                        requests, response checks, test data, cleanup
├── src/test/resources/schemas/         one JSON Schema per response type
├── postman/                            Postman collection and environment
├── sample-report/                      sample Allure report
├── scripts/                            run-in-docker.sh, run-tests.sh
├── docker/api.Dockerfile               builds the API from its own repository
├── Dockerfile                          runs the test suite
├── compose.yaml, compose.ci.yaml       PostgreSQL + API + suite; layer cache for the pipeline
├── .github/workflows/                  api-tests.yml: pipeline; watch-api.yml: looks for new API commits
├── allurerc.json                       report settings
└── TESTPLAN.md
```

| Test class | Scenarios |
|---|---|
| `EventApiTest` | EV-01 to EV-12 |
| `TicketTypeApiTest` | TT-01 to TT-14 |
| `ClaimApiTest` | CL-01, CL-02, CL-11 to CL-18 |
| `ClaimRetryTest` | CL-03 to CL-07, CL-19 and CL-20, including the **retry-safety proof, CL-03** |
| `ClaimSoldOutTest` | CL-08 to CL-10, including the **sold-out proof, CL-08** |
| `OpenApiDocumentTest` | OA-01 and OA-02: the OpenAPI document still contains everything the tests rely on |

The 48 scenarios run as 102 test cases, because some are repeated with different values. Expect 101 to pass and one, TT-14, to be **skipped**: it stands for a known defect in the API and passes by itself once that is fixed.

## Run with Docker

**Needs:** Git, Bash (Git Bash on Windows) and Docker with Compose.

```bash
bash scripts/run-in-docker.sh
```

The script builds the images, starts an empty PostgreSQL 16 database and the API, waits until both are ready, runs the suite, and removes the containers and the database afterwards. The pipeline uses the same script.

| File | Responsibility |
|---|---|
| `Dockerfile` | Runs **only the test suite**, against the address in `API_BASE_URL` |
| `docker/api.Dockerfile` | Builds the API from its own, unchanged repository |
| `compose.yaml` | Starts PostgreSQL, the API and the suite in the right order. The suite reaches the API as `http://api:8080`, because `localhost` inside a container is the container itself |

## Run without Docker

**Needs:** Git, Bash (Git Bash on Windows), JDK 21 or later, Maven to start the API, and a local PostgreSQL with the `frontline` role from the API's setup. The suite itself uses the included Maven wrapper.

**The API must use its own database.** Never use `frontline_tickets`, because the claims created by the tests cannot be deleted, or `frontline_tickets_test`, because the API's own tests wipe it.

**1. Create the database once.** The API creates its tables when it starts.

```bash
psql -U postgres -h localhost -c "CREATE DATABASE frontline_tickets_apitest OWNER frontline"
```

**2. Start the API** from its own folder, not from this one. It reads the database password from its own `.env` file.

PowerShell:

```powershell
cd ..\spring-web-b-frontline-tickets
$env:SERVER_PORT = "8081"
$env:DB_URL = "jdbc:postgresql://localhost:5432/frontline_tickets_apitest"
mvn spring-boot:run
```

These settings last until the PowerShell window is closed, so use a different window for normal API development.

Bash:

```bash
cd ../spring-web-b-frontline-tickets
SERVER_PORT=8081 DB_URL=jdbc:postgresql://localhost:5432/frontline_tickets_apitest mvn spring-boot:run
```

Before running any tests, check that the `Database:` line in the startup output ends in `frontline_tickets_apitest`.

**3. Run the suite** in a separate Bash window, from this folder:

```bash
API_COMMIT_SHA=$(git -C ../spring-web-b-frontline-tickets rev-parse HEAD) bash scripts/run-tests.sh
```

## Configuration

All settings are environment variables. None are stored in the test code, and this repository contains no passwords.

| Variable | Default | Purpose |
|---|---|---|
| `API_BASE_URL` | `http://localhost:8081` | Address of the API under test. Port 8081 avoids a development API on 8080 |
| `API_COMMIT_SHA` | Set by `run-in-docker.sh` | API commit being tested, shown in the report. Required by `run-tests.sh` |
| `API_REPO_PATH` | `../spring-web-b-frontline-tickets` | API repository used by `run-in-docker.sh` |
| `API_PORT` | `8081` | Local port of the API while `run-in-docker.sh` runs |

## Reports

Both scripts build the Allure report automatically, even when tests fail. A failed test still makes the script fail.

| Output | Location |
|---|---|
| Allure report: one HTML file, opened with a double-click | `target/allure-report/index.html` |
| Raw Allure results | `target/allure-results/` |
| JUnit results | `target/surefire-reports/` |
| API and PostgreSQL logs (Docker runs) | `target/logs/` |

Every test shows its scenario ID, why it matters, its result, and the requests and responses behind it. The two key proofs, CL-03 and CL-08, are marked as critical. The report page loads Allure's own Google Analytics script, which this Allure version cannot turn off.

[`sample-report/allure-report.html`](sample-report/allure-report.html) is a generated Allure report, not source code. It comes from a run without failures and is included only as a sample. Download it and open it in a browser, because GitHub shows HTML files as text.

This is how a failure looks. CL-08 ran against a copy of the API whose stock check had been removed on purpose. The API issued a ticket (201) where it should have refused (409):

![CL-08 failing in the Allure report](sample-report/failed-test.png)

## Pipeline

`.github/workflows/api-tests.yml` checks out this repository and the public API repository, then runs `scripts/run-in-docker.sh`. It starts:

- on every push to this repository
- on every pull request, where it tests the result of the merge
- when the API's `main` has a new commit, found by `watch-api.yml`, which is scheduled every 15 minutes
- on a nightly schedule, against the latest `main` of the API, as a backup
- by hand, from **Actions > API tests > Run workflow**, against any API branch, tag or commit

A push to the API repository cannot start it directly, because that repository must not be changed. A new API commit is therefore tested **after** it reaches `main`. GitHub does not guarantee when scheduled runs start and may delay or skip them, so to check for a new commit at once, use **Actions > Watch the API > Run workflow**. To test an API change before it is merged, run **API tests** by hand against its branch.

GitHub pauses scheduled workflows in a public repository after 60 days without activity. They can be switched on again on the **Actions** page.

The run page shows the API commit and the result. Below them are two downloads, kept for 30 days: **allure-report.html**, which opens in any browser, and **test-results-and-logs**. Both are saved even when tests fail, and a failed test always fails the run.

Runs on `main` also publish the report to the [report page](https://emmanuel-asanga.github.io/api-testing-b-frontline-tickets/), including reports with failures. If a run stops before the tests start, the page keeps the previous report, so check its date. This needs **Settings > Pages > Source** set to **GitHub Actions**.

Each time a report is published, GitHub emails the link to the repository owner. The pipeline does this by mentioning the owner in a comment on an issue named **Test reports**, so no email password is stored. The owner needs **Email** switched on for **Participating, @mentions and custom** in their GitHub notification settings.

## Postman

The collection covers all 12 operations and the main scenarios, for exploring the API by hand.

1. Start the API as in step 2 of [Run without Docker](#run-without-docker).
2. Import both files from `postman/`, and select the environment **Frontline Tickets - local**.
3. Run a whole folder, or send its requests from top to bottom: later requests use data created by earlier ones.

To run it from the command line (needs Node.js):

```bash
npx newman@6.2.3 run postman/frontline-tickets.postman_collection.json -e postman/local.postman_environment.json
```

## Test note and rationale

**What the suite proves.** The API does not report how many tickets were sold, and a correct status code alone would not show a duplicate. CL-03 and CL-08 therefore use the capacity as the counter. In CL-03, buyer A claims one of two tickets and retries three times; buyer B can get the other only if the retries issued nothing. In CL-08, a refused claim is followed by one extra ticket; the next buyer can get it only if the refused claim was not stored. [TESTPLAN.md](TESTPLAN.md) has the exact steps.

**Main decisions**

| Decision | Reason |
|---|---|
| Test over HTTP, without reading the database | Checks what the website sees, and keeps working if the API's internals change |
| Each test creates its own event | Tests cannot affect each other and can run in any order |
| Schemas require every promised field and allow others | New fields for Standard and VIP tickets do not break the tests |
| Tests expect the observed behaviour where it differs from the OpenAPI document | The gaps are recorded in the plan, instead of leaving the pipeline permanently red |
| One script for local and pipeline runs | A problem in the pipeline can be reproduced locally |

**What was found**

- One API defect, **G6**: a `capacity` of `1.5` is accepted and saved as `1`. TT-14 tests it and is reported as skipped until the API is fixed.
- Six differences between the OpenAPI document and the API, **G1 to G5 and G7**. The tests expect what the API really does. One detail is recorded but not tested: a `Z` at the end of `startsAt` is silently dropped (G3), and the correct result has not been agreed.

[TESTPLAN.md](TESTPLAN.md), section 11, has the details.

**Can the tests fail?** The suite was run against 19 copies of the API, each with one deliberate defect, such as no retry check, no stock check or no row lock. All 19 are caught. The copy without a row lock oversells only when claims overlap, so CL-09 repeats the race ten times: it caught that copy in 20 out of 20 runs. A copy with extra response fields passed, as intended. The pipeline was checked the same way:

- [Runs on `main`](https://github.com/Emmanuel-Asanga/api-testing-b-frontline-tickets/actions/workflows/api-tests.yml?query=branch%3Amain): the newest results, with only the known defect skipped
- [Deliberately failing run](https://github.com/Emmanuel-Asanga/api-testing-b-frontline-tickets/actions/runs/51292777207): one wrong expectation in CL-08 turned the whole run red

**Limits**

- Simultaneous claims (CL-05, CL-09) depend on timing. They pass on a correct API, but cannot guarantee catching every timing defect, even with the ten rounds of CL-09.
- The proofs rely on the API's own stock count.
- The exact moment sales close at an event's start is not tested, because the suite cannot control the API's clock.
- Load, security and the website itself are out of scope.

## Technology and versions

| Component | Version | Purpose |
|---|---|---|
| Java | 21 | Language level of the suite, and the version used in Docker |
| Maven | 3.9.16 | Build |
| REST Assured and its JSON Schema validator | 6.3.0 | Send requests and check responses |
| JUnit | 5.14.4 | Run the tests |
| Allure Java | 3.1.1 | Record results, requests and responses |
| Allure Report (Awesome) | 3.33.0 | Build the report |
| Allure Maven plugin | 3.2.1 | Run Allure Report from Maven |
| Jackson | 2.22.4 | Write request bodies and read the OpenAPI document |
| Maven Surefire, Compiler, Resources plugins | 3.5.6, 3.15.0, 3.4.0 | Test, compile, copy resources |
| PostgreSQL | 16 in Docker | Disposable database for the API. Local runs have also passed on 18.7 |

REST Assured 6.3.0 and Allure Java 3.1.1 belong together: Allure Java 3.2.0 moves to REST Assured 7.
