WITH monthly AS (
  SELECT date_trunc('month', "OrderDate") AS "Month", COUNT(*) AS "Orders"
  FROM "Orders"
  WHERE "OrderDate" >= DATE '2024-01-01' AND "OrderDate" < DATE '2025-01-01'
  GROUP BY "Month"
)
SELECT "Month", "Orders",
       SUM("Orders") OVER (ORDER BY "Month") AS "Running total"
FROM monthly
ORDER BY "Month";
