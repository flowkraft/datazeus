BEGIN;
CREATE INDEX "Orders_OrderDate_CustomerID" ON "Orders" ("OrderDate", "CustomerID");
EXPLAIN ANALYZE
SELECT COUNT(*)
FROM "Orders"
WHERE "CustomerID" = 'HARB462';
ROLLBACK;
