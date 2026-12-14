WITH monthly AS (
  SELECT date_trunc('month', "OrderDate") AS "Month", COUNT(*) AS "Orders"
  FROM "Orders"
  GROUP BY "Month"
), with_before AS (
  SELECT "Month", "Orders", LAG("Orders") OVER (ORDER BY "Month") AS "Month before"
  FROM monthly
)
SELECT "Month", "Orders", "Month before",
       ROUND(100.0 * ("Orders" - "Month before") / "Month before", 1) AS "Change %"
FROM with_before
WHERE "Month" >= DATE '2024-01-01'
ORDER BY "Month";
