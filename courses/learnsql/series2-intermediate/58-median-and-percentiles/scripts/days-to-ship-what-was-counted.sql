WITH ship_days AS (
  SELECT CAST("ShippedDate" AS DATE) - CAST("OrderDate" AS DATE) AS "Days"
  FROM "Orders"
)
SELECT COUNT(*) AS "All orders",
       COUNT("Days") AS "Shipped",
       COUNT(*) - COUNT("Days") AS "Not shipped",
       PERCENTILE_DISC(0.95) WITHIN GROUP (ORDER BY "Days") AS "p95"
FROM ship_days;
