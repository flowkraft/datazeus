SELECT o."OrderID", o."OrderDate",
  (SELECT MAX(p."OrderDate") FROM "Orders" p
    WHERE p."CustomerID" = o."CustomerID"
      AND p."OrderDate" < o."OrderDate") AS "Previous order"
FROM "Orders" o WHERE o."CustomerID" = 'QUAY3'
ORDER BY o."OrderDate" LIMIT 1;
