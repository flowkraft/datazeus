EXPLAIN ANALYZE
SELECT "Month", COUNT(*) AS "Active customers"
FROM (
  SELECT DISTINCT EXTRACT(MONTH FROM "OrderDate") AS "Month",
         "CustomerID"
  FROM "Orders"
  WHERE "OrderDate" >= DATE '2023-01-01'
    AND "OrderDate" < DATE '2024-01-01'
    AND "Status" <> 'Cancelled'
) AS "Pairs"
GROUP BY "Month"
ORDER BY "Month";
