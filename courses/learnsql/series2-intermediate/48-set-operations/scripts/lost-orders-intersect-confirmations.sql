SELECT "OrderID" FROM "Orders"
WHERE "Status" = 'Shipped' AND "ShippedDate" IS NULL
  AND "OrderDate" >= DATE '2024-03-04' AND "OrderDate" < DATE '2024-08-31'
INTERSECT
SELECT "OrderID" FROM "CourierConfirmations"
ORDER BY "OrderID";
