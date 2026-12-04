package dev.queryforge.domain;

import java.util.List;

public record PlanNode(
        String nodeType,
        String relationName,
        String indexName,
        double actualRows,
        double estimatedRows,
        double actualTotalTimeMs,
        double rowsRemovedByFilter,
        List<PlanNode> children
) {
    public PlanNode {
        children = List.copyOf(children);
    }
}
