BEGIN;
CREATE INDEX "Orders_OrderDate_OrderID" ON "Orders" ("OrderDate", "OrderID");
SELECT "OrderID", "OrderDate", "CustomerID", "ShipCountry"
FROM "Orders"
WHERE "OrderDate" >= DATE '2023-01-01'
  AND "OrderDate" < DATE '2024-01-01'
  AND "Status" <> 'Cancelled'
  AND ("OrderDate", "OrderID") < (TIMESTAMP '2023-07-21', 658650)
ORDER BY "OrderDate" DESC, "OrderID" DESC
LIMIT 20;
ROLLBACK;
