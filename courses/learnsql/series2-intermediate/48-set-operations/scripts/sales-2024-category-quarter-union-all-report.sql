WITH sales AS (
  SELECT c."CategoryName" AS "Category", EXTRACT(QUARTER FROM o."OrderDate") AS "Quarter",
         d."UnitPrice" * d."Quantity" * (1 - d."Discount") AS "Amount"
  FROM "Orders" o
  JOIN "Order Details" d ON d."OrderID" = o."OrderID"
  JOIN "Products" p ON p."ProductID" = d."ProductID"
  JOIN "Categories" c ON c."CategoryID" = p."CategoryID"
  WHERE o."OrderDate" >= DATE '2024-01-01' AND o."OrderDate" < DATE '2025-01-01'
)
SELECT "Category", "Quarter", ROUND(SUM("Amount"), 2) AS "Sales" FROM sales GROUP BY "Category", "Quarter"
UNION ALL
SELECT "Category", NULL, ROUND(SUM("Amount"), 2) FROM sales GROUP BY "Category"
UNION ALL
SELECT NULL, NULL, ROUND(SUM("Amount"), 2) FROM sales
ORDER BY 1, 2;
