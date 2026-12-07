SELECT c."CustomerID", c."CompanyName", c."Country"
FROM "Customers" c
WHERE NOT EXISTS (
  SELECT 1 FROM "Orders" o
  WHERE o."CustomerID" = c."CustomerID");
