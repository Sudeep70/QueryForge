package dev.queryforge.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.List;

@Repository
public class JdbcBenchmarkDatabase implements BenchmarkDatabase {
    private final JdbcTemplate jdbcTemplate;

    public JdbcBenchmarkDatabase(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public boolean tryAcquireBenchmarkLock() {
        Boolean acquired = jdbcTemplate.queryForObject(
                "SELECT pg_try_advisory_xact_lock(74201931, 1)", Boolean.class);
        return Boolean.TRUE.equals(acquired);
    }

    @Override
    public void configureBenchmarkTimeouts() {
        jdbcTemplate.execute("SELECT set_config('statement_timeout', '15000ms', true)");
        jdbcTemplate.execute("SELECT set_config('lock_timeout', '2000ms', true)");
        jdbcTemplate.execute("SELECT set_config('idle_in_transaction_session_timeout', '30000ms', true)");
    }

    @Override
    public void dropIndex(String sql) {
        jdbcTemplate.execute(sql);
    }

    @Override
    public long createIndex(String sql) {
        long started = System.nanoTime();
        jdbcTemplate.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.setQueryTimeout(10);
                statement.execute(sql);
            }
            return null;
        });
        return java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);
    }

    @Override
    public long indexSizeBytes(String indexName) {
        Long bytes = jdbcTemplate.queryForObject("SELECT pg_relation_size(?::regclass)", Long.class, indexName);
        return bytes == null ? 0L : bytes;
    }

    @Override
    public void analyze(String tableName) {
        // tableName comes only from the immutable server-side challenge catalog.
        jdbcTemplate.execute("ANALYZE " + tableName);
    }

    @Override
    public String explainAnalyze(String querySql, List<Object> parameters) {
        String explainSql = "EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) " + querySql;
        ResultSetExtractor<String> extractor = resultSet -> resultSet.next() ? resultSet.getString(1) : null;
        return jdbcTemplate.query(connection -> {
            PreparedStatement statement = connection.prepareStatement(explainSql);
            for (int i = 0; i < parameters.size(); i++) {
                statement.setObject(i + 1, parameters.get(i));
            }
            statement.setQueryTimeout(20);
            return statement;
        }, extractor);
    }
}
