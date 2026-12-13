# PeakPass Load Testing & Benchmark Guide

## Components Included
1. **Java Concurrency Harness:** `src/test/java/com/peakpass/benchmark/ConcurrencyBenchmarkRunner.java` using `ExecutorService`, `CountDownLatch`, `Callable`, and `Future` (zero artificial `Thread.sleep()`).
2. **PowerShell Benchmark Script:** `benchmark/run-benchmarks.ps1` (creates an isolated event & ticket tier and runs concurrent `/api/bookings/v3/reserve` requests without deleting existing records).
3. **k6 Load Scripts:**
   - `benchmark/k6/availability.js` — Read traffic against `/api/events` & availability APIs
   - `benchmark/k6/reserve_v3.js` — Constant arrival rate on Redis V3 holds (`/api/bookings/v3/reserve`)
   - `benchmark/k6/payment_flow.js` — End-to-end reserve + simulated payment order (`SPRING_PROFILES_ACTIVE=benchmark`)

## Reproducible Commands

```powershell
# 1. Start Docker MySQL + Redis + Backend (use benchmark profile for k6 payment_flow.js)
docker compose up -d mysql redis

# 2. Run PowerShell concurrency benchmark against V3 Redis reservations
./benchmark/run-benchmarks.ps1 -TicketQuantity 25 -TotalRequests 100

# 3. Run k6 via local k6 or Docker grafana/k6
docker run --rm -i --add-host=host.docker.internal:host-gateway `
  -e BASE_URL=http://host.docker.internal:8080 `
  -e EVENT_ID=1 -e TICKET_TYPE_ID=1 -e JWT_TOKEN=$env:JWT_TOKEN `
  grafana/k6 run - < benchmark/k6/reserve_v3.js
```

> **Status Note:** Live MySQL/Redis k6 numbers are intentionally left unpopulated until run against running Docker containers (`peakpass-mysql` and `peakpass-redis`) and `k6`.
