SELECT "Month", SUM("Customers") AS "Added up from days"
FROM (
  SELECT EXTRACT(MONTH FROM "OrderDate") AS "Month",
         CAST("OrderDate" AS DATE) AS "Day",
         COUNT(DISTINCT "CustomerID") AS "Customers"
  FROM "Orders"
  WHERE "OrderDate" >= DATE '2023-01-01'
    AND "OrderDate" < DATE '2024-01-01'
    AND "Status" <> 'Cancelled'
  GROUP BY "Month", "Day"
) AS "Daily"
GROUP BY "Month"
ORDER BY "Month";
