WITH per_order AS (
  SELECT o."OrderID", cu."Country", o."Freight",
         SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")) AS "Sales"
  FROM "Orders" o
  JOIN "Order Details" d ON d."OrderID" = o."OrderID"
  JOIN "Customers" cu ON cu."CustomerID" = o."CustomerID"
  GROUP BY o."OrderID", cu."Country", o."Freight"
)
SELECT "Country", ROUND(SUM("Sales"), 2) AS "Sales", ROUND(SUM("Freight"), 2) AS "Freight"
FROM per_order
GROUP BY ROLLUP ("Country")
ORDER BY GROUPING("Country") DESC, 3 DESC;
