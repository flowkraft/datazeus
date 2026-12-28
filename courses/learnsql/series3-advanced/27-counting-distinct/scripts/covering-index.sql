BEGIN;
CREATE INDEX "Orders_OrderDate_CustomerID_Status"
  ON "Orders" ("OrderDate", "CustomerID", "Status");
EXPLAIN ANALYZE
SELECT EXTRACT(MONTH FROM "OrderDate") AS "Month",
       COUNT(DISTINCT "CustomerID") AS "Active customers"
FROM "Orders"
WHERE "OrderDate" >= DATE '2023-01-01'
  AND "OrderDate" < DATE '2024-01-01'
  AND "Status" <> 'Cancelled'
GROUP BY "Month"
ORDER BY "Month";
ROLLBACK;
