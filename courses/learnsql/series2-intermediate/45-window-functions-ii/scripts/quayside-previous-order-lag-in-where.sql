SELECT "OrderID", "OrderDate",
       LAG("OrderDate") OVER (ORDER BY "OrderDate", "OrderID")
         AS "Previous order"
FROM "Orders"
WHERE "CustomerID" = 'QUAY3'
  AND "OrderDate" >= DATE '2024-01-01'
ORDER BY "OrderDate", "OrderID";
