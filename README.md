# QueryForge

**An interactive PostgreSQL performance lab:** run a real query, add an index, and see what changed in the execution plan.

**[Try the live demo](https://queryforge-2zxo.onrender.com/)** · [Explore the challenges](#the-challenges) · [Run locally](#quick-start-windows-11)

Pick a curated challenge and compare the same parameterized query before and after an index. QueryForge shows PostgreSQL's actual plan tree, rows examined estimate, buffer activity, three measured samples, and median execution time.

### Try it in 30 seconds

1. Open the [live demo](https://queryforge-2zxo.onrender.com/).
2. Choose **Find one customer's orders** and inspect its table scan and index-assisted plan.
3. Switch to another challenge to see how a different query shape calls for a different index.

The hosted demo runs on Render and Neon free plans. Render may take about a minute to wake after inactivity. The repository contains the Java 21 / Spring Boot API, React / TypeScript UI, PostgreSQL seed data, Docker Compose setup, and deployment configuration.

![QueryForge scaling experiment comparing indexed and baseline lookups](docs/queryforge-scaling.webp)

*Scaling results from a local PostgreSQL 17 run. Your timings may differ.*

> QueryForge is a teaching tool, not a benchmark suite. An index is an option for the planner, not a promise of a speedup. Real measurements vary with data, cache state, hardware, PostgreSQL version, and planner decisions.

## Quick start (Windows 11)

**Only Docker Desktop with Docker Compose v2 is required for the one-command setup.** Maven and Node.js are needed only for native development outside Docker.

1. Install and start [Docker Desktop for Windows](https://docs.docker.com/desktop/setup/install/windows-install/) with the WSL 2 backend enabled.
2. Open PowerShell in the cloned `QueryForge` directory.
3. Copy the example environment file and start the stack:

```powershell
Copy-Item .env.example .env

docker compose up --build -d
```

4. Check that the services are healthy, then open the app:

```powershell
docker compose ps
Start-Process "http://localhost:5173"
```

The first database initialization inserts **732,000 deterministic rows** across four tables and runs `ANALYZE`. The initial Docker build downloads the public Maven/npm base dependencies; no paid service, API key, credit card, or cloud account is used by the application.

### Useful commands

```powershell
# Follow service logs
docker compose logs -f db backend frontend

# Stop the services (keep the database volume)
docker compose down

# Start again without rebuilding
docker compose up -d

# Rebuild after source changes
docker compose up --build -d

# Reset the database and all challenge-created indexes (DELETES the local volume)
docker compose down -v
docker compose up --build -d
```

The UI is served at `http://localhost:5173`; the API is available at `http://localhost:8080/api`; PostgreSQL is bound to `127.0.0.1:5432`. The three host ports can be changed in `.env`. All services are published on loopback only by default.

## What is included

- Eleven fixed, read-only SQL challenges with bound parameters.
- Four deterministic synthetic tables (`customers`, `products`, `orders`, `activity_events`) with a combined 732,000 rows.
- Before/after `EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)` plans.
- A server-side allowlist of query text, parameters, table names, and index DDL. The browser submits only a challenge ID.
- An interactive plan tree with scan/index node labels, estimated versus actual rows, execution and planning time, approximate rows examined, rows returned, shared buffer blocks, and three measured timing samples.
- Index creation elapsed time and physical storage bytes from PostgreSQL, shown separately from query execution.
- Absolute execution-time reduction, percentage change, and baseline-to-indexed speedup ratio. An indexed query is not assumed to be faster.
- A small measured-sample bar chart, browser-local recent run history, prediction quiz, and JSON/CSV comparison exports.
- One unreported warm-up execution and three measured runs per phase; the displayed time is the median.
- A compact glossary and loading/error states.
- Unit tests for catalog SQL safety, plan parsing, admission behavior, and benchmark metric calculations.
- PostgreSQL 17 Testcontainers integration tests for advisory lock scope, transaction timeout, transactional DDL rollback, and index cleanup.

### The challenges

| # | Challenge | Query pattern | Index lesson |
|---:|---|---|---|
| 1 | Find one customer's orders | Equality filter + ordering | B-tree on `orders.customer_id` |
| 2 | Find orders needing review | Selective status filter | B-tree on `orders.status` |
| 3 | Orders in a short date window | Timestamp range | B-tree on `orders.created_at` |
| 4 | Recent failed payment events | Equality + range | Composite B-tree on `(event_type, occurred_at DESC)` |
| 5 | Products in a category and price band | Equality + numeric range | Composite B-tree on `(category_id, price)` |
| 6 | Case-insensitive email lookup | Expression predicate | Expression index on `LOWER(email)` |
| 7 | Join customers to recent orders | Multi-table join + filters | Index supporting customer join and order date range |
| 8 | Cover a customer order lookup | Selective lookup + projected columns | Covering index using `INCLUDE` |
| 9 | Index only payment-review orders | Predicate-specific subset | Partial index with a stable status predicate |
| 10 | Compare composite key ordering | Equality + time range | Equality-first composite B-tree |
| 11 | Filter a common order status | Low-selectivity filter | Candidate index that may lose to a sequential scan |

## Optimization Arena

Pick a strategy before seeing the execution results. The Arena draws all 11 rounds from the server catalog. Complete two beginner rounds to unlock intermediate and two intermediate rounds to unlock advanced. All rounds remain available in the Performance lab. Best scores and achievements are local to the browser profile.

- `GET /api/lab/arena/{id}` lists the four choices without running a benchmark.
- `POST /api/lab/arena/{id}/{choice}` accepts a catalog ID and a choice from 0 through 3. The same rollback-only PostgreSQL experiment measures all four strategies. The Java API returns scores and raw measurements.
- Speed contributes 50 points, storage 25 and build time 25. Each category scales the maximum by the ratio of the best measurement to the candidate's measurement, capped at full points and rounded. Cost references use the cheapest added indexes. A baseline with zero added cost earns both cost bonuses. Resolution floors are 0.001 ms for execution, 1 ms for build time and 1 byte for storage.
- Scores are learning aids. Repeated runs can differ with cache state, hardware and database load.

## SQL Playground

Open **SQL playground** to load CodeMirror and an in-memory PGlite PostgreSQL instance in a dedicated browser worker. The editor and database assets are lazy-loaded. The initial download includes around 16 MB of uncompressed WebAssembly and database assets. No account, database credential or external compute service is required.

1. Choose **Customer orders** and **Analyze plan**. Inspect the scan node.
2. Choose **Create index**, then **Run SQL**.
3. Load **Customer orders** again, analyze it and compare the scan. Use **Ctrl + Space** for SQL and schema completions.
4. Use **Drop index** or **Reset database** to start over. Reset restores the original 1,000 customers and 20,000 orders. Refresh clears the database and the last 20 successful statements.

The editor supports single SELECT statements and named CREATE INDEX or DROP INDEX statements on the local demo. It rejects embedded semicolons and input over 8,000 characters. SELECT runs in a read-only transaction. Preview returns up to 50 rows with cells shortened to 500 characters. Analyze executes the full SELECT. A five-second database timeout and an eight-second worker watchdog limit long runs. Stopping a worker discards its in-memory database. Large expressions can still consume browser resources.

Custom SQL stays in this tab. Browser timings include different execution conditions from the hosted Java benchmarks and do not count toward server scores, scaling or regression history.

## Experiments and history

Choose a challenge, then open a view. Database work starts when you press the action button.

| View | What to try | Data source |
| --- | --- | --- |
| Comparison | Inspect added and removed operations, estimated rows examined and shared reads. The difference counts nodes by type, table and index, including repeated nodes. | Standard comparison |
| Index strategies | Compare baseline, catalog and two challenge-specific alternatives. Select any row for SQL, planner usage, physical size, build time and plan details. | `POST /api/lab/strategies/{id}` |
| Schema | Inspect the four demo tables, keys, column types, row estimates and current index names. Follow a customer link to its target. Logical joins are labelled separately from declared foreign keys. | `GET /api/lab/schema` |
| Scaling | Run a single fixed customer lookup on 1K, 10K, 50K and 100K generated rows. Select a point to read both medians. | `POST /api/lab/scale` |
| History | Filter by challenge, export JSON, or clear the last 100 standard comparisons with confirmation. | Browser local storage |

Strategy trials run the same bound query in a fixed order, removing each candidate before testing the next. They share the existing admission gate, advisory lock and transaction timeout. The transaction rolls back even after success to restore prior indexes. The fastest median describes one run and can reflect cache effects. Each phase uses one warm-up and three measured samples.

Scaling uses temporary tables and ten matching rows at every size. The chart spaces the four sizes equally. PostgreSQL local buffers, the synthetic distribution and warm caches can produce different timings from the normal challenges. The database role needs temporary-table privileges. No new paid service or persistent experiment table is required.

Regression checks compare the latest indexed median with the median of three previous runs matching challenge ID, SQL, bound parameters, index definition, sample count and output count. A possible regression requires a slowdown of at least 25% and 0.1 ms. Older history without these fields remains visible but is excluded. Server load, database versions and changing data can influence timings, so repeat the experiment before drawing conclusions.

## Explore a plan and evaluate an index

Run **Find one customer's orders**, then select a scan or sort in either tree. Each inspector shows estimated and actual output rows, filtered rows and the loop count. Bars compare average inclusive time per loop with the root of that plan, capped at 100%. A parent includes its children, so adding bars double-counts work. Compare total execution times across panels.

The Java advisor checks the exact catalog index in the median indexed plan. It reports an unused candidate even if a different index appears. For a used candidate, unresolved times, median changes within 2%, insufficient samples or overlapping ranges prompt a retest. Otherwise it flags slower runs or suggests considering the index. These rules are teaching heuristics, not statistical significance tests.

For consistent gains, estimated reads to recover build time equal the build duration divided by median time saved, rounded up. This ignores maintenance and storage costs. If a sort remains after a customer or review-queue lookup, the advisor can display an untested composite key. The server never executes suggested SQL. The JSON export includes the advice and plan loop counts.

## Architecture

Both deployments serve the React UI and the Java API from the same origin. The API runs only curated SQL with bound parameters and reads real `EXPLAIN ANALYZE` plans from PostgreSQL.

```mermaid
flowchart LR
  Browser[React + TypeScript] -->|challenge ID only| API[Spring Boot API]
  API --> Admission[Non-blocking admission]
  Admission --> Tx[Transactional benchmark service]
  Tx --> Lock[(PostgreSQL advisory xact lock)]
  Tx --> DB[(PostgreSQL 17)]
  DB --> Plans[EXPLAIN ANALYZE JSON + pg_relation_size]
  Plans --> API
  API --> Browser
```

### Request sequence

```mermaid
sequenceDiagram
  participant UI as Browser
  participant API as Spring API
  participant DB as PostgreSQL
  UI->>API: POST /api/challenges/{id}/compare
  API->>API: Validate catalog ID; try admission semaphore
  alt admission unavailable
    API-->>UI: 409 BENCHMARK_BUSY
  else admitted
    API->>DB: Begin transaction; set bounded timeouts
    API->>DB: pg_try_advisory_xact_lock
    alt database lock unavailable
      API-->>UI: 409 BENCHMARK_BUSY
    else lock acquired
      API->>DB: Drop owned indexes; ANALYZE referenced tables
      API->>DB: Warm-up + measured EXPLAIN ANALYZE
      API->>DB: CREATE INDEX; measure duration and pg_relation_size
      API->>DB: ANALYZE; warm-up + measured EXPLAIN ANALYZE
      API-->>UI: Plans, timing samples, build time and index bytes
      Note over DB: Commit retains the selected demo index
    end
  end
```

| Mode | UI and API | Database |
|---|---|---|
| [Live demo](https://queryforge-2zxo.onrender.com/) | One Render Docker service: Spring Boot serves the built React app and `/api/*` | Neon PostgreSQL (Singapore); seeded on first start |
| Local development | Docker Compose: Nginx serves React and proxies `/api/*` to Spring Boot | PostgreSQL 17 container with a persistent volume |

The hosted and local modes use the same eleven challenges and synthetic seed data.

### Backend

- Spring Boot 3.5, Java 21, Spring Web, Spring JDBC, Bean Validation, PostgreSQL JDBC.
- `ChallengeCatalog` is the sole source of allowed queries and index DDL.
- `JdbcBenchmarkDatabase` binds values through `PreparedStatement`; only catalog-owned SQL and DDL reach it.
- `QueryMeasurementService` acquires non-blocking admission before invoking `BenchmarkTransactionService`, so rejected requests do not borrow a JDBC connection. The transactional service takes a PostgreSQL transaction-scoped advisory lock, removes all catalog-owned demo indexes, analyzes every table referenced by the selected challenge, measures, creates the candidate index, records build time and `pg_relation_size`, then remeasures.
- `PlanAnalysisService` turns PostgreSQL's JSON plan into a small response model and recursively walks child plan nodes.
- The comparison runs in a database transaction. A successful comparison commits the new index; on an error, PostgreSQL rolls back the transactional DDL.

### Frontend

- React 19, TypeScript, Vite, and Lucide icons.
- In Docker Compose, Nginx serves the production build and proxies `/api/` to the backend. On Render, Spring Boot serves the built frontend and API from one container.
- During Vite development, `/api` is proxied to `http://localhost:8080`.
- No third-party runtime API or externally hosted font is required.

## How measurements work

For a selected challenge, the backend performs these steps:

1. Acquire non-blocking in-process admission, then try a transaction-scoped PostgreSQL advisory lock. If another benchmark is active, the API returns HTTP 409 with `BENCHMARK_BUSY` rather than holding a request thread waiting.
2. Drop all QueryForge-owned challenge indexes, then run `ANALYZE` for every table referenced by the challenge (including both sides of JOIN lessons).
3. Execute one unreported warm-up, followed by three measured `EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)` executions.
4. Select the median-duration measured plan. Its plan tree, rows, and buffer metrics are shown alongside all three timing samples.
5. Create the catalog's corresponding index, measure the DDL elapsed time separately, query PostgreSQL `pg_relation_size` for its physical bytes, run `ANALYZE`, and repeat the warm-up plus three measured executions.
6. Compare the two median execution times and report percentage reduction, absolute time reduction, and speedup ratio. Index build time and bytes remain separate trade-off measurements.

The actual SQL is a `SELECT`, and its values are bound using a JDBC prepared statement. `EXPLAIN ANALYZE` executes that SELECT so PostgreSQL can report actual execution measurements. The API never accepts SQL text, table names, parameters, or DDL from a browser request.

### Interpreting the metrics

- **Sequential scan (`Seq Scan`)** — PostgreSQL visits table rows in sequence and checks the filter. That can be efficient when most rows are needed, but costly for a selective lookup on a large table.
- **Index scan (`Index Scan` / `Index Only Scan`)** — PostgreSQL uses an index to locate matching keys. An ordinary index scan may still fetch table rows; an index-only scan can avoid many heap visits when visibility information permits.
- **Bitmap scan** — PostgreSQL can collect matching row locations from an index, then visit table pages in a batch. It is still an index-assisted plan.
- **Execution time** — PostgreSQL's measured execution duration for one `EXPLAIN ANALYZE` run. Index-build time is separately measured with a monotonic JVM clock around the DDL call.
- **Index storage** — Bytes reported by PostgreSQL `pg_relation_size` for the created index. This is physical relation size at measurement time.
- **Speedup ratio** — Baseline median divided by indexed median. Values above 1 indicate lower measured execution time; values below 1 indicate higher measured execution time. This does not include index build or storage cost.
- **Rows examined** — QueryForge's estimate based on scan-node `Actual Rows` plus rows removed by filter/recheck, adjusted for loops. It sums scan-node work across the plan; it is not an exact count of disk pages or every internal tuple operation.
- **Rows returned** — The root plan node's actual output rows adjusted for its loop count.
- **Buffer blocks** — Shared buffer hits and reads reported on the root plan node. A hit was already in PostgreSQL shared buffers; a read needed to be brought into shared buffers.
- **Planning time** — Time PostgreSQL spent choosing a plan. The primary comparison focuses on execution time.

## API

| Method | Endpoint | Purpose |
|---|---|---|
| `GET` | `/api/health` | Backend and database health |
| `GET` | `/api/challenges` | List all curated challenges |
| `GET` | `/api/challenges/{id}` | Read one challenge |
| `POST` | `/api/challenges/{id}/compare` | Run its fixed before/after measurement |

There is deliberately no endpoint for arbitrary SQL execution or schema cloning.

## Native development (optional)

If you prefer to run Java and Vite directly on Windows, keep PostgreSQL in Docker:

```powershell
# From the repository root
Copy-Item .env.example .env
docker compose up -d db

# Terminal 1: backend
Set-Location backend
mvn test
mvn spring-boot:run

# Terminal 2: frontend (from the repository root)
Set-Location frontend
npm install
npm run dev
```

Open `http://localhost:5173`. The Vite proxy forwards API requests to the Spring Boot process on port 8080. The default local database connection matches the Compose defaults in `application.properties`; update `.env` and the corresponding environment variables if you change credentials or ports.

### Tests and production build

```powershell
# Backend unit tests
Set-Location backend
mvn test

# Frontend type check and production bundle
Set-Location ../frontend
npm install
npm run build
```

The Docker backend build runs `mvn clean verify`, including the test suite, before assembling the runtime image. When Docker is available, the Testcontainers integration suite starts an ephemeral PostgreSQL 17 container; it does not require a paid service or a separate persistent database.

Playwright browser tests cover explicit benchmark triggering and challenge selection. In CI, Chromium is installed as an ephemeral runner dependency and the tests run against the local Compose stack.

## Safety and operational notes

- Do not expose this development stack directly to the public internet. The sample credentials are for local development only.
- The default Compose ports bind to `127.0.0.1`; change that deliberately only when you understand the network exposure.
- Benchmark admission is non-blocking within one API process and coordinated across instances by a transaction-scoped PostgreSQL advisory lock. A competing request receives HTTP 409 (`BENCHMARK_BUSY`) and can be retried.
- Benchmark statements use bounded statement and lock waits; the service transaction has a finite timeout. A successful comparison intentionally leaves its challenge index in the database. The next comparison removes all QueryForge-owned indexes before taking its baseline, then leaves only the new challenge's index behind.
- The data is synthetic and deterministic. It is designed to make common query-plan concepts visible, not to represent a production workload.

## Known limitations

- PostgreSQL's planner may decide a sequential scan is cheaper even after an index is created. This is expected behavior, not a failed benchmark.
- Three runs and one warm-up are enough for an interactive lesson, not a statistically rigorous performance study. Cache warmness, concurrent machine activity, PostgreSQL configuration, and data distribution can change results.
- Index creation time and storage bytes are reported separately from query execution time. DDL timing includes client/JDBC overhead around the database command and is not a pure storage-engine CPU metric.
- The JOIN lesson has a two-table measurement scope. The composite-order lesson demonstrates an equality-first candidate; it does not run a simultaneous head-to-head benchmark against every possible key permutation.
- The browser history is local to the current browser profile and is not synchronized to an account or server.
- `Rows examined` is an explanatory approximation derived from scan nodes. Different plan shapes, parallel workers, loops, and bitmap operations can make it differ from a literal row-read count.
- The plan tree and row/buffer summaries come from the median-duration sample; timing samples are all shown.
- The first seed runs only when the PostgreSQL data volume is empty. Use `docker compose down -v` to reset it and re-seed. The repository's current challenge catalog includes the original six lessons plus JOIN, covering, partial, composite-order, and low-selectivity examples.

## License

MIT. See [LICENSE](LICENSE).

## Deploy your own hosted demo

The [live QueryForge demo](https://queryforge-2zxo.onrender.com/) runs as one Render web service backed by Neon PostgreSQL in Singapore. To deploy your own copy, use `Dockerfile.hosted` and the `render.yaml` Blueprint. The local Docker Compose setup above is available for development.

1. Create a free Neon project in **AWS Asia Pacific 1 (Singapore)**. In Neon's Connect panel choose the **direct** connection string, then note the hostname, database, role, and password. Do not commit the connection string.
2. Connect this private repository to Render and create a Blueprint from `render.yaml` on the **Free** plan in Singapore.
3. Supply Render's secret environment values: `SPRING_DATASOURCE_URL=jdbc:postgresql://<neon-host>/<database>?sslmode=require`, `SPRING_DATASOURCE_USERNAME=<role>`, and `SPRING_DATASOURCE_PASSWORD=<password>`. Render's `SERVER_PORT=10000` and `QUERYFORGE_SEED_ON_STARTUP=true` are defined in the Blueprint.
4. On the first successful start, the hosted service seeds a new empty database in one transaction. Later restarts reuse the data. Open the Render URL and try the measured challenges.

The public demo executes only fixed queries from the server-side catalog. Free Render services sleep after inactivity and can take about a minute to wake up. Neon and Render have usage limits; do not assume unlimited requests. Timing results vary by hardware, network, and cache state.
