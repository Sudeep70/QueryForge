package dev.queryforge.service;

import dev.queryforge.domain.*;
import org.junit.jupiter.api.Test;
import java.util.List;
import static dev.queryforge.domain.IndexAdvice.Verdict.*;
import static org.junit.jupiter.api.Assertions.*;

class IndexAdvisorTest {
    private final QueryChallenge challenge = new ChallengeCatalog().getRequired("customer-orders");
    private final PlanSnapshot baseline = plan("orders_pkey", 9, 10, 11);

    private PlanSnapshot plan(String index, double low, double median, double high) {
        var scan = new PlanNode("Index Scan", "orders", index, 3, 3, low, 0, 1, List.of());
        var root = new PlanNode("Sort", null, null, 3, 3, median, 0, 1, List.of(scan));
        return new PlanSnapshot("Sort", median, 0, 3, 3, 0, 0, List.of("Index Scan"),
                List.of(index), List.of(low, median, high), root);
    }

    private IndexAdvice evaluate(double low, double median, double high) {
        return IndexAdvisor.evaluate(challenge, baseline, plan(challenge.indexName(), low, median, high), 17);
    }

    @Test void requiresTheExactCandidateEvenWhenFaster() {
        var result = IndexAdvisor.evaluate(challenge, baseline, plan("orders_pkey", 1, 2, 3), 17);
        assertEquals(UNUSED, result.verdict());
        assertFalse(result.candidateUsed());
        assertNull(result.readsToOffsetBuild());
    }

    @Test void roundsUpBuildPaybackAndSuggestsAnOrderedKeyForResidualSort() {
        var result = evaluate(1, 2, 3);
        assertEquals(CONSIDER, result.verdict());
        assertEquals(3L, result.readsToOffsetBuild());
        assertEquals("CREATE INDEX ON orders (customer_id, created_at DESC)", result.alternativeSql());
    }

    @Test void avoidsAdviceForOverlappingOrUnresolvedSamples() {
        assertEquals(RETEST, evaluate(1, 2, 9).verdict());
        assertEquals(RETEST, evaluate(0, 0, 0).verdict());
        assertEquals(RETEST, evaluate(9, 10, 11).verdict());
    }

    @Test void reportsConsistentRegression() {
        assertEquals(SLOWER, evaluate(12, 13, 14).verdict());
        assertNull(evaluate(12, 13, 14).readsToOffsetBuild());
    }
}
