SELECT c."CompanyName", o."OrderID", o."OrderDate"
FROM "Orders" o
JOIN "Customers" c ON c."CustomerID" = o."CustomerID"
WHERE o."OrderID" IN (
  SELECT MAX("OrderID")
  FROM "Orders"
  GROUP BY "CustomerID")
ORDER BY c."CompanyName";
