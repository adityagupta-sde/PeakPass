package com.peakpass.benchmark;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConcurrencyBenchmarkRunnerTest {

    @Test
    void runConcurrentTest_accuratelyTracksSuccessesFailuresAndOverselling() throws InterruptedException {
        ConcurrencyBenchmarkRunner runner = new ConcurrencyBenchmarkRunner();
        AtomicInteger remaining = new AtomicInteger(5);

        ConcurrencyBenchmarkRunner.BenchmarkSummary summary = runner.runConcurrentTest(
                "ATOMIC_SIM",
                5,
                10,
                20,
                () -> {
                    int prev = remaining.getAndUpdate(v -> v > 0 ? v - 1 : v);
                    if (prev > 0) {
                        return new ConcurrencyBenchmarkRunner.AttemptResult(true, 201, 0L, null);
                    }
                    return new ConcurrencyBenchmarkRunner.AttemptResult(false, 409, 0L, "Conflict");
                }
        );

        assertEquals(20, summary.totalRequests());
        assertEquals(5, summary.successfulRequests());
        assertEquals(15, summary.failedRequests());
        assertEquals(0, summary.oversoldTickets());
        assertEquals(75.0, summary.errorRatePercent());
        assertTrue(summary.requestsPerSecond() > 0);
        assertTrue(summary.p99LatencyMs() >= summary.p95LatencyMs());
    }

    @Test
    void computeSummary_detectsOversellingWhenSuccessesExceedInitialInventory() {
        long[] latencies = {1_000_000L, 2_000_000L, 3_000_000L, 4_000_000L};
        ConcurrencyBenchmarkRunner.BenchmarkSummary summary = ConcurrencyBenchmarkRunner.computeSummary(
                "OVERSELL_SIM", 2, 4, 4, 0, latencies, 10_000_000L);

        assertEquals(2, summary.oversoldTickets());
        assertEquals(0.0, summary.errorRatePercent());
        assertEquals(2.5, summary.avgLatencyMs());
    }
}
