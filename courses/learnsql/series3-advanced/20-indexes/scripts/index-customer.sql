BEGIN;
CREATE INDEX "Orders_CustomerID" ON "Orders" ("CustomerID");
EXPLAIN ANALYZE
SELECT "OrderID", "OrderDate", "Status", "Freight"
FROM "Orders"
WHERE "CustomerID" = 'HARB462'
ORDER BY "OrderDate" DESC, "OrderID" DESC
LIMIT 20;
ROLLBACK;
