package dev.queryforge.service;

import dev.queryforge.domain.ComparisonResult;
import dev.queryforge.domain.PlanSnapshot;
import dev.queryforge.domain.QueryChallenge;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
public class BenchmarkTransactionService {
    private static final int MEASURED_RUNS = 3;
    private final ChallengeCatalog catalog;
    private final BenchmarkDatabase database;
    private final PlanAnalysisService planAnalysisService;
    public BenchmarkTransactionService(ChallengeCatalog catalog, BenchmarkDatabase database, PlanAnalysisService planAnalysisService) {
        this.catalog = catalog; this.database = database; this.planAnalysisService = planAnalysisService;
    }

    @Transactional(timeout = 45)
    public ComparisonResult compareInTransaction(QueryChallenge challenge) {
        database.configureBenchmarkTimeouts();
        if (!database.tryAcquireBenchmarkLock()) throw new BenchmarkBusyException();
        catalog.dropAllIndexSql().forEach(database::dropIndex);
        challenge.tableNames().forEach(database::analyze);
        PlanSnapshot before = measure(challenge);
        long indexBuildTimeMs = database.createIndex(challenge.createIndexSql());
        challenge.tableNames().forEach(database::analyze);
        long indexSizeBytes = database.indexSizeBytes(challenge.indexName());
        PlanSnapshot after = measure(challenge);
        double reduction = before.executionTimeMs() - after.executionTimeMs();
        double changePercent = before.executionTimeMs() <= 0 ? 0 : reduction / before.executionTimeMs() * 100.0;
        double speedupRatio = after.executionTimeMs() <= 0 ? 0 : before.executionTimeMs() / after.executionTimeMs();
        String interpretation;
        if (changePercent > 2) interpretation = String.format(Locale.ROOT, "The indexed run measured %.1f%% faster in this sample.", changePercent);
        else if (changePercent < -2) interpretation = String.format(Locale.ROOT, "The indexed run measured %.1f%% slower in this sample.", Math.abs(changePercent));
        else interpretation = "The measured difference was small in this sample; planner and cache state matter.";
        return new ComparisonResult(challenge, before, after, Math.round(changePercent * 10.0) / 10.0,
                interpretation, MEASURED_RUNS, reduction, speedupRatio, indexBuildTimeMs, indexSizeBytes,
                IndexAdvisor.evaluate(challenge, before, after, indexBuildTimeMs));
    }

    PlanSnapshot measure(QueryChallenge challenge) {
        return measure(challenge.querySql(), challenge.parameters());
    }

    PlanSnapshot measure(String sql, List<Object> parameters) {
        database.explainAnalyze(sql, parameters);
        List<Double> times = new ArrayList<>();
        List<PlanSnapshot> snapshots = new ArrayList<>();
        for (int run = 0; run < MEASURED_RUNS; run++) {
            PlanSnapshot snapshot = planAnalysisService.analyze(database.explainAnalyze(sql, parameters));
            snapshots.add(snapshot); times.add(snapshot.executionTimeMs());
        }
        List<PlanSnapshot> sorted = new ArrayList<>(snapshots);
        sorted.sort((a, b) -> Double.compare(a.executionTimeMs(), b.executionTimeMs()));
        return sorted.get(sorted.size() / 2).withSamples(times);
    }
}
