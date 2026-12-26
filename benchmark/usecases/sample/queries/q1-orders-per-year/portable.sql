-- Orders and freight per year: one scan of Orders, a group and a sort.
SELECT EXTRACT(YEAR FROM "OrderDate") AS order_year, count(*) AS orders, sum("Freight") AS freight, avg("Freight") AS avg_freight
FROM {company}."Orders"
GROUP BY EXTRACT(YEAR FROM "OrderDate")
ORDER BY order_year
