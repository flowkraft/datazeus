-- Each category's sales per month against its target, from the warehouse (a month without sales shows 0).
WITH sales AS (
    SELECT p.category_key, d.year, d.month, SUM(f.net_amount) AS sales
    FROM {dw}.fact_order_line f
    JOIN {dw}.dim_product p ON p.product_key = f.product_key
    JOIN {dw}.dim_date d ON d.date_key = f.order_date_key
    WHERE f.order_status <> 'Cancelled'
    GROUP BY p.category_key, d.year, d.month
), targets AS (
    SELECT t.category_key, d.year, d.month, t.target_amount
    FROM {dw}.fact_sales_target t
    JOIN {dw}.dim_date d ON d.date_key = t.month_date_key
)
SELECT c.category_name, t.year, t.month, t.target_amount, COALESCE(s.sales, 0) AS sales,
       COALESCE(s.sales, 0) - t.target_amount AS versus_target
FROM targets t
JOIN {dw}.dim_category c ON c.category_key = t.category_key
LEFT JOIN sales s ON s.category_key = t.category_key AND s.year = t.year AND s.month = t.month
ORDER BY t.year, t.month, c.category_name
