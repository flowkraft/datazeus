SELECT "CustomerID",
       ROUND(AVG("Freight"), 2) AS "Average freight"
FROM "Orders"
GROUP BY "CustomerID"
ORDER BY "CustomerID";
