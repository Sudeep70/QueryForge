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
        String expectedBenefit,
        List<String> tableNames
) {
    public QueryChallenge(String id, int order, String title, String category, String difficulty,
                          String summary, String learningObjective, String whySlow, String indexExplanation,
                          String querySql, List<Object> parameters, String tableName, String indexName,
                          String createIndexSql, String dropIndexSql, String expectedBenefit) {
        this(id, order, title, category, difficulty, summary, learningObjective, whySlow, indexExplanation,
                querySql, parameters, tableName, indexName, createIndexSql, dropIndexSql, expectedBenefit, List.of(tableName));
    }

    public QueryChallenge {
        parameters = List.copyOf(parameters);
        tableNames = List.copyOf(tableNames);
    }
}
