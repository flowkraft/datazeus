EXPLAIN ANALYZE
SELECT "OrderID", "OrderDate", "CustomerID"
FROM "Orders"
WHERE "CustomerID" = 'HARB462' OR "OrderID" = 999640;
BEGIN;
CREATE INDEX "Orders_CustomerID" ON "Orders" ("CustomerID");
EXPLAIN ANALYZE
SELECT "OrderID", "OrderDate", "CustomerID"
FROM "Orders"
WHERE "CustomerID" = 'HARB462' OR "OrderID" = 999640;
ROLLBACK;
