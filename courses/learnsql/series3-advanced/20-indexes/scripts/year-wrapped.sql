BEGIN;
CREATE INDEX "Orders_OrderDate" ON "Orders" ("OrderDate");
EXPLAIN ANALYZE
SELECT EXTRACT(MONTH FROM "OrderDate") AS "Month",
       COUNT(*) AS "Orders"
FROM "Orders"
WHERE EXTRACT(YEAR FROM "OrderDate") = 2023
  AND "Status" <> 'Cancelled'
GROUP BY "Month"
ORDER BY "Month";
ROLLBACK;
