WITH RECURSIVE months AS (
  SELECT DATE '2024-01-01' AS "Month"
  UNION ALL
  SELECT CAST("Month" + INTERVAL '1 month' AS DATE)
  FROM months
  WHERE "Month" < DATE '2024-12-01'
)
SELECT "Month"
FROM months
ORDER BY "Month";
