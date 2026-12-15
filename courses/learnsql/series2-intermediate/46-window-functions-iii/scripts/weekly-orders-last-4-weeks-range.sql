WITH weekly AS (
  SELECT date_trunc('week', "OrderDate") AS "Week", COUNT(*) AS "Orders"
  FROM "Orders"
  GROUP BY "Week"
)
SELECT "Week", "Orders",
       SUM("Orders") OVER (ORDER BY "Week"
         RANGE BETWEEN INTERVAL '3 weeks' PRECEDING
               AND CURRENT ROW) AS "Last 4 weeks"
FROM weekly
ORDER BY "Week";
