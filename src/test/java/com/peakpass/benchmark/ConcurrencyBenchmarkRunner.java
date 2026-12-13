package com.peakpass.benchmark;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public class ConcurrencyBenchmarkRunner {

    public record AttemptResult(boolean success, int statusCode, long latencyNanos, String errorMessage) {
    }

    public record BenchmarkSummary(
            String strategyName,
            int initialInventory,
            int totalRequests,
            int successfulRequests,
            int failedRequests,
            int oversoldTickets,
            double requestsPerSecond,
            double avgLatencyMs,
            double p95LatencyMs,
            double p99LatencyMs,
            double errorRatePercent
    ) {
    }

    public BenchmarkSummary runConcurrentTest(
            String strategyName,
            int initialInventory,
            int concurrency,
            int totalRequests,
            Callable<AttemptResult> taskSupplier
    ) throws InterruptedException {
        if (concurrency <= 0 || totalRequests <= 0) {
            throw new IllegalArgumentException("concurrency and totalRequests must be positive");
        }

        CountDownLatch readyLatch = new CountDownLatch(Math.min(concurrency, totalRequests));
        CountDownLatch startGate = new CountDownLatch(1);
        List<Future<AttemptResult>> futures = new ArrayList<>(totalRequests);

        long wallStartNanos;
        long wallEndNanos;

        try (ExecutorService executor = Executors.newFixedThreadPool(concurrency)) {
            for (int i = 0; i < totalRequests; i++) {
                futures.add(executor.submit(() -> {
                    readyLatch.countDown();
                    startGate.await();
                    long t0 = System.nanoTime();
                    try {
                        AttemptResult result = taskSupplier.call();
                        long elapsed = result.latencyNanos() > 0 ? result.latencyNanos() : (System.nanoTime() - t0);
                        return new AttemptResult(result.success(), result.statusCode(), elapsed, result.errorMessage());
                    } catch (Exception ex) {
                        return new AttemptResult(false, 500, System.nanoTime() - t0, ex.getMessage());
                    }
                }));
            }

            readyLatch.await();
            wallStartNanos = System.nanoTime();
            startGate.countDown();

            int successes = 0;
            int failures = 0;
            long[] latenciesNanos = new long[totalRequests];

            for (int i = 0; i < futures.size(); i++) {
                AttemptResult r;
                try {
                    r = futures.get(i).get();
                } catch (ExecutionException ex) {
                    r = new AttemptResult(false, 500, 0L, ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage());
                }
                latenciesNanos[i] = r.latencyNanos();
                if (r.success()) {
                    successes++;
                } else {
                    failures++;
                }
            }
            wallEndNanos = System.nanoTime();

            return computeSummary(strategyName, initialInventory, totalRequests, successes, failures,
                    latenciesNanos, wallEndNanos - wallStartNanos);
        }
    }

    static BenchmarkSummary computeSummary(
            String strategyName,
            int initialInventory,
            int totalRequests,
            int successes,
            int failures,
            long[] latenciesNanos,
            long wallDurationNanos
    ) {
        Arrays.sort(latenciesNanos);
        long sumNanos = 0L;
        for (long l : latenciesNanos) {
            sumNanos += l;
        }

        double wallSeconds = Math.max(wallDurationNanos / 1_000_000_000.0, 0.0001);
        double rps = totalRequests / wallSeconds;
        double avgMs = (sumNanos / (double) totalRequests) / 1_000_000.0;
        double p95Ms = percentileMs(latenciesNanos, 0.95);
        double p99Ms = percentileMs(latenciesNanos, 0.99);
        double errorRate = (failures * 100.0) / totalRequests;
        int oversold = Math.max(0, successes - initialInventory);

        return new BenchmarkSummary(
                strategyName,
                initialInventory,
                totalRequests,
                successes,
                failures,
                oversold,
                round2(rps),
                round2(avgMs),
                round2(p95Ms),
                round2(p99Ms),
                round2(errorRate)
        );
    }

    private static double percentileMs(long[] sortedNanos, double percentile) {
        if (sortedNanos.length == 0) {
            return 0.0;
        }
        int index = (int) Math.ceil(percentile * sortedNanos.length) - 1;
        int clamped = Math.max(0, Math.min(index, sortedNanos.length - 1));
        return sortedNanos[clamped] / 1_000_000.0;
    }

    private static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
