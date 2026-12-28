BEGIN;
CREATE INDEX "Orders_CustomerID" ON "Orders" ("CustomerID");
EXPLAIN ANALYZE
SELECT "OrderID", "OrderDate", "CustomerID"
FROM "Orders"
WHERE "CustomerID" = 'HARB462'
UNION ALL
SELECT "OrderID", "OrderDate", "CustomerID"
FROM "Orders"
WHERE "OrderID" = 999640 AND "CustomerID" <> 'HARB462';
ROLLBACK;
