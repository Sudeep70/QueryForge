package dev.queryforge.service;

import dev.queryforge.domain.ComparisonResult;
import dev.queryforge.domain.PlanSnapshot;
import dev.queryforge.domain.QueryChallenge;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.locks.ReentrantLock;

@Service
public class QueryMeasurementService {
    private static final int MEASURED_RUNS = 3;
    private final ChallengeCatalog catalog;
    private final BenchmarkDatabase database;
    private final PlanAnalysisService planAnalysisService;
    private final ReentrantLock benchmarkLock = new ReentrantLock();

    public QueryMeasurementService(ChallengeCatalog catalog,
                                   BenchmarkDatabase database,
                                   PlanAnalysisService planAnalysisService) {
        this.catalog = catalog;
        this.database = database;
        this.planAnalysisService = planAnalysisService;
    }

    /**
     * Only SQL and index DDL from ChallengeCatalog can reach this benchmark path.
     * The lock prevents two visitors from dropping/creating indexes simultaneously.
     */
    @Transactional
    public ComparisonResult compare(String challengeId) {
        QueryChallenge challenge = catalog.getRequired(challengeId);
        benchmarkLock.lock();
        boolean unlockAfterTransaction = false;
        try {
            // Keep the lock through commit/rollback; otherwise a second request could
            // enter after this method returns but before Spring completes the transaction.
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCompletion(int status) {
                        benchmarkLock.unlock();
                    }
                });
                unlockAfterTransaction = true;
            }

            // Other challenges may have left their demo index behind. Remove every
            // QueryForge-owned index so the baseline cannot benefit from a previous lab.
            catalog.dropAllIndexSql().forEach(database::dropIndex);
            database.analyze(challenge.tableName());
            PlanSnapshot before = measure(challenge);

            database.createIndex(challenge.createIndexSql());
            database.analyze(challenge.tableName());
            PlanSnapshot after = measure(challenge);

            double changePercent = before.executionTimeMs() <= 0
                    ? 0
                    : ((before.executionTimeMs() - after.executionTimeMs()) / before.executionTimeMs()) * 100.0;
            String interpretation;
            if (changePercent > 2) {
                interpretation = String.format(Locale.ROOT,
                        "The indexed run measured %.1f%% faster in this sample.", changePercent);
            } else if (changePercent < -2) {
                interpretation = String.format(Locale.ROOT,
                        "The indexed run measured %.1f%% slower in this sample.", Math.abs(changePercent));
            } else {
                interpretation = "The measured difference was small in this sample; the planner and cache state matter.";
            }

            return new ComparisonResult(challenge, before, after, Math.round(changePercent * 10.0) / 10.0,
                    interpretation, MEASURED_RUNS);
        } finally {
            if (!unlockAfterTransaction) {
                benchmarkLock.unlock();
            }
        }
    }

    private PlanSnapshot measure(QueryChallenge challenge) {
        // One unreported warm-up reduces the impact of first-use setup on the displayed samples.
        database.explainAnalyze(challenge.querySql(), challenge.parameters());
        List<Double> times = new ArrayList<>();
        List<PlanSnapshot> snapshots = new ArrayList<>();
        for (int run = 0; run < MEASURED_RUNS; run++) {
            String explainJson = database.explainAnalyze(challenge.querySql(), challenge.parameters());
            PlanSnapshot snapshot = planAnalysisService.analyze(explainJson);
            snapshots.add(snapshot);
            times.add(snapshot.executionTimeMs());
        }

        // Keep the displayed tree and row/buffer metrics attached to the median-time run,
        // rather than accidentally pairing the median with whichever sample ran last.
        List<PlanSnapshot> sortedSnapshots = new ArrayList<>(snapshots);
        sortedSnapshots.sort((left, right) -> Double.compare(left.executionTimeMs(), right.executionTimeMs()));
        PlanSnapshot medianSnapshot = sortedSnapshots.get(sortedSnapshots.size() / 2);
        double median = medianSnapshot.executionTimeMs();
        return medianSnapshot.withMedianExecutionTime(median).withSamples(times);
    }
}
