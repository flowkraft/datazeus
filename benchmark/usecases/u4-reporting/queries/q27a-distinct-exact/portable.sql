-- Lesson 27: how many different orders and customers the order lines hold, counted exactly.
SELECT COUNT(DISTINCT f.order_id) AS orders, COUNT(DISTINCT f.customer_key) AS customers
FROM {dw}.fact_order_line f
