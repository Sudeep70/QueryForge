-- QueryForge deterministic teaching dataset.
-- This file runs only when the PostgreSQL volume is initialized for the first time.

CREATE TABLE customers (
    id          INTEGER PRIMARY KEY,
    full_name   TEXT NOT NULL,
    email       TEXT NOT NULL,
    city        TEXT NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL
);

CREATE TABLE products (
    id          INTEGER PRIMARY KEY,
    name        TEXT NOT NULL,
    category_id INTEGER NOT NULL,
    price       NUMERIC(10, 2) NOT NULL,
    in_stock    BOOLEAN NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL
);

CREATE TABLE orders (
    id           BIGINT PRIMARY KEY,
    customer_id  INTEGER NOT NULL REFERENCES customers(id),
    status       TEXT NOT NULL,
    total_amount NUMERIC(10, 2) NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL
);

CREATE TABLE activity_events (
    id          BIGINT PRIMARY KEY,
    customer_id INTEGER NOT NULL REFERENCES customers(id),
    event_type  TEXT NOT NULL,
    occurred_at TIMESTAMPTZ NOT NULL,
    details     TEXT NOT NULL
);

INSERT INTO customers (id, full_name, email, city, created_at)
SELECT n,
       'Customer ' || LPAD(n::TEXT, 6, '0'),
       'customer-' || LPAD(n::TEXT, 6, '0') || '@example.test',
       (ARRAY['Bengaluru', 'Mysuru', 'Mangaluru', 'Hubballi', 'Belagavi', 'Shivamogga'])[1 + (n % 6)],
       TIMESTAMPTZ '2024-01-01 00:00:00+00' + (n % 730) * INTERVAL '1 day'
FROM generate_series(1, 20000) AS n;

INSERT INTO products (id, name, category_id, price, in_stock, created_at)
SELECT n,
       'Product ' || LPAD(n::TEXT, 5, '0'),
       1 + (n % 100),
       (15 + ((n * 37) % 12000) / 100.0)::NUMERIC(10, 2),
       (n % 7) <> 0,
       TIMESTAMPTZ '2024-01-01 00:00:00+00' + (n % 730) * INTERVAL '1 day'
FROM generate_series(1, 12000) AS n;

INSERT INTO orders (id, customer_id, status, total_amount, created_at)
SELECT n,
       1 + ((n * 97) % 20000),
       CASE
           WHEN n % 1000 = 0 THEN 'PAYMENT_REVIEW'
           WHEN n % 1000 < 120 THEN 'PENDING'
           WHEN n % 1000 < 200 THEN 'CANCELLED'
           ELSE 'COMPLETED'
       END,
       (20 + ((n * 29) % 40000) / 100.0)::NUMERIC(10, 2),
       TIMESTAMPTZ '2025-01-01 00:00:00+00'
           + ((n * 7) % 365) * INTERVAL '1 day'
           + ((n * 13) % 86400) * INTERVAL '1 second'
FROM generate_series(1, 300000) AS n;

INSERT INTO activity_events (id, customer_id, event_type, occurred_at, details)
SELECT n,
       1 + ((n * 53) % 20000),
       CASE
           WHEN n % 16 = 0 THEN 'PAYMENT_FAILED'
           WHEN n % 4 = 0 THEN 'LOGIN'
           WHEN n % 4 = 1 THEN 'PRODUCT_VIEW'
           WHEN n % 4 = 2 THEN 'CART_UPDATED'
           ELSE 'CHECKOUT_STARTED'
       END,
       TIMESTAMPTZ '2025-01-01 00:00:00+00'
           + ((n * 19) % 365) * INTERVAL '1 day'
           + ((n * 23) % 86400) * INTERVAL '1 second',
       'Synthetic event payload ' || n
FROM generate_series(1, 400000) AS n;

-- Statistics help PostgreSQL choose plans from the data distribution.
ANALYZE customers;
ANALYZE products;
ANALYZE orders;
ANALYZE activity_events;
