WITH monthly AS (
  SELECT date_trunc('month', "OrderDate") AS "Month", COUNT(*) AS "Orders"
  FROM "Orders"
  GROUP BY "Month"
), with_before AS (
  SELECT "Month", "Orders", LAG("Orders") OVER (ORDER BY "Month") AS "Month before"
  FROM monthly
)
SELECT * FROM with_before
WHERE "Month" >= DATE '2024-01-01'
ORDER BY "Month";
