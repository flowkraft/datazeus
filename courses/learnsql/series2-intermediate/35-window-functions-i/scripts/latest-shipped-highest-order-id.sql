SELECT c."CompanyName", o."OrderID", o."ShippedDate"
FROM "Orders" o
JOIN "Customers" c ON c."CustomerID" = o."CustomerID"
WHERE o."OrderID" IN (
  SELECT MAX("OrderID")
  FROM "Orders"
  WHERE "ShippedDate" IS NOT NULL
  GROUP BY "CustomerID")
ORDER BY c."CompanyName";
