SELECT c."CompanyName", o."OrderID", o."OrderDate"
FROM "Orders" o
JOIN "Customers" c ON c."CustomerID" = o."CustomerID"
WHERE o."CustomerID" = 'QUAY3'
ORDER BY o."OrderDate" DESC, o."OrderID" DESC;
