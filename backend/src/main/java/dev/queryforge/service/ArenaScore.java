package dev.queryforge.service;

import java.util.List;
import java.util.stream.IntStream;

/** Relative classroom score for one measured round, never compared across servers. */
public record ArenaScore(String name, boolean selected, double ms, long bytes, long buildMs,
                         boolean used, int speed, int storage, int build, int total) {
    public static List<ArenaScore> rank(List<LabService.Strategy> rows, int choice) {
        double fastest = rows.stream().mapToDouble(r -> r.plan().executionTimeMs()).min().orElseThrow();
        long smallest = rows.stream().skip(1).mapToLong(LabService.Strategy::bytes).min().orElseThrow();
        long quickest = rows.stream().skip(1).mapToLong(LabService.Strategy::buildMs).min().orElseThrow();
        return IntStream.range(0, rows.size()).mapToObj(i -> {
            var row = rows.get(i);
            double ms = row.plan().executionTimeMs();
            int speed = points(50, fastest, ms, 0.001);
            int storage = points(25, smallest, row.bytes(), 1);
            int build = points(25, quickest, row.buildMs(), 1);
            return new ArenaScore(row.name(), i == choice, ms, row.bytes(), row.buildMs(),
                    row.used(), speed, storage, build, speed + storage + build);
        }).toList();
    }

    private static int points(int weight, double best, double value, double resolution) {
        if (value <= best) return weight;
        return (int) Math.round(weight * Math.max(best, resolution) / Math.max(value, resolution));
    }
}
