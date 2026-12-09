SELECT DISTINCT ON (o."CustomerID") o."CustomerID", o."OrderID", o."OrderDate"
FROM "Orders" o
ORDER BY o."CustomerID", o."OrderDate" DESC, o."OrderID" DESC;
