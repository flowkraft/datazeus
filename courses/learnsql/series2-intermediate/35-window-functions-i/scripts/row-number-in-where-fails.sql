SELECT o."CustomerID", o."OrderID", o."OrderDate"
FROM "Orders" o
WHERE ROW_NUMBER() OVER (PARTITION BY o."CustomerID"
                         ORDER BY o."OrderDate" DESC, o."OrderID" DESC) = 1;
