package dev.queryforge.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.sql.DriverManager;
import java.sql.PreparedStatement;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
class BenchmarkPostgresIntegrationTest {
    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine")
            .withDatabaseName("queryforge_it").withUsername("queryforge").withPassword("queryforge_it");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired QueryMeasurementService measurementService;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired BenchmarkDatabase benchmarkDatabase;

    @BeforeEach
    void schema() {
        jdbc.execute("DROP TABLE IF EXISTS activity_events, orders, products, customers CASCADE");
        jdbc.execute("CREATE TABLE customers(id INTEGER PRIMARY KEY, full_name TEXT, email TEXT, city TEXT, created_at TIMESTAMPTZ)");
        jdbc.execute("CREATE TABLE products(id INTEGER PRIMARY KEY, name TEXT, category_id INTEGER, price NUMERIC(10,2), in_stock BOOLEAN, created_at TIMESTAMPTZ)");
        jdbc.execute("CREATE TABLE orders(id BIGINT PRIMARY KEY, customer_id INTEGER, status TEXT, total_amount NUMERIC(10,2), created_at TIMESTAMPTZ)");
        jdbc.execute("CREATE TABLE activity_events(id BIGINT PRIMARY KEY, customer_id INTEGER, event_type TEXT, occurred_at TIMESTAMPTZ, details TEXT)");
        jdbc.update("INSERT INTO customers VALUES (4200,'Customer 4200','c@example.test','Bengaluru',now())");
        for (int i=1;i<=300;i++) jdbc.update("INSERT INTO orders VALUES (?,?,?, ?, now() - (? * interval '1 day'))",
                i,4200,i%3==0?"PAYMENT_REVIEW":"COMPLETED",i*2.5,i%30);
        jdbc.execute("ANALYZE customers");
        jdbc.execute("ANALYZE orders");
    }

    @Test
    void benchmarkMeasuresIndexBuildAndStorageAndCleansPriorChallengeIndexes() {
        var first = measurementService.compare("customer-orders");
        assertTrue(first.indexBuildTimeMs() >= 0);
        assertTrue(first.indexSizeBytes() > 0);
        assertNotNull(jdbc.queryForObject("SELECT to_regclass('idx_orders_customer_id')", String.class));

        var second = measurementService.compare("review-queue");
        assertNotNull(second);
        assertNull(jdbc.queryForObject("SELECT to_regclass('idx_orders_customer_id')", String.class));
        assertNotNull(jdbc.queryForObject("SELECT to_regclass('idx_orders_review_status')", String.class));
    }

    @Test
    void advisoryLockIsTransactionScopedAndVisibleAcrossConnections() throws Exception {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            assertTrue(benchmarkDatabase.tryAcquireBenchmarkLock());
            try (var other = DriverManager.getConnection(POSTGRES.getJdbcUrl(),POSTGRES.getUsername(),POSTGRES.getPassword());
                 PreparedStatement statement = other.prepareStatement("SELECT pg_try_advisory_xact_lock(74201931, 1)");
                 var result = statement.executeQuery()) {
                assertTrue(result.next());
                assertFalse(result.getBoolean(1));
            } catch (Exception e) { throw new RuntimeException(e); }
        });
        assertTrue(benchmarkDatabase.tryAcquireBenchmarkLock());
    }

    @Test
    void transactionalDdlRollsBackOnFailure() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        assertThrows(IllegalStateException.class, () -> tx.executeWithoutResult(status -> {
            jdbc.execute("CREATE INDEX idx_qf_rollback ON orders(customer_id)");
            throw new IllegalStateException("force rollback");
        }));
        assertNull(jdbc.queryForObject("SELECT to_regclass('idx_qf_rollback')", String.class));
    }

    @Test
    void transactionDeadlineBoundsJdbcStatements() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setTimeout(1);
        assertThrows(DataAccessException.class, () -> tx.execute(status -> {
            jdbc.execute("SELECT pg_sleep(2)");
            return null;
        }));
    }

    @Autowired LabService lab;
    @Autowired ChallengeCatalog catalog;

    @Test
    void strategyTrialsRestorePriorIndexAndReturnEquivalentRowCounts() {
        measurementService.compare("customer-orders");
        for (var challenge : catalog.findAll()) {
            var rows = lab.strategies(challenge.id());
            assertEquals(4, rows.size());
            assertEquals(1, rows.stream().map(s -> s.plan().rowsReturned()).distinct().count());
            assertTrue(rows.stream().allMatch(s -> s.plan().sampleTimesMs().size() == 3));
            assertTrue(rows.stream().skip(1).allMatch(s -> s.bytes() > 0));
        }
        assertNotNull(jdbc.queryForObject("SELECT to_regclass('idx_orders_customer_id')", String.class));
        assertNull(jdbc.queryForObject("SELECT to_regclass('qf_trial_idx')", String.class));
        assertThrows(ChallengeNotFoundException.class, () -> lab.strategies("unknown"));
    }

    @Test
    void scalingAndMetadataUseOnlyTheExpectedTables() {
        var schema = lab.schema();
        assertEquals(4, schema.size());
        assertTrue(schema.stream().allMatch(t -> t.columns().stream().anyMatch(LabService.Column::primaryKey)));
        assertEquals(java.util.List.of(1000, 10000, 50000, 100000),
                lab.scale().stream().map(LabService.Point::rows).toList());
        assertNull(jdbc.queryForObject("SELECT to_regclass('qf_scale_orders')", String.class));
    }
}
