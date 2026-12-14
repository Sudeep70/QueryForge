# QueryForge

**An interactive PostgreSQL performance lab:** run a real query, add an index, and see what changed in the execution plan.

**[Try the live demo](https://queryforge-2zxo.onrender.com/)** · [Run locally](#quick-start-windows-11) · [Explore challenges](#the-challenges)

Pick a curated challenge and compare the same parameterized query before and after an index. QueryForge shows PostgreSQL's actual plan tree, rows examined estimate, buffer activity, three measured samples, and median execution time.

### Try it in 30 seconds

1. Open the [live demo](https://queryforge-2zxo.onrender.com/).
2. Choose **Find one customer's orders** and inspect its table scan and index-assisted plan.
3. Switch to another challenge to see how a different query shape calls for a different index.

The hosted demo runs on Render and Neon free plans. Render may take about a minute to wake after inactivity. The repository contains the Java 21 / Spring Boot API, React / TypeScript UI, PostgreSQL seed data, Docker Compose setup, and deployment configuration.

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

## Features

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

Choose an index strategy before seeing the result. Play 11 catalog rounds, compare speed, index size and build time, and unlock harder rounds as you progress. Scores and achievements stay in your browser. [Arena rules and scoring](docs/benchmark-guide.md#optimization-arena).

## SQL Playground

Write a single SELECT or create and drop indexes in a browser-local PostgreSQL instance powered by PGlite. The editor loads on demand and the custom SQL stays in the tab; refreshing resets the in-memory database. Playground timings are separate from the Java API's server benchmarks. [Editor limits and walkthrough](docs/benchmark-guide.md#sql-playground).

## More experiments

- **Index strategies:** compare the catalog index with two challenge-specific alternatives.
- **Scaling:** measure the same lookup at four generated table sizes.
- **History:** filter, export or clear up to 100 comparisons stored in your browser.
- **Plan inspector:** explore individual nodes, buffer activity and an index advisor.

![QueryForge scaling experiment comparing indexed and baseline lookups](docs/queryforge-scaling.webp)

*Scaling results from a local PostgreSQL 17 run. Your timings may differ.* See the [experiment and measurement guide](docs/benchmark-guide.md) for methods, caveats and interpretation.

## Architecture

The hosted demo serves React and the Spring Boot API from one Render service with a Neon PostgreSQL database. Locally, Docker Compose runs Nginx, Spring Boot and PostgreSQL 17. Both use the same eleven fixed challenges and synthetic seed data.

```mermaid
flowchart LR
  Browser[React UI] --> API[Spring Boot API]
  API --> DB[(PostgreSQL 17)]
  Browser --> Worker[Browser-local PGlite worker]
```

The API selects SQL and index definitions from a server-side catalog; benchmark requests submit a challenge ID. It measures actual PostgreSQL plans with bound parameters, and uses non-blocking admission, a database advisory lock and transaction timeouts. The custom SQL playground runs separately in the browser. [Request sequence and backend details](docs/benchmark-guide.md#architecture).

## API

| Method | Endpoint | Purpose |
|---|---|---|
| `GET` | `/api/health` | Backend and database health |
| `GET` | `/api/challenges` | List curated challenges |
| `GET` | `/api/challenges/{id}` | Read one challenge |
| `POST` | `/api/challenges/{id}/compare` | Compare a fixed query before and after indexing |
| `GET` | `/api/lab/arena/{id}` | Get four Arena choices without running a benchmark |
| `POST` | `/api/lab/arena/{id}/{choice}` | Measure and score Arena choices |
| `POST` | `/api/lab/strategies/{id}` | Compare fixed index strategies |
| `GET` | `/api/lab/schema` | Read demo schema details |
| `POST` | `/api/lab/scale` | Run the fixed scaling experiment |

These are the documented lab endpoints; the browser playground runs locally and does not send custom SQL to this API.

## Deploy your own hosted demo

The [live QueryForge demo](https://queryforge-2zxo.onrender.com/) runs as one Render web service backed by Neon PostgreSQL in Singapore. To deploy your own copy, use `Dockerfile.hosted` and the `render.yaml` Blueprint. The local Docker Compose setup above is available for development.

1. Create a free Neon project in **AWS Asia Pacific 1 (Singapore)**. In Neon's Connect panel choose the **direct** connection string, then note the hostname, database, role, and password. Do not commit the connection string.
2. Connect this public repository to Render and create a Blueprint from `render.yaml` on the **Free** plan in Singapore.
3. Supply Render's secret environment values: `SPRING_DATASOURCE_URL=jdbc:postgresql://<neon-host>/<database>?sslmode=require`, `SPRING_DATASOURCE_USERNAME=<role>`, and `SPRING_DATASOURCE_PASSWORD=<password>`. Render's `SERVER_PORT=10000` and `QUERYFORGE_SEED_ON_STARTUP=true` are defined in the Blueprint.
4. On the first successful start, the hosted service seeds a new empty database in one transaction. Later restarts reuse the data. Open the Render URL and try the measured challenges.

The public demo executes only fixed queries from the server-side catalog. Free Render services sleep after inactivity and can take about a minute to wake up. Neon and Render have usage limits; do not assume unlimited requests. Timing results vary by hardware, network, and cache state.

## Further reading

- [Benchmark guide](docs/benchmark-guide.md): request sequence, scoring, methodology, metrics and limitations.
- [Development guide](docs/development.md): native Windows setup, test commands and operational notes.

## License

MIT. See [LICENSE](LICENSE).

