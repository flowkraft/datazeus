WITH monthly AS (
  SELECT date_trunc('month', "OrderDate") AS "Month", COUNT(*) AS "Orders"
  FROM "Orders"
  GROUP BY "Month"
)
SELECT "Month", "Orders",
       SUM("Orders") OVER (
         PARTITION BY EXTRACT(YEAR FROM "Month")
         ORDER BY "Month"
         ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW
       ) AS "Year to date"
FROM monthly
ORDER BY "Month";
