WITH monthly AS (
  SELECT date_trunc('month', "OrderDate") AS "Month", COUNT(*) AS "Orders"
  FROM "Orders"
  WHERE "OrderDate" >= DATE '2024-01-01' AND "OrderDate" < DATE '2025-01-01'
  GROUP BY "Month"
)
SELECT "Month", "Orders",
       ROUND(AVG("Orders") OVER (ORDER BY "Month"
                 ROWS BETWEEN 2 PRECEDING AND CURRENT ROW), 1) AS "3-month average"
FROM monthly
ORDER BY "Month";
