BEGIN;
CREATE TABLE "CustomerMonths" AS
SELECT DISTINCT
       CAST(DATE_TRUNC('month', "OrderDate") AS DATE) AS "Month",
       "CustomerID"
FROM "Orders"
WHERE "Status" <> 'Cancelled';
SELECT "Month", COUNT(*) AS "Active customers"
FROM "CustomerMonths"
WHERE "Month" >= DATE '2023-01-01'
  AND "Month" < DATE '2024-01-01'
GROUP BY "Month"
ORDER BY "Month";
ROLLBACK;
