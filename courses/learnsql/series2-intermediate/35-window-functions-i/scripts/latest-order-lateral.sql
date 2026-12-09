SELECT c."CompanyName", o."OrderID", o."OrderDate"
FROM "Customers" c
CROSS JOIN LATERAL (
  SELECT x."OrderID", x."OrderDate"
  FROM "Orders" x
  WHERE x."CustomerID" = c."CustomerID"
  ORDER BY x."OrderDate" DESC, x."OrderID" DESC
  LIMIT 1
) o
ORDER BY c."CompanyName";
