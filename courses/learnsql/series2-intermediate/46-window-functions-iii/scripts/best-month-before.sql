WITH monthly AS (
  SELECT date_trunc('month', "OrderDate") AS "Month", COUNT(*) AS "Orders"
  FROM "Orders"
  GROUP BY "Month"
)
SELECT "Month", "Orders",
       MAX("Orders") OVER (ORDER BY "Month"
         ROWS BETWEEN UNBOUNDED PRECEDING AND 1 PRECEDING) AS "Best before"
FROM monthly
ORDER BY "Month";
