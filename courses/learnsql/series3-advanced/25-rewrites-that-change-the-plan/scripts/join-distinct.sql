BEGIN;
CREATE INDEX "Orders_CustomerID" ON "Orders" ("CustomerID");
EXPLAIN ANALYZE
SELECT DISTINCT c."CustomerID", c."CompanyName"
FROM "Customers" c
JOIN "Orders" o ON o."CustomerID" = c."CustomerID"
WHERE c."City" = 'Porto';
ROLLBACK;
