WITH monthly AS (
  SELECT date_trunc('month', "OrderDate") AS "Month", COUNT(*) AS "Orders"
  FROM "Orders"
  WHERE "OrderDate" >= DATE '2024-01-01' AND "OrderDate" < DATE '2025-01-01'
  GROUP BY "Month"
)
SELECT "Month", "Orders",
       FIRST_VALUE("Orders") OVER (ORDER BY "Month") AS "First",
       LAST_VALUE("Orders") OVER (ORDER BY "Month") AS "Last (default frame)",
       LAST_VALUE("Orders") OVER (ORDER BY "Month"
                                  ROWS BETWEEN UNBOUNDED PRECEDING AND UNBOUNDED FOLLOWING) AS "Last (whole frame)"
FROM monthly
ORDER BY "Month";
