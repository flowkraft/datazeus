BEGIN;
CREATE INDEX "Orders_OrderDate" ON "Orders" ("OrderDate");
EXPLAIN ANALYZE
SELECT CAST("OrderDate" AS DATE) AS "Day",
       COUNT(*) AS "Orders",
       SUM("Freight") AS "Freight"
FROM "Orders"
WHERE CAST("OrderDate" AS DATE) BETWEEN DATE '2023-03-06' AND DATE '2023-03-12'
GROUP BY CAST("OrderDate" AS DATE)
ORDER BY "Day";
ROLLBACK;
