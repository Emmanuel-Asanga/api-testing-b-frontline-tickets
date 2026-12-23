# Frontline Tickets API tests

An automated test suite for the [Frontline Tickets API](https://github.com/Emmanuel-Asanga/spring-web-b-frontline-tickets). It checks the running API over HTTP and never changes its source code.

**[Latest test report](https://emmanuel-asanga.github.io/api-testing-b-frontline-tickets/)**: the newest run on `main`.

[TESTPLAN.md](TESTPLAN.md) defines what is tested, the expected results and the known contract gaps.

**Current state:** all 42 planned scenarios are automated, with a Postman collection for manual exploration and a pipeline that runs on every push. A sample report has not been added yet.

## What you need

Keep both repositories in the same parent folder:

```
SpringBoot/
├── api-testing-b-frontline-tickets/
└── spring-web-b-frontline-tickets/
```

| | With Docker (standard) | Without Docker |
|---|---|---|
| Git and Bash (Git Bash on Windows) | Yes | Yes |
| Docker with Compose | Yes | No |
| JDK 21 or later | No | Yes |
| PostgreSQL | No, version 16 runs in a container | Yes, a local installation |

Maven does not need to be installed for this project: the `mvnw` wrapper downloads the right version. Starting the API without Docker does need Maven, because the API has no wrapper.

The suite is built for Java 21, which is also the version used in Docker.

## Run with Docker

In Bash, from this folder:

```bash
bash scripts/run-in-docker.sh
```

The script starts an empty PostgreSQL 16 database and the API, waits until both are ready, runs the suite, and removes everything afterwards. The pipeline uses the same script.

| File | Responsibility |
|---|---|
| `Dockerfile` | Runs **only the test suite**, against the address in `API_BASE_URL` |
| `docker/api.Dockerfile` | Builds the API from its own, unchanged repository |
| `compose.yaml` | Starts PostgreSQL, the API and the suite in the right order. The suite reaches the API as `http://api:8080`, because `localhost` inside a container is the container itself |
| `scripts/run-in-docker.sh` | Runs all of it, keeps the logs and cleans up |

## Run without Docker

Use a separate database. **Never use `frontline_tickets`**, because the claims created by the tests cannot be deleted, **or `frontline_tickets_test`**, because the API's own tests wipe it.

**1. Create the database once**, using the `frontline` role from the API's setup:

```bash
psql -U postgres -h localhost -c "CREATE DATABASE frontline_tickets_apitest OWNER frontline"
```

**2. Start the API** from the API's folder, `spring-web-b-frontline-tickets`, not from this one. It reads the database password from its own `.env` file.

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

## The tests

| Class | Scenarios |
|---|---|
| `EventApiTest` | EV-01 to EV-11 |
| `TicketTypeApiTest` | TT-01 to TT-13 |
| `ClaimApiTest` | CL-01, CL-02, CL-11 to CL-18 |
| `ClaimRetryTest` | CL-03 to CL-07, including the **retry-safety proof, CL-03** |
| `ClaimSoldOutTest` | CL-08 to CL-10, including the **sold-out proof, CL-08** |

Every test shows its scenario ID in the report. Some scenarios run several times with different values. Shared code is in the `support` package, and the response schemas are in `src/test/resources/schemas`.

## Explore with Postman

1. Start the API as in step 2 of "Run without Docker".
2. Import both files from `postman/`, and select the environment **Frontline Tickets - local**.
3. Run a whole folder, or send its requests from top to bottom: later requests use data created by earlier ones.

To run it from the command line (needs Node.js):

```bash
npx newman@6.2.3 run postman/frontline-tickets.postman_collection.json -e postman/local.postman_environment.json
```

The Java suite is the one that decides whether a release is safe. The collection does not cover simultaneous claims.

## Settings

All settings are environment variables. None are stored in the test code.

| Variable | Default | Purpose |
|---|---|---|
| `API_BASE_URL` | `http://localhost:8081` | Address of the API under test. Port 8081 avoids a development API on 8080 |
| `API_COMMIT_SHA` | Set by `run-in-docker.sh` | API commit being tested, shown in the report. Required by `run-tests.sh` |
| `API_REPO_PATH` | `../spring-web-b-frontline-tickets` | API repository used by `run-in-docker.sh` |
| `API_PORT` | `8081` | Local port of the API while `run-in-docker.sh` runs |

## Results

| Output | Location |
|---|---|
| Allure report: one HTML file, opened with a double-click | `target/allure-report/index.html` |
| Raw Allure results | `target/allure-results/` |
| JUnit results | `target/surefire-reports/` |
| API and PostgreSQL logs (Docker runs) | `target/logs/` |

The report is built even when tests fail. A failed test still makes the script fail.

## Pipeline

`.github/workflows/api-tests.yml` checks out this repository and the public API repository, then runs `scripts/run-in-docker.sh`. It starts:

- on every push to this repository
- on every pull request, where it tests the result of the merge
- every night, against the latest `main` of the API
- by hand, from **Actions > API tests > Run workflow**, against any API branch, tag or commit

A push to the API repository does **not** start it. Run it by hand before releasing an API change.

The run page shows the API commit and the result. Below them are two downloads, kept for 30 days: **allure-report.html**, which opens in any browser, and **test-results-and-logs**. Both are saved even when tests fail, and a failed test always fails the run.

Runs on `main` also publish the report to the [report page](https://emmanuel-asanga.github.io/api-testing-b-frontline-tickets/), including reports with failures. The link never changes, and anyone can open it. If a run stops before the tests start, the page keeps the previous report, so check its date. This needs **Settings > Pages > Source** set to **GitHub Actions**.

## Versions

| Component | Version |
|---|---|
| Java | 21 |
| Maven | 3.9.16 |
| REST Assured and its JSON Schema validator | 6.3.0 |
| JUnit | 5.14.4 |
| Allure Java | 3.1.1 |
| Allure Report (Awesome) | 3.33.0 |
| Allure Maven plugin | 3.2.1 |
| Jackson | 2.22.4 |
| Maven Surefire plugin | 3.5.6 |
| Maven Compiler plugin | 3.15.0 |
| Maven Resources plugin | 3.4.0 |
| PostgreSQL (Docker) | 16 |

REST Assured 6.3.0 and Allure Java 3.1.1 belong together: Allure Java 3.2.0 moves to REST Assured 7. The API uses Java 21 and Spring Boot 4.1.2; the suite shares no libraries with it, because they communicate only over HTTP.
