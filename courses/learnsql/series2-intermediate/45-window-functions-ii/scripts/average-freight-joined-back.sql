SELECT o."CustomerID", o."OrderID", o."Freight",
       a."Average freight"
FROM "Orders" o
JOIN (SELECT "CustomerID",
             ROUND(AVG("Freight"), 2) AS "Average freight"
      FROM "Orders"
      GROUP BY "CustomerID") a
  ON a."CustomerID" = o."CustomerID"
ORDER BY o."CustomerID", o."OrderID";
