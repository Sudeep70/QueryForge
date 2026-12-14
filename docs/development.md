# QueryForge development guide

Start with the [Docker quick start](../README.md#quick-start-windows-11) for the simplest local setup.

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

