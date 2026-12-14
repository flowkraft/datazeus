WITH monthly AS (
  SELECT date_trunc('month', "OrderDate") AS "Month", COUNT(*) AS "Orders"
  FROM "Orders"
  WHERE "OrderDate" >= DATE '2024-01-01' AND "OrderDate" < DATE '2025-01-01'
  GROUP BY "Month"
)
SELECT m."Month", m."Orders",
       (SELECT SUM(e."Orders") FROM monthly e
        WHERE e."Month" <= m."Month") AS "Running total"
FROM monthly m
ORDER BY m."Month";
