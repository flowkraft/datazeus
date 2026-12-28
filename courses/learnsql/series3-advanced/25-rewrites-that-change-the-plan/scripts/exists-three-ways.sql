SELECT COUNT(*) AS customers
FROM "Customers" c
WHERE c."City" = 'Porto'
  AND (SELECT COUNT(*) FROM "Orders" o
       WHERE o."CustomerID" = c."CustomerID") > 0;
SELECT COUNT(*) AS customers
FROM "Customers" c
WHERE c."City" = 'Porto'
  AND EXISTS (SELECT 1 FROM "Orders" o
              WHERE o."CustomerID" = c."CustomerID");
SELECT COUNT(*) AS customer_rows
FROM "Customers" c
JOIN "Orders" o ON o."CustomerID" = c."CustomerID"
WHERE c."City" = 'Porto';
