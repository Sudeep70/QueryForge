package dev.queryforge.service;

import java.util.List;

public interface BenchmarkDatabase {
    boolean tryAcquireBenchmarkLock();
    void configureBenchmarkTimeouts();
    void dropIndex(String sql);
    long createIndex(String sql);
    long indexSizeBytes(String indexName);
    void analyze(String tableName);
    String explainAnalyze(String querySql, List<Object> parameters);
}
