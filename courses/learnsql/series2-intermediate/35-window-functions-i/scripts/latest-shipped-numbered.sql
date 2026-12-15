WITH numbered AS (
  SELECT c."CompanyName", o."OrderID", o."ShippedDate",
         ROW_NUMBER() OVER (PARTITION BY o."CustomerID"
           ORDER BY o."ShippedDate" DESC, o."OrderID" DESC) AS rn
  FROM "Orders" o
  JOIN "Customers" c ON c."CustomerID" = o."CustomerID"
  WHERE o."ShippedDate" IS NOT NULL
)
SELECT "CompanyName", "OrderID", "ShippedDate"
FROM numbered WHERE rn = 1
ORDER BY "CompanyName";
