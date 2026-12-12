package dev.queryforge.service;

import dev.queryforge.domain.PlanSnapshot;
import dev.queryforge.domain.QueryChallenge;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

@Service
public class LabService {
    public record Strategy(String name, String definition, boolean used, long buildMs, long bytes, PlanSnapshot plan) {}
    public record Point(int rows, double baseline, double indexed, boolean used) {}
    public record Column(String name, String type, boolean primaryKey, String referencesColumn) {}
    public record Table(String name, long estimatedRows, List<Column> columns, List<String> indexes) {}

    private final QueryMeasurementService admission;
    private final BenchmarkTransactionService measurements;
    private final BenchmarkDatabase database;
    private final ChallengeCatalog catalog;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    public LabService(QueryMeasurementService admission, BenchmarkTransactionService measurements,
                      BenchmarkDatabase database, ChallengeCatalog catalog, JdbcTemplate jdbc,
                      PlatformTransactionManager manager) {
        this.admission = admission;
        this.measurements = measurements;
        this.database = database;
        this.catalog = catalog;
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(manager);
        transaction.setTimeout(45);
    }

    private <T> T experiment(Supplier<T> work) {
        return admission.admitted(() -> transaction.execute(status -> {
            // Restore even a previous visitor's catalog index after a successful run.
            status.setRollbackOnly();
            database.configureBenchmarkTimeouts();
            if (!database.tryAcquireBenchmarkLock()) throw new BenchmarkBusyException();
            return work.get();
        }));
    }

    public record Option(String label, String index, String sql) {}

    public List<Option> options(String id) {
        var challenge = catalog.getRequired(id);
        var choices = new ArrayList<Option>();
        choices.add(new Option("No additional index", "", ""));
        choices.add(new Option("Catalog", challenge.indexName(), challenge.createIndexSql()));
        for (var variant : alternatives(challenge.id())) {
            String sql = "CREATE INDEX qf_trial_idx ON " + challenge.tableName() + " " + variant.keys();
            choices.add(new Option(variant.label(), "qf_trial_idx", sql));
        }
        return List.copyOf(choices);
    }

    public List<Strategy> strategies(String id) {
        var challenge = catalog.getRequired(id);
        var choices = options(id);
        return experiment(() -> {
            catalog.dropAllIndexSql().forEach(database::dropIndex);
            challenge.tableNames().forEach(database::analyze);
            var results = new ArrayList<Strategy>();
            results.add(new Strategy("Baseline", "", false, 0, 0, measurements.measure(challenge)));
            for (var option : choices.subList(1, choices.size())) {
                results.add(test(challenge, option.label(), option.index(), option.sql()));
            }
            return results;
        });
    }

    private Strategy test(QueryChallenge challenge, String label, String index, String sql) {
        long build = database.createIndex(sql);
        long bytes = database.indexSizeBytes(index);
        var plan = measurements.measure(challenge);
        database.dropIndex("DROP INDEX " + index);
        return new Strategy(label, sql, plan.indexNames().contains(index), build, bytes, plan);
    }

    private record Variant(String label, String keys) {}

    private static List<Variant> alternatives(String id) {
        return switch (id) {
            case "customer-orders" -> List.of(new Variant("Ordered", "(customer_id, created_at DESC)"),
                    new Variant("Covering", "(customer_id, created_at DESC) INCLUDE (id, status, total_amount)"));
            case "review-queue" -> List.of(new Variant("Ordered", "(status, created_at DESC)"),
                    new Variant("Partial", "(created_at DESC) WHERE status = 'PAYMENT_REVIEW'"));
            case "date-window" -> List.of(new Variant("Time + customer", "(created_at, customer_id)"),
                    new Variant("Covering", "(created_at) INCLUDE (id, customer_id, status, total_amount)"));
            case "failed-payments", "composite-column-order" -> List.of(new Variant("Time only", "(occurred_at)"),
                    new Variant("Time first", "(occurred_at, event_type)"));
            case "product-range" -> List.of(new Variant("Category only", "(category_id)"),
                    new Variant("Price first", "(price, category_id)"));
            case "email-lookup" -> List.of(new Variant("Raw email", "(email)"),
                    new Variant("With payload", "(LOWER(email)) INCLUDE (id, full_name, email, city)"));
            case "customer-city-join" -> List.of(new Variant("Customer only", "(customer_id)"),
                    new Variant("Time first", "(created_at, customer_id)"));
            case "covering-customer-orders" -> List.of(new Variant("Narrow", "(customer_id)"),
                    new Variant("Including ID", "(customer_id) INCLUDE (id, status, total_amount, created_at)"));
            case "partial-review-index" -> List.of(new Variant("Status only", "(status)"),
                    new Variant("Full composite", "(status, created_at)"));
            case "low-selectivity-status" -> List.of(new Variant("Partial", "(status) WHERE status = 'COMPLETED'"),
                    new Variant("Covering", "(status) INCLUDE (id, customer_id, total_amount, created_at)"));
            default -> throw new ChallengeNotFoundException(id);
        };
    }

    public List<Point> scale() {
        return experiment(() -> {
            var points = new ArrayList<Point>();
            String lookup = "SELECT id, total FROM qf_scale_orders WHERE customer_id = ?";
            for (int size : List.of(1000, 10000, 50000, 100000)) {
                jdbc.execute("CREATE TEMP TABLE qf_scale_orders ON COMMIT DROP AS " +
                        "SELECT i AS id, (i - 1) / 10 AS customer_id, i % 997 AS total FROM generate_series(1, " + size + ") i");
                database.analyze("pg_temp.qf_scale_orders");
                var baseline = measurements.measure(lookup, List.of(42));
                database.createIndex("CREATE INDEX qf_scale_idx ON pg_temp.qf_scale_orders(customer_id)");
                var indexed = measurements.measure(lookup, List.of(42));
                points.add(new Point(size, baseline.executionTimeMs(), indexed.executionTimeMs(),
                        indexed.indexNames().contains("qf_scale_idx")));
                jdbc.execute("DROP TABLE pg_temp.qf_scale_orders");
            }
            return points;
        });
    }

    public List<Table> schema() {
        return experiment(() -> {
            var result = new ArrayList<Table>();
            for (String name : List.of("customers", "orders", "activity_events", "products")) {
                var columns = jdbc.query("""
                        SELECT a.attname, format_type(a.atttypid, a.atttypmod),
                          EXISTS (SELECT 1 FROM pg_index k WHERE k.indrelid = a.attrelid
                            AND k.indisprimary AND a.attnum = ANY(k.indkey)),
                          (SELECT t.relname || '.' || b.attname FROM pg_constraint f
                            JOIN pg_class t ON t.oid = f.confrelid
                            JOIN pg_attribute b ON b.attrelid = t.oid AND b.attnum = f.confkey[1]
                            WHERE f.conrelid = a.attrelid AND f.contype = 'f' AND f.conkey[1] = a.attnum
                            AND cardinality(f.conkey) = 1 LIMIT 1)
                        FROM pg_attribute a WHERE a.attrelid = ?::regclass AND a.attnum > 0
                          AND NOT a.attisdropped ORDER BY a.attnum
                        """, (rs, i) -> new Column(rs.getString(1), rs.getString(2), rs.getBoolean(3), rs.getString(4)), name);
                var indexes = jdbc.queryForList("""
                        SELECT indexrelid::regclass::text FROM pg_index WHERE indrelid = ?::regclass ORDER BY 1
                        """, String.class, name);
                var rows = jdbc.queryForObject("SELECT reltuples::bigint FROM pg_class WHERE oid = ?::regclass", Long.class, name);
                result.add(new Table(name, rows == null ? -1 : rows, columns, indexes));
            }
            return result;
        });
    }
}
