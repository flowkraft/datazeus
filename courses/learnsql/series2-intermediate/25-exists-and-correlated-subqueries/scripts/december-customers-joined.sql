SELECT c."CustomerID", c."CompanyName"
FROM "Customers" c
JOIN "Orders" o
  ON o."CustomerID" = c."CustomerID"
WHERE o."OrderDate" >= DATE '2024-12-01'
  AND o."OrderDate" <  DATE '2025-01-01'
ORDER BY c."CustomerID";
