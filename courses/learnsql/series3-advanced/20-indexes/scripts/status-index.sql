BEGIN;
CREATE INDEX "Orders_Status" ON "Orders" ("Status");
EXPLAIN ANALYZE
SELECT SUM("Freight") FROM "Orders" WHERE "Status" = 'Cancelled';
EXPLAIN ANALYZE
SELECT SUM("Freight") FROM "Orders" WHERE "Status" = 'Shipped';
ROLLBACK;
