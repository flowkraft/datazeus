WITH weeks AS (
  SELECT CAST(date_trunc('week', "OrderDate") AS DATE) AS "Week",
         COUNT(*) AS "Orders"
  FROM "Orders"
  WHERE "Status" = 'Shipped' AND "ShippedDate" IS NULL
    AND "OrderDate" >= DATE '2024-01-01'
  GROUP BY "Week"
)
SELECT "Week", "Orders",
       EXTRACT(WEEK FROM "Week") AS "Week no.",
       ROW_NUMBER() OVER (ORDER BY "Week") AS "Row no.",
       EXTRACT(WEEK FROM "Week")
         - ROW_NUMBER() OVER (ORDER BY "Week") AS "Difference"
FROM weeks
ORDER BY "Week" DESC;
