WITH weeks AS (
  SELECT CAST(date_trunc('week', "OrderDate") AS DATE) AS "Week",
         COUNT(*) AS "Orders"
  FROM "Orders"
  WHERE "Status" = 'Shipped' AND "ShippedDate" IS NULL
    AND "OrderDate" >= DATE '2024-01-01'
  GROUP BY "Week"
), numbered AS (
  SELECT "Week", "Orders",
         EXTRACT(WEEK FROM "Week")
           - ROW_NUMBER() OVER (ORDER BY "Week") AS "Island"
  FROM weeks
)
SELECT MIN("Week") AS "From", MAX("Week") AS "To",
       COUNT(*) AS "Weeks", SUM("Orders") AS "Orders"
FROM numbered
GROUP BY "Island"
ORDER BY "From";
