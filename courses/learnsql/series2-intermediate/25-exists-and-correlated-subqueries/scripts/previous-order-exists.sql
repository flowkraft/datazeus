SELECT o."OrderID", o."OrderDate"
FROM "Orders" o WHERE o."CustomerID" = 'QUAY3'
  AND o."OrderDate" >= DATE '2024-01-01'
  AND EXISTS (SELECT 1 FROM "Orders" p
    WHERE p."CustomerID" = o."CustomerID"
      AND p."OrderDate" < o."OrderDate")
ORDER BY o."OrderDate";
