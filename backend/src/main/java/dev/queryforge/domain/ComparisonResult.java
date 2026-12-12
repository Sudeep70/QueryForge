package dev.queryforge.domain;

public record ComparisonResult(
        QueryChallenge challenge,
        PlanSnapshot before,
        PlanSnapshot after,
        double changePercent,
        String interpretation,
        int measuredRunsPerPhase,
        double executionTimeReductionMs,
        double speedupRatio,
        long indexBuildTimeMs,
        long indexSizeBytes,
        IndexAdvice advice
) { }
