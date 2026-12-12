-- Schema di retail-insight-api: l'insieme delle migrazioni V1+V2 della guida D già applicate.
-- Gestito da Flyway: una migrazione applicata non si modifica mai, si aggiunge la successiva.
CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE stores (
    store_id VARCHAR(10)  PRIMARY KEY,
    name     VARCHAR(100) NOT NULL,
    city     VARCHAR(100) NOT NULL,
    sqm      NUMERIC(7,1) NOT NULL CHECK (sqm > 0)
);

CREATE TABLE categories (
    category_id SMALLINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name        VARCHAR(50) NOT NULL UNIQUE
);

CREATE TABLE products (
    sku         VARCHAR(20)   PRIMARY KEY,
    name        VARCHAR(150)  NOT NULL,
    category_id SMALLINT      NOT NULL REFERENCES categories (category_id),
    list_price  NUMERIC(10,2) NOT NULL CHECK (list_price > 0),
    unit_cost   NUMERIC(10,2) NOT NULL CHECK (unit_cost >= 0),
    CONSTRAINT ck_cost_le_price CHECK (unit_cost <= list_price)
);

CREATE TABLE sales (
    sale_id    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    store_id   VARCHAR(10)   NOT NULL REFERENCES stores (store_id),
    sku        VARCHAR(20)   NOT NULL REFERENCES products (sku),
    sale_date  DATE          NOT NULL,
    quantity   INTEGER       NOT NULL CHECK (quantity > 0),
    unit_price NUMERIC(10,2) NOT NULL CHECK (unit_price >= 0)
);
CREATE INDEX ix_sales_store_date ON sales (store_id, sale_date);
CREATE INDEX ix_sales_sku ON sales (sku);

CREATE VIEW v_sales_enriched AS
SELECT s.sale_id, s.sale_date, s.store_id, st.city, s.sku, p.name AS product, c.name AS category,
       s.quantity, s.unit_price, p.unit_cost,
       s.quantity * s.unit_price                 AS revenue,
       s.quantity * (s.unit_price - p.unit_cost) AS margin
FROM sales s
JOIN stores st    ON st.store_id = s.store_id
JOIN products p   ON p.sku = s.sku
JOIN categories c ON c.category_id = p.category_id;
