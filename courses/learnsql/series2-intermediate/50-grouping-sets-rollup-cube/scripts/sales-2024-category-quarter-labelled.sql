WITH sales AS (
  SELECT c."CategoryName" AS "Category", EXTRACT(QUARTER FROM o."OrderDate") AS "Quarter",
         d."UnitPrice" * d."Quantity" * (1 - d."Discount") AS "Amount"
  FROM "Orders" o
  JOIN "Order Details" d ON d."OrderID" = o."OrderID"
  JOIN "Products" p ON p."ProductID" = d."ProductID"
  JOIN "Categories" c ON c."CategoryID" = p."CategoryID"
  WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01'
)
SELECT CASE WHEN GROUPING("Category") = 1 THEN 'All categories' ELSE "Category" END AS "Category",
       CASE WHEN GROUPING("Quarter") = 1 THEN 'All quarters' ELSE 'Q' || CAST("Quarter" AS VARCHAR) END AS "Quarter",
       ROUND(SUM("Amount"), 2) AS "Sales"
FROM sales
GROUP BY ROLLUP ("Category", "Quarter")
ORDER BY GROUPING("Category"), "Category", GROUPING("Quarter"), "Quarter";
