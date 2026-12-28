SELECT EXTRACT(QUARTER FROM "OrderDate") AS "Quarter",
       COUNT(*) AS "Orders",
       COUNT(DISTINCT "CustomerID") AS "Active customers"
FROM "Orders"
WHERE "OrderDate" >= DATE '2023-01-01'
  AND "OrderDate" < DATE '2024-01-01'
  AND "Status" <> 'Cancelled'
GROUP BY "Quarter"
ORDER BY "Quarter";
