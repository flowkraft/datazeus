WITH quay AS (
  SELECT "OrderID", "OrderDate",
         LEAD("OrderDate") OVER (ORDER BY "OrderDate", "OrderID") AS "Next order"
  FROM "Orders"
  WHERE "CustomerID" = 'QUAY3'
)
SELECT * FROM quay
WHERE "OrderDate" >= DATE '2024-01-01'
ORDER BY "OrderDate", "OrderID";
