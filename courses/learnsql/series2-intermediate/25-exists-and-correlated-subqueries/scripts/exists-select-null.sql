SELECT COUNT(*) AS "Customers"
FROM "Customers" c
WHERE EXISTS (
  SELECT NULL FROM "Orders" o
  WHERE o."CustomerID" = c."CustomerID"
    AND o."OrderDate" >= DATE '2024-12-01'
    AND o."OrderDate" <  DATE '2025-01-01');
