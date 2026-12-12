package dev.queryforge.service;

import dev.queryforge.domain.PlanSnapshot;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ArenaScoreTest {
    private LabService.Strategy trial(double time, long bytes, long build) {
        var plan = new PlanSnapshot("Scan", time, 0, 0, 0, 0, 0, List.of(), List.of(), List.of(), null);
        return new LabService.Strategy("Trial", "", false, build, bytes, plan);
    }

    @Test void weightsLatencyAndBothCostsAndMarksTheChosenRow() {
        var results = ArenaScore.rank(List.of(trial(20,0,0), trial(2,100,10),
                trial(1,200,20), trial(4,400,40)), 2);
        assertEquals(53, results.get(0).total());
        assertEquals(75, results.get(1).total());
        assertEquals(76, results.get(2).total());
        assertTrue(results.get(2).selected());
        assertEquals(1, results.stream().filter(ArenaScore::selected).count());
    }

    @Test void tiedAndSubResolutionValuesStayBounded() {
        var rows = ArenaScore.rank(List.of(trial(0,0,0), trial(0,100,0), trial(1,200,2)), 0);
        assertEquals(100, rows.get(0).total());
        assertEquals(100, rows.get(1).total());
        assertTrue(rows.stream().allMatch(r -> r.total() >= 0 && r.total() <= 100));
    }
}
