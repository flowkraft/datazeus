SELECT COUNT(DISTINCT o."CustomerID") AS "Customers",
       COUNT(*) AS "Orders"
FROM "Orders" o
WHERE o."Status" = 'Shipped'
  AND o."ShippedDate" IS NULL
  AND o."OrderDate" >= DATE '2024-03-04'
  AND o."OrderDate" <  DATE '2024-08-31';
