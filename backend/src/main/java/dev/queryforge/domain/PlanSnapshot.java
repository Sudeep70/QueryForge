package dev.queryforge.domain;

import java.util.List;

public record PlanSnapshot(
        String rootNodeType,
        double executionTimeMs,
        double planningTimeMs,
        long rowsExamined,
        long rowsReturned,
        long sharedHitBlocks,
        long sharedReadBlocks,
        List<String> scanTypes,
        List<String> indexNames,
        List<Double> sampleTimesMs,
        PlanNode planTree
) {
    public PlanSnapshot {
        scanTypes = List.copyOf(scanTypes);
        indexNames = List.copyOf(indexNames);
        sampleTimesMs = List.copyOf(sampleTimesMs);
    }

    public PlanSnapshot withMedianExecutionTime(double median) {
        return new PlanSnapshot(rootNodeType, median, planningTimeMs, rowsExamined, rowsReturned,
                sharedHitBlocks, sharedReadBlocks, scanTypes, indexNames, sampleTimesMs, planTree);
    }

    public PlanSnapshot withSamples(List<Double> samples) {
        return new PlanSnapshot(rootNodeType, executionTimeMs, planningTimeMs, rowsExamined, rowsReturned,
                sharedHitBlocks, sharedReadBlocks, scanTypes, indexNames, samples, planTree);
    }
}
