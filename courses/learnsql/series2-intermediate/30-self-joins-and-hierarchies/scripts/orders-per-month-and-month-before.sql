WITH monthly AS (
  SELECT date_trunc('month', "OrderDate") AS "Month", COUNT(*) AS "Orders"
  FROM "Orders"
  GROUP BY "Month")
SELECT m."Month", m."Orders", p."Orders" AS "Month before"
FROM monthly m
LEFT JOIN monthly p ON p."Month" = m."Month" - INTERVAL '1 month'
WHERE m."Month" >= DATE '2024-01-01' AND m."Month" < DATE '2025-01-01'
ORDER BY m."Month";
