SELECT "Quarter",
       SUM("Orders") AS "Orders",
       SUM("Active customers") AS "Active customers"
FROM (
  SELECT EXTRACT(QUARTER FROM "OrderDate") AS "Quarter",
         EXTRACT(MONTH FROM "OrderDate") AS "Month",
         COUNT(*) AS "Orders",
         COUNT(DISTINCT "CustomerID") AS "Active customers"
  FROM "Orders"
  WHERE "OrderDate" >= DATE '2023-01-01'
    AND "OrderDate" < DATE '2024-01-01'
    AND "Status" <> 'Cancelled'
  GROUP BY "Quarter", "Month"
) AS "Monthly"
GROUP BY "Quarter"
ORDER BY "Quarter";
