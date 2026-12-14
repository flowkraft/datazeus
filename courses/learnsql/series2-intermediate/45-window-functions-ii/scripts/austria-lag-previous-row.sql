WITH monthly AS (
  SELECT date_trunc('month', o."OrderDate") AS "Month", COUNT(*) AS "Orders"
  FROM "Orders" o
  JOIN "Customers" c ON c."CustomerID" = o."CustomerID"
  WHERE c."Country" = 'Austria'
  GROUP BY "Month"
), with_before AS (
  SELECT "Month", "Orders",
         LAG("Month") OVER (ORDER BY "Month") AS "Month before",
         LAG("Orders") OVER (ORDER BY "Month") AS "Orders before"
  FROM monthly
)
SELECT * FROM with_before
WHERE "Month" >= DATE '2024-01-01'
ORDER BY "Month";
