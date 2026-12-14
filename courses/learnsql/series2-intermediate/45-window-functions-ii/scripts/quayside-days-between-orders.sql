WITH quay AS (
  SELECT "OrderID", "OrderDate",
         LAG("OrderDate") OVER (ORDER BY "OrderDate", "OrderID") AS "Previous order"
  FROM "Orders"
  WHERE "CustomerID" = 'QUAY3'
)
SELECT "OrderID", "OrderDate", "Previous order",
       CAST("OrderDate" AS DATE) - CAST("Previous order" AS DATE) AS "Days between"
FROM quay
WHERE "OrderDate" >= DATE '2024-01-01'
ORDER BY "OrderDate", "OrderID";
