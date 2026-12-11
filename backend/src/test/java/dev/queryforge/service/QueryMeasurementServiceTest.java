package dev.queryforge.service;

import dev.queryforge.domain.ComparisonResult;
import dev.queryforge.domain.PlanNode;
import dev.queryforge.domain.PlanSnapshot;
import dev.queryforge.domain.QueryChallenge;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class QueryMeasurementServiceTest {
    @Test
    void comparesOnlyTheSelectedCuratedQueryAndCreatesItsMatchingIndex() {
        ChallengeCatalog catalog = new ChallengeCatalog();
        QueryChallenge challenge = catalog.getRequired("customer-orders");
        BenchmarkDatabase database = mock(BenchmarkDatabase.class);
        PlanAnalysisService analyzer = mock(PlanAnalysisService.class);
        when(database.tryAcquireBenchmarkLock()).thenReturn(true);
        when(database.explainAnalyze(eq(challenge.querySql()), eq(challenge.parameters())))
                .thenReturn("before-warm", "before-10", "before-30", "before-20",
                        "after-warm", "after-2", "after-4", "after-3");
        when(analyzer.analyze("before-10")).thenReturn(snapshot("Seq Scan", 10.0));
        when(analyzer.analyze("before-30")).thenReturn(snapshot("Seq Scan", 30.0));
        when(analyzer.analyze("before-20")).thenReturn(snapshot("Seq Scan", 20.0));
        when(analyzer.analyze("after-2")).thenReturn(snapshot("Index Scan", 2.0));
        when(analyzer.analyze("after-4")).thenReturn(snapshot("Index Scan", 4.0));
        when(analyzer.analyze("after-3")).thenReturn(snapshot("Index Scan", 3.0));

        QueryMeasurementService service = new QueryMeasurementService(catalog, database, analyzer);
        ComparisonResult result = service.compare("customer-orders");

        assertEquals("customer-orders", result.challenge().id());
        assertEquals(20.0, result.before().executionTimeMs(), 0.001);
        assertEquals(3.0, result.after().executionTimeMs(), 0.001);
        assertEquals(85.0, result.changePercent(), 0.001);
        assertEquals(List.of(10.0, 30.0, 20.0), result.before().sampleTimesMs());
        assertEquals("Seq Scan", result.before().planTree().nodeType());
        assertEquals(3, result.measuredRunsPerPhase());
        for (String dropSql : catalog.dropAllIndexSql()) verify(database).dropIndex(dropSql);
        verify(database).configureBenchmarkTimeouts();
        verify(database).tryAcquireBenchmarkLock();
        verify(database).createIndex(challenge.createIndexSql());
        verify(database, times(2)).analyze(challenge.tableName());
        verify(database, times(8)).explainAnalyze(challenge.querySql(), challenge.parameters());
        verifyNoMoreInteractions(database);
    }


    @Test
    void returnsBusyWhenPostgresAdvisoryLockIsHeld() {
        BenchmarkDatabase database = mock(BenchmarkDatabase.class);
        when(database.tryAcquireBenchmarkLock()).thenReturn(false);
        QueryMeasurementService service = new QueryMeasurementService(
                new ChallengeCatalog(), database, mock(PlanAnalysisService.class));

        assertThrows(BenchmarkBusyException.class, () -> service.compare("customer-orders"));
        verify(database).configureBenchmarkTimeouts();
        verify(database).tryAcquireBenchmarkLock();
        verifyNoMoreInteractions(database);
    }

    @Test
    void unknownChallengeDoesNotTouchTheDatabase() {
        BenchmarkDatabase database = mock(BenchmarkDatabase.class);
        PlanAnalysisService analyzer = mock(PlanAnalysisService.class);
        QueryMeasurementService service = new QueryMeasurementService(new ChallengeCatalog(), database, analyzer);

        assertThrows(ChallengeNotFoundException.class, () -> service.compare("arbitrary-sql"));
        verifyNoInteractions(database, analyzer);
    }

    private PlanSnapshot snapshot(String nodeType, double executionMs) {
        PlanNode node = new PlanNode(nodeType, "orders", null, 10, 10, executionMs, 0, List.of());
        return new PlanSnapshot(nodeType, executionMs, 0.1, 10, 10,
                1, 0, List.of(nodeType), List.of(), List.of(), node);
    }
}
