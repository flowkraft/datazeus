SELECT c."CompanyName", o."OrderID", o."OrderDate",
       ROW_NUMBER() OVER (PARTITION BY o."CustomerID"
         ORDER BY o."OrderDate" DESC, o."OrderID" DESC) AS rn
FROM "Orders" o
JOIN "Customers" c ON c."CustomerID" = o."CustomerID"
WHERE o."CustomerID" = 'QUAY3'
ORDER BY rn;
