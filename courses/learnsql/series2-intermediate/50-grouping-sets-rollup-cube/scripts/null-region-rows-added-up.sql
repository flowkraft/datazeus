WITH report AS (
  SELECT cu."Country", cu."Region",
         SUM(d."UnitPrice" * d."Quantity" * (1 - d."Discount")) AS "Sales"
  FROM "Orders" o
  JOIN "Order Details" d ON d."OrderID" = o."OrderID"
  JOIN "Customers" cu ON cu."CustomerID" = o."CustomerID"
  WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01'
  GROUP BY ROLLUP (cu."Country", cu."Region")
)
SELECT COUNT(*) AS "Rows", ROUND(SUM("Sales"), 2) AS "Sales"
FROM report
WHERE "Country" IS NOT NULL AND "Region" IS NULL;
