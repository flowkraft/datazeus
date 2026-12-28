SELECT EXTRACT(MONTH FROM "OrderDate") AS "Month",
       COUNT(DISTINCT "CustomerID") AS "Exact",
       approx_count_distinct("CustomerID") AS "Approximate"
FROM "Orders"
WHERE "OrderDate" >= DATE '2023-01-01'
  AND "OrderDate" < DATE '2024-01-01'
  AND "Status" <> 'Cancelled'
GROUP BY "Month"
ORDER BY "Month";
