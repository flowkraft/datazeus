SELECT "OrderID", "OrderDate", "Freight",
       LAST_VALUE("Freight") OVER (
         ORDER BY "OrderDate", "OrderID"
         ROWS BETWEEN UNBOUNDED PRECEDING
              AND UNBOUNDED FOLLOWING
       ) AS "Latest"
FROM "Orders"
WHERE "CustomerID" = 'QUAY3'
  AND "OrderDate" >= DATE '2024-01-01'
ORDER BY "OrderDate", "OrderID";
