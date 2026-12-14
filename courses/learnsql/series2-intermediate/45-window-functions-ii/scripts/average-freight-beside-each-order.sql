SELECT "CustomerID", "OrderID", "Freight",
       ROUND(AVG("Freight") OVER (
         PARTITION BY "CustomerID"
       ), 2) AS "Average freight"
FROM "Orders"
ORDER BY "CustomerID", "OrderID";
