BEGIN;
CREATE INDEX "Orders_CustomerID" ON "Orders" ("CustomerID");
EXPLAIN ANALYZE
SELECT COUNT(*) AS customers
FROM "Customers" c
WHERE c."City" = 'Porto'
  AND EXISTS (SELECT 1 FROM "Orders" o
              WHERE o."CustomerID" = c."CustomerID");
ROLLBACK;
