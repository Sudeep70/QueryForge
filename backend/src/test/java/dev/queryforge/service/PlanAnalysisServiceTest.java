package dev.queryforge.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.queryforge.domain.PlanSnapshot;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PlanAnalysisServiceTest {
    private final PlanAnalysisService analyzer = new PlanAnalysisService(new ObjectMapper());

    @Test
    void analyzesSequentialScanAndCountsRowsDiscardedByFilter() {
        String plan = """
                [{
                  "Planning Time": 0.18,
                  "Execution Time": 4.27,
                  "Plan": {
                    "Node Type": "Seq Scan",
                    "Relation Name": "orders",
                    "Actual Rows": 5,
                    "Actual Loops": 2,
                    "Plan Rows": 200,
                    "Actual Total Time": 4.10,
                    "Rows Removed by Filter": 95,
                    "Shared Hit Blocks": 17,
                    "Shared Read Blocks": 3
                  }
                }]
                """;

        PlanSnapshot result = analyzer.analyze(plan);

        assertEquals("Seq Scan", result.rootNodeType());
        assertEquals(4.27, result.executionTimeMs(), 0.001);
        assertEquals(0.18, result.planningTimeMs(), 0.001);
        assertEquals(200, result.rowsExamined());
        assertEquals(2, result.planTree().actualLoops());
        assertEquals(10, result.rowsReturned());
        assertEquals(17, result.sharedHitBlocks());
        assertEquals(3, result.sharedReadBlocks());
        assertEquals("orders", result.planTree().relationName());
        assertTrue(result.indexNames().isEmpty());
    }

    @Test
    void walksNestedPlanNodesAndFindsIndexScans() {
        String plan = """
                [{
                  "Planning Time": 0.2,
                  "Execution Time": 0.8,
                  "Plan": {
                    "Node Type": "Bitmap Heap Scan",
                    "Relation Name": "orders",
                    "Actual Rows": 9,
                    "Actual Loops": 1,
                    "Plans": [{
                      "Node Type": "Bitmap Index Scan",
                      "Index Name": "idx_orders_customer_id",
                      "Actual Rows": 9,
                      "Actual Loops": 1
                    }]
                  }
                }]
                """;

        PlanSnapshot result = analyzer.analyze(plan);

        assertEquals("Bitmap Heap Scan", result.rootNodeType());
        assertEquals(9, result.rowsExamined());
        assertTrue(result.scanTypes().contains("Bitmap Heap Scan"));
        assertTrue(result.scanTypes().contains("Bitmap Index Scan"));
        assertEquals("idx_orders_customer_id", result.indexNames().getFirst());
        assertEquals(1, result.planTree().children().size());
    }

    @Test
    void zeroLoopNodesContributeNoRowsToAccounting() {
        String plan = """
                [{
                  "Planning Time": 0.1,
                  "Execution Time": 0.2,
                  "Plan": {
                    "Node Type": "Seq Scan",
                    "Relation Name": "orders",
                    "Actual Rows": 99,
                    "Actual Loops": 0,
                    "Plan Rows": 120
                  }
                }]
                """;

        PlanSnapshot result = analyzer.analyze(plan);

        assertEquals(0, result.rowsExamined());
        assertEquals(0, result.rowsReturned());
    }

    @Test
    void rejectsJsonWithoutAPlanNode() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> analyzer.analyze("[{\"Execution Time\": 1.0}]"));
        assertTrue(exception.getMessage().contains("did not contain a Plan"));
    }
}
