package dev.queryforge.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.stereotype.Repository;

import java.sql.PreparedStatement;
import java.util.List;

@Repository
public class JdbcBenchmarkDatabase implements BenchmarkDatabase {
    private final JdbcTemplate jdbcTemplate;

    public JdbcBenchmarkDatabase(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void dropIndex(String sql) {
        jdbcTemplate.execute(sql);
    }

    @Override
    public void createIndex(String sql) {
        jdbcTemplate.execute(sql);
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
            statement.setQueryTimeout(5);
            return statement;
        }, extractor);
    }
}
