package dev.queryforge.service;

import dev.queryforge.domain.IndexAdvice;
import dev.queryforge.domain.PlanNode;
import dev.queryforge.domain.PlanSnapshot;
import dev.queryforge.domain.QueryChallenge;

import java.util.Collections;

import static dev.queryforge.domain.IndexAdvice.Verdict.*;

final class IndexAdvisor {
    private IndexAdvisor() {}

    static IndexAdvice evaluate(QueryChallenge challenge, PlanSnapshot before, PlanSnapshot after, long buildMs) {
        boolean used = after.indexNames().contains(challenge.indexName());
        if (!used) {
            return new IndexAdvice(UNUSED,
                    "The median plan skipped this index. Check how many rows match the filter before adding it for this query.",
                    false, null, null);
        }
        String alternative = sortAlternative(challenge, after.planTree());
        double baseline = before.executionTimeMs();
        double saved = baseline - after.executionTimeMs();
        if (baseline <= 0 || after.executionTimeMs() <= 0 || Math.abs(saved) <= baseline * 0.02) {
            return new IndexAdvice(RETEST, "The medians are too close or below timing resolution. Repeat the benchmark.", true, null, alternative);
        }
        if (before.sampleTimesMs().size() < 3 || after.sampleTimesMs().size() < 3
                || Collections.max(after.sampleTimesMs()) >= Collections.min(before.sampleTimesMs())
                && Collections.max(before.sampleTimesMs()) >= Collections.min(after.sampleTimesMs())) {
            return new IndexAdvice(RETEST, "The sample ranges overlap or there are too few runs. Repeat under similar load.", true, null, alternative);
        }
        if (saved < 0) {
            return new IndexAdvice(SLOWER, "Every indexed run took longer. Inspect the scan and buffer reads before adopting this index.", true, null, alternative);
        }
        Long reads = buildMs > 0 ? (long) Math.ceil(buildMs / saved) : null;
        return new IndexAdvice(CONSIDER,
                "Every indexed run finished faster. Weigh the read savings against storage and the cost of maintaining the index on writes.",
                true, reads, alternative);
    }

    // Only suggest unmeasured alternatives for known equality + ORDER BY challenges.
    private static String sortAlternative(QueryChallenge challenge, PlanNode plan) {
        if (!containsSort(plan)) return null;
        return switch (challenge.id()) {
            case "customer-orders" -> "CREATE INDEX ON orders (customer_id, created_at DESC)";
            case "review-queue" -> "CREATE INDEX ON orders (status, created_at DESC)";
            default -> null;
        };
    }

    private static boolean containsSort(PlanNode node) {
        return node.nodeType().equals("Sort") || node.nodeType().equals("Incremental Sort")
                || node.children().stream().anyMatch(IndexAdvisor::containsSort);
    }
}
