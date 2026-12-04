package dev.queryforge.service;

import dev.queryforge.domain.QueryChallenge;
import org.springframework.stereotype.Component;

import java.util.List;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Component
public class ChallengeCatalog {
    private final List<QueryChallenge> challenges = List.of(
            new QueryChallenge(
                    "customer-orders", 1, "Find one customer's orders", "Filtering", "Beginner",
                    "A point lookup on a large orders table.",
                    "See how a B-tree can jump to matching customer IDs instead of checking every order.",
                    "There is no index on orders.customer_id. PostgreSQL may read every order row and discard almost all of them.",
                    "A B-tree on customer_id keeps matching keys together. It is useful when the requested customer owns only a tiny fraction of all orders.",
                    "SELECT id, status, total_amount, created_at\nFROM orders\nWHERE customer_id = ?\nORDER BY created_at DESC",
                    List.of(4200), "orders", "idx_orders_customer_id",
                    "CREATE INDEX idx_orders_customer_id ON orders (customer_id)",
                    "DROP INDEX IF EXISTS idx_orders_customer_id", "A selective customer lookup should examine far fewer rows."),
            new QueryChallenge(
                    "review-queue", 2, "Find orders needing review", "Filtering", "Beginner",
                    "Retrieve a small operational queue from a much larger table.",
                    "Understand selectivity: indexes are most helpful when a filter matches a small part of a table.",
                    "Only a small share of rows have PAYMENT_REVIEW status, but without an index the database still has to look through the table to find them.",
                    "A B-tree on status can locate the rare status values. The planner may choose a bitmap index scan when that is cheaper than many individual lookups.",
                    "SELECT id, customer_id, total_amount, created_at\nFROM orders\nWHERE status = ?\nORDER BY created_at DESC",
                    List.of("PAYMENT_REVIEW"), "orders", "idx_orders_review_status",
                    "CREATE INDEX idx_orders_review_status ON orders (status)",
                    "DROP INDEX IF EXISTS idx_orders_review_status", "A rare status is a good candidate for an index lookup."),
            new QueryChallenge(
                    "date-window", 3, "Orders in a short date window", "Range scan", "Beginner",
                    "Find orders placed during a narrow time window.",
                    "Learn why B-tree indexes support equality and range comparisons.",
                    "A sequential scan compares every order timestamp with the requested time range, even when the window covers very few days.",
                    "A B-tree on created_at stores timestamps in order, allowing PostgreSQL to seek to the start of the window and walk only matching entries.",
                    "SELECT id, customer_id, status, total_amount\nFROM orders\nWHERE created_at >= ? AND created_at < ?\nORDER BY created_at",
                    List.of(OffsetDateTime.parse("2025-12-20T00:00:00Z"), OffsetDateTime.parse("2025-12-22T00:00:00Z")), "orders", "idx_orders_created_at",
                    "CREATE INDEX idx_orders_created_at ON orders (created_at)",
                    "DROP INDEX IF EXISTS idx_orders_created_at", "A narrow timestamp range should touch a small fraction of the table."),
            new QueryChallenge(
                    "failed-payments", 4, "Recent failed payment events", "Composite index", "Intermediate",
                    "Combine an equality filter with a timestamp range.",
                    "See how column order in a composite B-tree helps a query that filters by event type and time.",
                    "Filtering on event_type and occurred_at without a matching index can make PostgreSQL inspect a large portion of the event history.",
                    "The composite index starts with event_type, then orders matching entries by occurred_at. That supports the equality condition first and the time range second.",
                    "SELECT id, customer_id, occurred_at, details\nFROM activity_events\nWHERE event_type = ?\n  AND occurred_at >= ?\n  AND occurred_at < ?\nORDER BY occurred_at DESC",
                    List.of("PAYMENT_FAILED", OffsetDateTime.parse("2025-12-01T00:00:00Z"), OffsetDateTime.parse("2025-12-04T00:00:00Z")),
                    "activity_events", "idx_events_type_time",
                    "CREATE INDEX idx_events_type_time ON activity_events (event_type, occurred_at DESC)",
                    "DROP INDEX IF EXISTS idx_events_type_time", "The leading equality key plus time range can sharply narrow the search."),
            new QueryChallenge(
                    "product-range", 5, "Products in a category and price band", "Composite index", "Intermediate",
                    "Filter a catalogue using two related columns.",
                    "Understand a multi-column B-tree and why the left-most column matters.",
                    "Without an index beginning with category_id, the engine may scan the full product catalogue and test both conditions row by row.",
                    "The index on (category_id, price) groups a category together and orders its prices, so PostgreSQL can narrow to the requested category and then the price interval.",
                    "SELECT id, name, price, in_stock\nFROM products\nWHERE category_id = ?\n  AND price >= ?\n  AND price < ?\nORDER BY price",
                    List.of(42, new BigDecimal("50.00"), new BigDecimal("60.00")), "products", "idx_products_category_price",
                    "CREATE INDEX idx_products_category_price ON products (category_id, price)",
                    "DROP INDEX IF EXISTS idx_products_category_price", "A composite index can serve both the category filter and its price range."),
            new QueryChallenge(
                    "email-lookup", 6, "Case-insensitive email lookup", "Expression index", "Advanced",
                    "Find an account without treating letter casing as significant.",
                    "Learn that an index on a plain column may not serve an expression applied to that column.",
                    "The query calls LOWER(email). A normal B-tree on email does not directly match that expression, so PostgreSQL may scan all customers.",
                    "An expression index stores the result of LOWER(email). The query must use the same expression for PostgreSQL to use it.",
                    "SELECT id, full_name, email, city\nFROM customers\nWHERE LOWER(email) = LOWER(?)",
                    List.of("CUSTOMER-004200@EXAMPLE.TEST"), "customers", "idx_customers_email_lower",
                    "CREATE INDEX idx_customers_email_lower ON customers (LOWER(email))",
                    "DROP INDEX IF EXISTS idx_customers_email_lower", "The expression index matches the exact function used in the WHERE clause.")
    );

    private final Map<String, QueryChallenge> byId = challenges.stream()
            .collect(Collectors.toUnmodifiableMap(QueryChallenge::id, Function.identity()));

    public List<QueryChallenge> findAll() {
        return challenges;
    }

    public List<String> dropAllIndexSql() {
        return challenges.stream().map(QueryChallenge::dropIndexSql).toList();
    }

    public QueryChallenge getRequired(String id) {
        QueryChallenge challenge = byId.get(id);
        if (challenge == null) {
            throw new ChallengeNotFoundException(id);
        }
        return challenge;
    }
}
