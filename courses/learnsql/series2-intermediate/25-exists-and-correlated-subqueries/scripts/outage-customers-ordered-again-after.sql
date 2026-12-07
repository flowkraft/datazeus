SELECT COUNT(DISTINCT o."CustomerID") AS "Customers"
FROM "Orders" o
WHERE o."Status" = 'Shipped'
  AND o."ShippedDate" IS NULL
  AND o."OrderDate" >= DATE '2024-03-04'
  AND o."OrderDate" <  DATE '2024-08-31'
  AND EXISTS (
    SELECT 1 FROM "Orders" later
    WHERE later."CustomerID" = o."CustomerID"
      AND later."OrderDate" >= DATE '2024-08-31'
      AND later."ShippedDate" IS NOT NULL);
