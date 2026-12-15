SELECT COUNT(*) AS "Orders", COUNT(DISTINCT "CustomerID") AS "Customers"
FROM "Orders"
WHERE "Status" = 'Shipped' AND "ShippedDate" IS NULL
  AND "OrderDate" >= DATE '2024-03-04' AND "OrderDate" < DATE '2024-08-31';
