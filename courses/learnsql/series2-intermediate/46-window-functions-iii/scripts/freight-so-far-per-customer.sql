SELECT "CustomerID", "OrderID", "Freight",
       SUM("Freight") OVER (
         PARTITION BY "CustomerID"
         ORDER BY "OrderDate", "OrderID"
         ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW
       ) AS "Freight so far"
FROM "Orders"
ORDER BY "CustomerID", "OrderDate", "OrderID";
