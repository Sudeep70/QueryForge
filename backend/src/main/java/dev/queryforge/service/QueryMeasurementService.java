package dev.queryforge.service;

import dev.queryforge.domain.ComparisonResult;
import org.springframework.stereotype.Service;

@Service
public class QueryMeasurementService {
    private final ChallengeCatalog catalog;
    private final BenchmarkTransactionService transactionService;
    private final java.util.concurrent.Semaphore admission = new java.util.concurrent.Semaphore(1);

    public QueryMeasurementService(ChallengeCatalog catalog, BenchmarkTransactionService transactionService) {
        this.catalog = catalog; this.transactionService = transactionService;
    }

    /** Admission is acquired before calling the transactional bean, so rejected requests do not borrow a JDBC connection. */
    public ComparisonResult compare(String challengeId) {
        var challenge = catalog.getRequired(challengeId);
        return admitted(() -> transactionService.compareInTransaction(challenge));
    }

    <T> T admitted(java.util.function.Supplier<T> work) {
        if (!admission.tryAcquire()) throw new BenchmarkBusyException();
        try { return work.get(); }
        finally { admission.release(); }
    }
}
