WITH years AS (
  SELECT o."CustomerID", EXTRACT(YEAR FROM o."OrderDate") AS y
  FROM "Orders" o JOIN "Customers" c ON c."CustomerID" = o."CustomerID"
  WHERE c."CreatedAt" >= DATE '2020-01-01' AND o."Status" <> 'Cancelled'
), quiet AS (
  SELECT "CustomerID", COUNT(*) FILTER (WHERE y = 2024) AS y24
  FROM years
  GROUP BY "CustomerID"
  HAVING MIN(y) < 2023 AND COUNT(*) FILTER (WHERE y = 2023) = 0
)
SELECT COUNT(*) AS "No order in 2023",
       COUNT(*) FILTER (WHERE y24 > 0) AS "Back in 2024"
FROM quiet;
