BEGIN;
CREATE INDEX "Orders_OrderDate_OrderID" ON "Orders" ("OrderDate", "OrderID");
EXPLAIN ANALYZE
SELECT "OrderID", "OrderDate", "CustomerID", "ShipCountry"
FROM "Orders"
WHERE ("OrderDate", "OrderID") < (TIMESTAMP '2020-01-01', 21)
ORDER BY "OrderDate" DESC, "OrderID" DESC
LIMIT 20;
ROLLBACK;
