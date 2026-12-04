package dev.queryforge.domain;

import java.util.List;

public record QueryChallenge(
        String id,
        int order,
        String title,
        String category,
        String difficulty,
        String summary,
        String learningObjective,
        String whySlow,
        String indexExplanation,
        String querySql,
        List<Object> parameters,
        String tableName,
        String indexName,
        String createIndexSql,
        String dropIndexSql,
        String expectedBenefit
) {
    public QueryChallenge {
        parameters = List.copyOf(parameters);
    }
}
