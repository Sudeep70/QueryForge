package dev.queryforge.service;

import dev.queryforge.domain.ComparisonResult;
import dev.queryforge.domain.PlanNode;
import dev.queryforge.domain.PlanSnapshot;
import dev.queryforge.domain.QueryChallenge;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class QueryMeasurementServiceTest {
    @Test
    void admissionDelegatesOnlyCuratedChallengeToTransactionalService() {
        ChallengeCatalog catalog = new ChallengeCatalog();
        BenchmarkTransactionService tx = mock(BenchmarkTransactionService.class);
        QueryMeasurementService service = new QueryMeasurementService(catalog, tx);
        QueryChallenge challenge = catalog.getRequired("customer-orders");
        ComparisonResult expected = mock(ComparisonResult.class);
        when(tx.compareInTransaction(challenge)).thenReturn(expected);
        assertSame(expected, service.compare("customer-orders"));
        verify(tx).compareInTransaction(challenge);
        assertThrows(ChallengeNotFoundException.class, () -> service.compare("not-a-challenge"));
        verifyNoMoreInteractions(tx);
    }

    @Test
    void concurrentRequestIsRejectedWithoutEnteringTransactionService() throws Exception {
        ChallengeCatalog catalog = new ChallengeCatalog();
        BenchmarkTransactionService tx = mock(BenchmarkTransactionService.class);
        QueryMeasurementService service = new QueryMeasurementService(catalog, tx);
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(tx.compareInTransaction(any())).thenAnswer(invocation -> {
            entered.countDown();
            assertTrue(release.await(3, TimeUnit.SECONDS));
            return mock(ComparisonResult.class);
        });
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            var first = executor.submit(() -> service.compare("customer-orders"));
            assertTrue(entered.await(2, TimeUnit.SECONDS));
            assertThrows(BenchmarkBusyException.class, () -> service.compare("review-queue"));
            release.countDown();
            first.get(3, TimeUnit.SECONDS);
            verify(tx, times(1)).compareInTransaction(any());
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void transactionServiceMeasuresIndexBuildAndStorageSeparately() {
        ChallengeCatalog catalog = new ChallengeCatalog();
        QueryChallenge challenge = catalog.getRequired("customer-orders");
        BenchmarkDatabase db = mock(BenchmarkDatabase.class);
        PlanAnalysisService analyzer = mock(PlanAnalysisService.class);
        when(db.tryAcquireBenchmarkLock()).thenReturn(true);
        when(db.createIndex(challenge.createIndexSql())).thenReturn(17L);
        when(db.indexSizeBytes(challenge.indexName())).thenReturn(8192L);
        when(db.explainAnalyze(eq(challenge.querySql()), eq(challenge.parameters())))
                .thenReturn("warm-before","b1","b2","b3","warm-after","a1","a2","a3");
        when(analyzer.analyze("b1")).thenReturn(snapshot("Seq Scan",10));
        when(analyzer.analyze("b2")).thenReturn(snapshot("Seq Scan",20));
        when(analyzer.analyze("b3")).thenReturn(snapshot("Seq Scan",30));
        when(analyzer.analyze("a1")).thenReturn(snapshot("Index Scan",5));
        when(analyzer.analyze("a2")).thenReturn(snapshot("Index Scan",6));
        when(analyzer.analyze("a3")).thenReturn(snapshot("Index Scan",7));
        ComparisonResult result = new BenchmarkTransactionService(catalog,db,analyzer).compareInTransaction(challenge);
        assertEquals(17,result.indexBuildTimeMs());
        assertEquals(8192,result.indexSizeBytes());
        assertEquals(20,result.before().executionTimeMs());
        assertEquals(6,result.after().executionTimeMs());
        assertEquals(14,result.executionTimeReductionMs());
        assertEquals(20.0/6.0,result.speedupRatio(),0.0001);
        verify(db,times(2)).analyze("orders");
        verify(db,times(8)).explainAnalyze(challenge.querySql(),challenge.parameters());
    }

    @Test
    void postgresLockContentionAbortsBeforeIndexOrQueryWork() {
        ChallengeCatalog catalog = new ChallengeCatalog();
        BenchmarkDatabase db = mock(BenchmarkDatabase.class);
        when(db.tryAcquireBenchmarkLock()).thenReturn(false);
        BenchmarkTransactionService tx = new BenchmarkTransactionService(catalog,db,mock(PlanAnalysisService.class));
        assertThrows(BenchmarkBusyException.class,()->tx.compareInTransaction(catalog.getRequired("customer-orders")));
        verify(db).configureBenchmarkTimeouts();
        verify(db).tryAcquireBenchmarkLock();
        verifyNoMoreInteractions(db);
    }

    private PlanSnapshot snapshot(String type,double ms) {
        PlanNode node=new PlanNode(type,"orders",null,10,10,ms,0,1,List.of());
        return new PlanSnapshot(type,ms,0.1,10,10,1,0,List.of(type),List.of(),List.of(),node);
    }
}
