WITH ship_days AS (
  SELECT CAST("ShippedDate" AS DATE) - CAST("OrderDate" AS DATE) AS "Days"
  FROM "Orders"
)
SELECT ROUND(AVG("Days"), 2) AS "Average",
       PERCENTILE_DISC(0.5) WITHIN GROUP (ORDER BY "Days") AS "Median",
       PERCENTILE_DISC(0.95) WITHIN GROUP (ORDER BY "Days") AS "p95",
       PERCENTILE_DISC(0.99) WITHIN GROUP (ORDER BY "Days") AS "p99",
       MODE() WITHIN GROUP (ORDER BY "Days") AS "Most common"
FROM ship_days;
