WITH december AS (
  SELECT COUNT(*) OVER (ORDER BY "OrderDate") AS by_default,
         COUNT(*) OVER (ORDER BY "OrderDate", "OrderID"
                        ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW) AS by_rows
  FROM "Orders"
  WHERE "OrderDate" >= DATE '2024-12-01' AND "OrderDate" < DATE '2025-01-01'
)
SELECT COUNT(*) AS "Orders",
       SUM(CASE WHEN by_default <> by_rows THEN 1 ELSE 0 END) AS "Different"
FROM december;
