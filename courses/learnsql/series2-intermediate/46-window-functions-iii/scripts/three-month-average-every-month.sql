WITH monthly AS (
  SELECT date_trunc('month', "OrderDate") AS "Month", COUNT(*) AS "Orders"
  FROM "Orders"
  GROUP BY "Month"
), averaged AS (
  SELECT "Month", "Orders",
         ROUND(AVG("Orders") OVER (ORDER BY "Month"
                   ROWS BETWEEN 2 PRECEDING AND CURRENT ROW), 1) AS "3-month average"
  FROM monthly
)
SELECT * FROM averaged
WHERE "Month" >= DATE '2024-01-01'
ORDER BY "Month";
