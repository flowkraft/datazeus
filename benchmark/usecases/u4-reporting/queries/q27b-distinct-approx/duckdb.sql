-- Vendor file: an approximate COUNT(DISTINCT) is not in standard SQL; DuckDB's is approx_count_distinct (HyperLogLog).
SELECT approx_count_distinct(f.order_id) AS orders, approx_count_distinct(f.customer_key) AS customers
FROM {dw}.fact_order_line f
