-- The ten best customers by net sales, from the warehouse. A customer has a row per version in dim_customer, so the
-- sum groups by the customer's id; the id breaks ties.
SELECT c.customer_id, SUM(f.net_amount) AS net_amount, COUNT(*) AS orders
FROM {dw}.fact_order f
JOIN {dw}.dim_customer c ON c.customer_key = f.customer_key
WHERE f.order_status <> 'Cancelled'
GROUP BY c.customer_id
ORDER BY net_amount DESC, c.customer_id
FETCH FIRST 10 ROWS ONLY
