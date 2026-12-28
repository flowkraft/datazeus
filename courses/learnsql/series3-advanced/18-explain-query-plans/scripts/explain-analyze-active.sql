EXPLAIN ANALYZE
SELECT EXTRACT(MONTH FROM "OrderDate") AS "Month",
       COUNT(DISTINCT "CustomerID") AS "Active customers"
FROM "Orders"
WHERE EXTRACT(YEAR FROM "OrderDate") = 2023
  AND "Status" <> 'Cancelled'
GROUP BY "Month"
ORDER BY "Month";
