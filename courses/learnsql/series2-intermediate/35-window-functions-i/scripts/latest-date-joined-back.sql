SELECT COUNT(*) AS "Rows"
FROM "Orders" o
JOIN (SELECT "CustomerID", MAX("OrderDate") AS "Latest"
      FROM "Orders" GROUP BY "CustomerID") l
  ON l."CustomerID" = o."CustomerID"
 AND o."OrderDate" = l."Latest";
