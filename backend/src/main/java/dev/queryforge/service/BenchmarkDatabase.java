package dev.queryforge.service;

import java.util.List;

public interface BenchmarkDatabase {
    boolean tryAcquireBenchmarkLock();
    void configureBenchmarkTimeouts();
    void dropIndex(String sql);
    void createIndex(String sql);
    void analyze(String tableName);
    String explainAnalyze(String querySql, List<Object> parameters);
}
