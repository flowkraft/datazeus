BEGIN;
CREATE INDEX "Orders_CustomerID_OrderDate" ON "Orders" ("CustomerID", "OrderDate");
EXPLAIN ANALYZE
SELECT COUNT(*)
FROM "Orders"
WHERE "CustomerID" = 'HARB462';
ROLLBACK;
