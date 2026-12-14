WITH monthly AS (
  SELECT date_trunc('month', "OrderDate") AS "Month", COUNT(*) AS "Orders"
  FROM "Orders"
  GROUP BY "Month"
), compared AS (
  SELECT "Month", "Orders",
         LAG("Orders", 1) OVER (ORDER BY "Month") AS "Month before",
         LAG("Orders", 12) OVER (ORDER BY "Month") AS "Year before"
  FROM monthly
)
SELECT "Month", "Orders", "Month before", "Year before",
       ROUND(100.0 * ("Orders" - "Month before") / "Month before", 1) AS "Month %",
       ROUND(100.0 * ("Orders" - "Year before") / "Year before", 1) AS "Year %"
FROM compared
WHERE "Month" >= DATE '2024-01-01'
ORDER BY "Month";
