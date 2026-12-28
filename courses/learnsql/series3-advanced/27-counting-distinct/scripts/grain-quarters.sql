BEGIN;
CREATE TABLE "CustomerMonths" AS
SELECT DISTINCT
       CAST(DATE_TRUNC('month', "OrderDate") AS DATE) AS "Month",
       "CustomerID"
FROM "Orders"
WHERE "Status" <> 'Cancelled';
SELECT EXTRACT(QUARTER FROM "Month") AS "Quarter",
       COUNT(*) AS "Rows read",
       COUNT(DISTINCT "CustomerID") AS "Active customers"
FROM "CustomerMonths"
WHERE "Month" >= DATE '2023-01-01'
  AND "Month" < DATE '2024-01-01'
GROUP BY "Quarter"
ORDER BY "Quarter";
ROLLBACK;
