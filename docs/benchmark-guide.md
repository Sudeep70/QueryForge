# QueryForge benchmark guide

This document expands on the [README](../README.md). Benchmark results are teaching examples and can vary with PostgreSQL's planner, cache state and machine load.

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

## Known limitations

- PostgreSQL's planner may decide a sequential scan is cheaper even after an index is created. This is expected behavior, not a failed benchmark.
- Three runs and one warm-up are enough for an interactive lesson, not a statistically rigorous performance study. Cache warmness, concurrent machine activity, PostgreSQL configuration, and data distribution can change results.
- Index creation time and storage bytes are reported separately from query execution time. DDL timing includes client/JDBC overhead around the database command and is not a pure storage-engine CPU metric.
- The JOIN lesson has a two-table measurement scope. The composite-order lesson demonstrates an equality-first candidate; it does not run a simultaneous head-to-head benchmark against every possible key permutation.
- The browser history is local to the current browser profile and is not synchronized to an account or server.
- `Rows examined` is an explanatory approximation derived from scan nodes. Different plan shapes, parallel workers, loops, and bitmap operations can make it differ from a literal row-read count.
- The plan tree and row/buffer summaries come from the median-duration sample; timing samples are all shown.
- The first seed runs only when the PostgreSQL data volume is empty. Use `docker compose down -v` to reset it and re-seed. The repository's current challenge catalog includes the original six lessons plus JOIN, covering, partial, composite-order, and low-selectivity examples.

