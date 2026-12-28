BEGIN;
CREATE INDEX "Orders_CustomerID" ON "Orders" ("CustomerID");
CREATE INDEX "Orders_OrderDate" ON "Orders" ("OrderDate");
CREATE INDEX "Orders_Status" ON "Orders" ("Status");
EXPLAIN ANALYZE
INSERT INTO "Orders" ("OrderID", "CustomerID", "EmployeeID", "OrderDate",
                      "ShipVia", "Status", "Channel", "CreatedAt", "UpdatedAt")
SELECT "OrderID" + 1000000, "CustomerID", "EmployeeID", "OrderDate",
       "ShipVia", 'Open', "Channel", "CreatedAt", "UpdatedAt"
FROM "Orders"
WHERE "OrderID" <= 100000;
ROLLBACK;
